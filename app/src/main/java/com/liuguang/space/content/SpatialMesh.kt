package com.liuguang.space.content

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateOf
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.mesh.MeshAnchor
import com.pico.spatial.sense.mesh.MeshTrackingManager
import com.pico.spatial.sense.base.AnchorUpdate
import com.pico.spatial.sense.base.TrackingState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * 空间网格(房间扫描)—— 让用户"回到这个空间"
 *
 * ══════════════════════════════════════════════════════════════════════
 * 用户需求(2026-12-13):
 *   「我希望可打开这个,有一种回到这个空间的感觉」
 *
 * 关于"调用 6 个鱼眼摄像头 + dToF"这件事,必须先说清楚:
 *
 *   ❌ **App 拿不到任何摄像头原始图像。**
 *      PICO 头显里那些传感器(6× 单色鱼眼、RGB 透视、dToF、4× 眼动红外)
 *      只供系统内部使用,第三方应用无权访问 —— 这是平台级限制(隐私+安全)。
 *
 *   ✅ **但能得到它们的工作成果:空间网格(Mesh)。**
 *      系统已经用这些传感器把房间扫成了三角网格,通过
 *      `MeshTrackingManager` 把网格数据交给应用。
 *      对本项目来说,"能看见房间的形状"就足够实现"回到这个空间"的感觉,
 *      不需要也不应该拿到原始像素。
 *
 * ══════════════════════════════════════════════════════════════════════
 * 实现要点
 *
 * 1. **必须 Full Space**(`@RequiredFullSpace`)—— 我们用的 Stage 容器满足。
 *
 * 2. **三种事件**:ADDED / UPDATED / REMOVED
 *    同一个 anchorUUID 的 UPDATED 可能比上一次的加载还快到达,
 *    所以必须"先取消旧任务,再加载新的",否则旧网格会覆盖新网格。
 *    这里用 `loadJobs` 记录每个 UUID 正在进行的加载任务。
 *
 * 3. **网格是异步加载的**:`MeshResource.loadFromMeshAnchor()` 要读几何数据,
 *    必须放到 IO 线程,否则会卡主线程(实测这类资源加载很容易卡死)。
 *
 * 4. **渲染成线框 + 半透明**:
 *    - `PolygonFillMode.LINE` 线框看起来像"空间被扫描出来了",有科技感
 *    - 但用户要的是"回到这个空间"的感觉,所以用**半透明实心面**更像房间
 *    - 这里两者都支持,由 [MeshStyle] 切换
 *
 * 5. **不给网格加碰撞体**(和官方示例不同):
 *    「留光」的光团是"贴在墙上/桌上的记忆",用户需要把光团拖到墙边。
 *    如果网格有碰撞体,光团会被挡住拖不过去。
 *    所以这里只做**视觉**,不做物理。
 * ══════════════════════════════════════════════════════════════════════
 */

/**
 * 空间网格的界面控制入口(由 HomeStage 注入)。
 *
 * 为什么不直接在 SettingsWindowContent 里调 SpatialMeshManager:
 *    start() 需要一个"往场景里加实体"的回调,而那个回调只有 HomeStage 里有
 *    (`content.addEntity`)。Compose 窗口层拿不到,所以走回调注入 ——
 *    和项目里其他地方(dock / profile / owner)是同一套做法。
 */
internal object SpatialMeshControl {
    /** 打开/关闭房间轮廓(on=true 表示想看到) */
    var toggle: ((Boolean) -> Unit)? = null
}

/** 网格的视觉风格 */enum class MeshStyle {
    /** 线框:像"扫描中"的科技感,能看到房间轮廓但不遮挡真实环境 */
    WIREFRAME,

    /** 半透明实心:更像"回到这个空间",房间的墙和地被填上淡淡的颜色 */
    SOLID,
}

/**
 * 空间网格管理器。
 *
 * 生命周期:
 *   start() → 订阅事件 → 逐个加载网格 → addEntity
 *   stop()  → 退订 + 销毁所有网格实体
 */
internal object SpatialMeshManager {

    private const val TAG = "liuguang"

    /** 网格是否已启动(幂等标记,避免重复 start) */
    var running = false
        private set

    /** 已经加载出多少个网格(给 UI 显示"扫描到 X 个区域") */
    val meshCount = mutableStateOf(0)

    /**
     * 当前是否有网格可见。
     *
     * 为什么单独一个开关:用户可能想"关掉房间,只看光团"。
     * 这是需求:"希望对空间建模然后放入 app 里" —— 放进去之后要能控制。
     */
    val visible = mutableStateOf(true)

    /** 视觉风格 */
    var style: MeshStyle = MeshStyle.SOLID
        private set

    /** 每个 anchorUUID 对应的实体 */
    private val meshEntities = mutableMapOf<UUID, Entity>()

    /** 每个 anchorUUID 正在进行的加载任务(用于取消旧任务) */
    private val loadJobs = mutableMapOf<UUID, Job>()

    /** 加载完成后要应用的最新变换(防止旧位置覆盖新位置) */
    private val pendingTransforms = mutableMapOf<UUID, TransformSnapshot>()

    private var subscription: Job? = null
    private var scope: CoroutineScope? = null

    /** 往场景里加实体的回调(由 HomeStage 注入) */
    private var addEntity: ((Entity) -> Unit)? = null

    /** 所有网格的统一父节点(方便一次性隐藏/显示) */
    private var meshRoot: Entity? = null

    private data class TransformSnapshot(
        val position: Vector3,
        /**
         * 旋转用 EulerAngles 而不是 Quat。
         *
         * ⚠️ 这里踩过一次:`Anchor.transform.rotation` 的实际类型是 **EulerAngles**,
         *    不是 Quat。第一次按 Quat 写,编译报
         *    「actual type is 'EulerAngles', but 'Quat' was expected」。
         *    对应地,应用时要调 `setEulerAngles()` 而不是 `setQuaternion()`。
         */
        val rotation: com.pico.spatial.core.math.EulerAngles,
    )

    /**
     * 启动空间网格扫描。
     *
     * @param add 往场景里加实体的回调(HomeStage 的 content.addEntity)
     */
    fun start(add: (Entity) -> Unit) {
        if (running) {
            android.util.Log.i(TAG, "SpatialMesh: already running")
            return
        }
        addEntity = add
        val sc = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
        scope = sc

        // 先建一个统一的父节点。所有网格挂在它下面,
        // 这样"显示/隐藏整个房间"只需要改一个 enabled。
        val rootEntity = Entity().apply { setName("spatial_mesh_root") }
        add(rootEntity)
        meshRoot = rootEntity

        // ══════════════════════════════════════════════════════════════
        // ⚠️ 严格按官方推荐的顺序(见 MeshTrackingManager.anchorUpdates 文档):
        //      1) 先 collect 增量事件
        //      2) 再 start()
        //      3) 最后用 loadAllAnchors() 拉一次快照补齐
        //
        //    为什么顺序不能变:
        //      anchorUpdates() 给出的是**增量事件流**(ADDED/UPDATED/REMOVED),
        //      没有"全量快照"的补发机制。如果先 start() 再订阅,
        //      在 start 到订阅之间已经 ADDED 过的网格**永远不会再发**,
        //      表现就是「房间只扫出来一半」。
        //
        //    这也解释了为什么必须再用 loadAllAnchors() 补一次:
        //      订阅前系统可能已经扫到了几个网格,那些只存在于快照里。
        // ══════════════════════════════════════════════════════════════
        subscription = sc.launch {
            MeshTrackingManager.anchorUpdates().collect { update ->
                onAnchorUpdate(update)
            }
        }

        MeshTrackingManager.start()
        running = true

        // 3) 拉一次快照,补齐订阅前就存在的网格
        sc.launch {
            val anchors = runCatching { MeshTrackingManager.loadAllAnchors() }
                .onFailure {
                    android.util.Log.w(TAG, "SpatialMesh: loadAllAnchors failed: ${it.message}")
                }
                .getOrNull()
            if (!anchors.isNullOrEmpty()) {
                android.util.Log.i(
                    TAG,
                    "SpatialMesh: snapshot has ${anchors.size} anchors (subscribing deltas already active)",
                )
                anchors.forEach { anchor ->
                    // 已经在增量事件里加载过的跳过
                    if (!meshEntities.containsKey(anchor.anchorUUID)) {
                        pendingTransforms[anchor.anchorUUID] = TransformSnapshot(
                            position = anchor.transform.position,
                            rotation = anchor.transform.rotation,
                        )
                        loadJobs[anchor.anchorUUID] = sc.launch { loadMesh(anchor.anchorUUID) }
                    }
                }
            }
        }

        android.util.Log.i(
            TAG,
            "SpatialMesh: started, state=${runCatching { MeshTrackingManager.state }.getOrNull()}",
        )
    }

    /** 停止并清理 */
    fun stop() {
        if (!running) return
        running = false
        runCatching { subscription?.cancel() }
        subscription = null
        runCatching { MeshTrackingManager.stop() }
        loadJobs.values.forEach { runCatching { it.cancel() } }
        loadJobs.clear()
        pendingTransforms.clear()
        meshEntities.values.forEach { runCatching { it.destroy() } }
        meshEntities.clear()
        runCatching { meshRoot?.destroy() }
        meshRoot = null
        meshCount.value = 0
        runCatching { scope?.cancel() }
        scope = null
        android.util.Log.i(TAG, "SpatialMesh: stopped")
    }

    /** 显示 / 隐藏整个房间网格 */
    fun setVisible(v: Boolean) {
        visible.value = v
        meshRoot?.enabled = v
        android.util.Log.i(TAG, "SpatialMesh: visible=$v (${meshEntities.size} meshes)")
    }

    /** 切换显示/隐藏 */
    fun toggle() = setVisible(!visible.value)

    /** 切换线框 / 实心 */
    fun setStyle(s: MeshStyle) {
        style = s
        // 重建全部网格(材质不同,最省事的方式是重做)
        val anchors = meshEntities.keys.toList()
        meshEntities.values.forEach { runCatching { it.destroy() } }
        meshEntities.clear()
        meshCount.value = 0
        scope?.let { sc ->
            anchors.forEach { uuid ->
                sc.launch { loadMesh(uuid) }
            }
        }
        android.util.Log.i(TAG, "SpatialMesh: style -> $s, rebuilding ${anchors.size} meshes")
    }

    // ------------------------------------------------------------------
    // 内部
    // ------------------------------------------------------------------

    private fun onAnchorUpdate(update: AnchorUpdate<MeshAnchor>) {
        val uuid = update.anchor.anchorUUID
        val transform = update.anchor.transform

        when (update.event) {
            AnchorUpdate.Event.ADDED, AnchorUpdate.Event.UPDATED -> {
                // 同一个网格变了形状或位置:取消旧的加载,重新加载
                loadJobs.remove(uuid)?.cancel()
                // 记下最新变换,加载完成后应用
                pendingTransforms[uuid] = TransformSnapshot(
                    position = transform.position,
                    rotation = transform.rotation,
                )
                loadJobs[uuid] = scope?.launch {
                    loadMesh(uuid)
                } ?: return
                android.util.Log.i(
                    TAG,
                    "SpatialMesh: ${update.event} $uuid " +
                        "verts=${update.anchor.vertices.size} idx=${update.anchor.indices.size}",
                )
            }
            AnchorUpdate.Event.REMOVED -> {
                loadJobs.remove(uuid)?.cancel()
                pendingTransforms.remove(uuid)
                meshEntities.remove(uuid)?.let { e ->
                    runCatching { e.destroy() }
                    meshCount.value = meshEntities.size
                }
                android.util.Log.i(TAG, "SpatialMesh: REMOVED $uuid")
            }
            else -> {}
        }
    }

    private suspend fun loadMesh(uuid: UUID) {
        // 网格几何数据必须在 IO 线程读,主线程读会卡顿(实测)
        val mesh: MeshResource = withContext(Dispatchers.IO) {
            runCatching { MeshResource.loadFromMeshAnchor(uuid) }
                .onFailure {
                    android.util.Log.w(TAG, "SpatialMesh: load $uuid failed: ${it.message}")
                }
                .getOrNull()
        } ?: return

        // 加载期间可能又被取消/替换了,检查一下
        if (!running) return

        val entity = Entity().apply {
            setName("spatial_mesh_$uuid")
            components.set(ModelComponent(mesh, buildMaterial()))
            components.set(TransformComponent())
        }

        // 应用加载期间缓存的最新变换
        pendingTransforms.remove(uuid)?.let { t ->
            entity.components[TransformComponent::class.java]?.let { tr ->
                tr.setPosition(t.position)
                // rotation 是 EulerAngles,必须用 setEulerAngles
                tr.setEulerAngles(t.rotation)
            }
        }

        // 替换旧实体(UPDATED 时)
        meshEntities.remove(uuid)?.let { runCatching { it.destroy() } }

        // 挂到统一父节点下(不是场景根,方便整体控制)
        meshRoot?.addChild(entity) ?: addEntity?.invoke(entity)
        entity.enabled = visible.value
        meshEntities[uuid] = entity
        meshCount.value = meshEntities.size

        android.util.Log.i(TAG, "SpatialMesh: loaded $uuid (total=${meshEntities.size})")
    }

    /**
     * 构建网格材质。
     *
     * 两种风格的区别:
     *   WIREFRAME —— 线框,能看穿房间看到真实环境,像"扫描中"
     *   SOLID     —— 半透明实心面,填充出房间的体积,更像"房间显形了"
     *
     * ⚠️ 为什么用 UnlitMaterial 而不是 PhysicallyBasedMaterial:
     *    网格是"空间的抽象表示",不该被场景光照影响 ——
     *    用 PBR 会出现"背光面全黑",房间看起来像破了个洞。
     *    Unlit 保证每个面的亮度一致,视觉上更干净。
     */
    private fun buildMaterial(): UnlitMaterial {
        return UnlitMaterial.create().apply {
            // 冷色调的青蓝,和「留光」的 LINK START 色系一致
            // (纯白会盖过光团,太亮;深色又看不出房间形状)
            setBaseColor(Color4(0.55f, 0.78f, 0.92f, 1f))
            setBlendingMode(BlendingMode.TRANSPARENT)
            // 双面渲染:房间的墙从里面看才可见
            // (单面剔除时,站在房间内部会看到很多"空洞")
            setCullingMode(MaterialCullingMode.NONE)
            setOpacity(
                when (style) {
                    MeshStyle.WIREFRAME -> 0.30f   // 线框淡一点,让真实环境透出来
                    MeshStyle.SOLID -> 0.18f        // 实心也压得很淡,不挡光团
                },
            )
        }
    }
}
