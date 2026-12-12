package com.liuguang.space.content

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PolygonFillMode
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.base.AnchorUpdate
import com.pico.spatial.sense.base.TrackingState
import com.pico.spatial.sense.mesh.MeshAnchor
import com.pico.spatial.sense.mesh.MeshTrackingManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * 空间网格(房间建模)—— 扫描一次,以后每次打开都"回到这个房间"
 *
 * ══════════════════════════════════════════════════════════════════════
 * 用户需求(2026-12-13):
 *   「我的想法是对当下的房间进行扫描,当我再次打开时就像回到了这个房间一样」
 *   「我希望可打开这个,有一种回到这个空间的感觉」
 *
 * ══════════════════════════════════════════════════════════════════════
 * ⚠️ 先说清能力边界(不要误解成"我们在调摄像头")
 *
 * 用户最初想调用头显里的硬件:
 *   · 6 个单色鱼眼 + 红外照明   → SLAM 定位
 *   · 眼动对焦 RGB              → 彩色透视(VST)
 *   · dToF 深度传感器           → 测距
 *   · 4 个红外眼动摄像头        → 眼动追踪
 *
 * **这些摄像头的原始图像 App 一个都拿不到** —— 平台级限制(隐私+安全),
 * PICO 不向第三方应用开放相机数据。
 *
 * ✅ 但能拿到它们的工作成果:**空间网格(Mesh)**
 *    系统已经用这些传感器把房间扫成三角网格,通过 MeshTrackingManager 交给应用。
 *
 * ══════════════════════════════════════════════════════════════════════
 * 本文件的核心:把网格**存下来**
 *
 * 系统给的网格是"当前会话"的 —— App 一关就没了。
 * 用户要的是"再次打开时像回到这个房间",所以必须:
 *
 *   1) 扫描时把 MeshAnchor 的 vertices / indices / transform 序列化到本地
 *   2) 下次启动时从本地读回来,用 MeshResource.createWithMeshModel() 重建
 *
 * 这是可行的,因为官方文档明确支持:
 *   MeshModel(positions = anchor.vertices, triangleIndices = anchor.indices)
 *   MeshResource.createWithMeshModel(model, bounds, name)
 *   见《create-custom-meshes-using-meshmodel.md》的 MRMeshRenderer 示例
 *
 * ⚠️ 坐标系注意:
 *    存的顶点是 **anchor 局部坐标**,transform 是 anchor 在世界中的位姿。
 *    重建时必须先 setPosition/setEulerAngles 再挂网格,
 *    否则所有网格会叠在原点。
 *
 * ⚠️ 数据量注意:
 *    一个房间扫下来通常几万顶点,JSON 会有几 MB。
 *    所以:
 *      · 写入放 IO 线程
 *      · 存成压缩的二进制更省,但赛期内先求正确,用 JSON + 精简格式
 *      · 顶点用 FloatArray 平铺存(不存 [x,y,z] 对象数组,体积差 3 倍)
 * ══════════════════════════════════════════════════════════════════════
 */

/** 网格的视觉风格 */
enum class MeshStyle {
    /** 线框:像"扫描中"的科技感,能看到房间轮廓又能透出真实环境 */
    WIREFRAME,

    /** 半透明实心:更像"回到这个空间",墙和地被填上淡淡的颜色 */
    SOLID,
}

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

    /**
     * 保存当前扫描到的房间到本地。
     *
     * 用户要的"再次打开时像回到这个房间"靠这个实现 ——
     * 系统网格只在当前会话有效,必须自己存。
     *
     * 由 HomeStage 注入(那里有 Context),窗口层不直接持有 Context。
     */
    var save: (() -> Int)? = null

    /**
     * 从本地存档重建房间(不重新扫描)。
     */
    var restore: (() -> Int)? = null

    /** 本地是否已经有保存好的房间 */
    var hasSaved: (() -> Boolean)? = null

    /** 删除本地存档 */
    var clearSaved: (() -> Unit)? = null
}

/**
 * 一个房间网格的持久化数据。
 *
 * 只存必要的东西:几何 + 位姿。
 * `semantics`(语义标签,如"墙/地板/桌子")暂时不存 ——
 * 赛期内先保证"能重建",语义留给后续。
 */
internal data class SavedMesh(
    val uuid: String,
    val positions: FloatArray,      // 平铺的 xyz
    val indices: IntArray,
    val px: Float, val py: Float, val pz: Float,
    val rx: Float, val ry: Float, val rz: Float,
    val boxX: Float, val boxY: Float, val boxZ: Float,
)

/**
 * 空间网格管理器。
 *
 * 生命周期:
 *   start()      → 订阅事件 → 逐个加载网格 → addEntity
 *   stop()       → 退订 + 销毁实体
 *   saveToDisk() → 把当前所有网格写进本地文件
 *   loadFromDisk() → 从本地文件重建(不需要重新扫描)
 */
internal object SpatialMeshManager {

    private const val TAG = "liuguang"
    private const val FILE_NAME = "liuguang_room_mesh.json"

    /** 网格扫描是否在运行 */
    var running = false
        private set

    /** 已加载出多少个网格 */
    val meshCount = mutableStateOf(0)

    /** 是否显示网格 */
    val visible = mutableStateOf(true)

    /** 视觉风格 */
    var style: MeshStyle = MeshStyle.SOLID
        private set

    /** 当前模式:实时扫描 / 从存档回放 */
    val replaying = mutableStateOf(false)

    /** 每个 anchorUUID 的实体 */
    private val meshEntities = mutableMapOf<UUID, Entity>()

    /** 每个 anchorUUID 的网格资源(用于 UPDATED 时替换) */
    private val meshResources = mutableMapOf<UUID, MeshResource>()

    /** 正在进行的加载任务(用于 UPDATED 时取消旧任务) */
    private val loadJobs = mutableMapOf<UUID, Job>()

    /** 加载中缓存的最新变换 */
    private val pendingTransforms = mutableMapOf<UUID, TransformSnapshot>()

    /**
     * 已扫描到的网格数据(用于保存)。
     *
     * 扫描时实时写入,保存时一次性落盘。
     */
    private val scannedMeshes = mutableMapOf<String, SavedMesh>()

    private var subscription: Job? = null
    private var scope: CoroutineScope? = null
    private var addEntity: ((Entity) -> Unit)? = null
    private var meshRoot: Entity? = null

    private data class TransformSnapshot(
        val position: Vector3,
        /**
         * 旋转用 EulerAngles。
         * ⚠️ `Anchor.transform.rotation` 的类型是 **EulerAngles**,不是 Quat。
         *    第一次按 Quat 写,编译报 "actual type is 'EulerAngles'"。
         *    应用时用 `setEulerAngles()`。
         */
        val rotation: EulerAngles,
    )

    // ==================================================================
    // 实时扫描
    // ==================================================================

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
        replaying.value = false

        buildRoot(add)

        // ══════════════════════════════════════════════════════════════
        // ⚠️ 严格按官方推荐的顺序:
        //      1) 先 collect 增量事件
        //      2) 再 start()
        //      3) 最后用 loadAllAnchors() 拉快照补齐
        //
        //    为什么顺序不能变:
        //      anchorUpdates() 是**增量事件流**(ADDED/UPDATED/REMOVED),
        //      没有全量重发机制。如果先 start() 再订阅,
        //      在 start 到订阅之间已经 ADDED 过的网格**永远不会再发**,
        //      表现就是「房间只扫出来一半」。
        //
        //    为什么还要 loadAllAnchors():
        //      订阅前就存在的网格只存在于快照里,增量流不会补发。
        // ══════════════════════════════════════════════════════════════
        subscription = sc.launch {
            MeshTrackingManager.anchorUpdates().collect { update ->
                onAnchorUpdate(update)
            }
        }

        MeshTrackingManager.start()
        running = true

        sc.launch {
            val anchors = runCatching { MeshTrackingManager.loadAllAnchors() }
                .onFailure { android.util.Log.w(TAG, "loadAllAnchors failed: ${it.message}") }
                .getOrNull()
            if (!anchors.isNullOrEmpty()) {
                android.util.Log.i(TAG, "SpatialMesh: snapshot ${anchors.size} anchors")
                anchors.forEach { anchor ->
                    val uuid = anchor.anchorUUID
                    if (!meshEntities.containsKey(uuid)) {
                        cacheMeshData(anchor)
                        pendingTransforms[uuid] = TransformSnapshot(
                            anchor.transform.position,
                            anchor.transform.rotation,
                        )
                        loadJobs[uuid] = sc.launch { loadMesh(anchor) }
                    }
                }
            }
        }

        android.util.Log.i(
            TAG,
            "SpatialMesh: started, state=${runCatching { MeshTrackingManager.state }.getOrNull()}",
        )
    }

    /** 停止扫描并清理实体(本地存档不受影响) */
    fun stop() {
        if (!running) return
        running = false
        runCatching { subscription?.cancel() }
        subscription = null
        runCatching { MeshTrackingManager.stop() }
        loadJobs.values.forEach { runCatching { it.cancel() } }
        loadJobs.clear()
        pendingTransforms.clear()
        clearEntities()
        runCatching { scope?.cancel() }
        scope = null
        running = false
        android.util.Log.i(TAG, "SpatialMesh: stopped")
    }

    // ==================================================================
    // 存档:保存 / 恢复
    // ==================================================================

    /**
     * 把当前扫描到的网格保存到本地。
     *
     * 这就是"再次打开时回到这个房间"的关键 ——
     * 系统给的网格只在当前会话有效,必须自己存下来。
     *
     * @return 保存了多少个网格
     */
    fun saveToDisk(context: Context): Int {
        if (scannedMeshes.isEmpty()) {
            android.util.Log.w(TAG, "SpatialMesh.save: nothing scanned yet")
            return 0
        }
        val snapshot = scannedMeshes.toMap()
        // 写文件较慢(几 MB),放 IO 线程。
        //
        // ⚠️ 不能用 `scope?.launch`:scope 只在 start() 里创建,
        //    如果用户没开扫描(比如模拟器 / 从存档恢复后),scope 是 null,
        //    文件永远不会被写 —— 第一次实现就是这里漏了。
        //    所以用独立的 CoroutineScope,和扫描生命周期解耦。
        CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            runCatching {
                val arr = JSONArray()
                snapshot.values.forEach { m ->
                    arr.put(
                        JSONObject().apply {
                            put("uuid", m.uuid)
                            put("pos", m.positions.toJsonArray())
                            put("idx", m.indices.toJsonArray())
                            put("p", JSONArray().apply {
                                put(m.px.toDouble()); put(m.py.toDouble()); put(m.pz.toDouble())
                            })
                            put("r", JSONArray().apply {
                                put(m.rx.toDouble()); put(m.ry.toDouble()); put(m.rz.toDouble())
                            })
                            put("b", JSONArray().apply {
                                put(m.boxX.toDouble()); put(m.boxY.toDouble()); put(m.boxZ.toDouble())
                            })
                        },
                    )
                }
                val f = File(context.filesDir, FILE_NAME)
                f.writeText(arr.toString())
                android.util.Log.i(
                    TAG,
                    "SpatialMesh.save: ${snapshot.size} meshes -> ${f.absolutePath} " +
                        "(${f.length() / 1024} KB)",
                )
            }.onFailure {
                android.util.Log.e(TAG, "SpatialMesh.save failed: ${it.message}")
            }
        }
        return snapshot.size
    }

    /** 本地是否已经有保存好的房间 */
    fun hasSaved(context: Context): Boolean =
        File(context.filesDir, FILE_NAME).let { it.exists() && it.length() > 0 }

    /** 删除本地存档 */
    fun clearSaved(context: Context) {
        runCatching { File(context.filesDir, FILE_NAME).delete() }
        android.util.Log.i(TAG, "SpatialMesh: saved room cleared")
    }

    /**
     * 调试专用:注入一份假的房间网格数据,用于在**模拟器**上验证
     * "保存 → 恢复"这条链路。
     *
     * 为什么需要:模拟器不产生真实空间网格(`state=PAUSED`,0 个网格),
     * 所以没法验证存档逻辑。这里造一个最简单的东西 ——
     * 一个 2m×2m 的地面 + 四面 2m 高的墙,构成一个封闭的小房间。
     *
     * 在真机上这个函数用不到(有真网格),但在模拟器上能证明:
     *   · 顶点/索引序列化正确
     *   · JSON 写入/读回正确
     *   · MeshResource.createWithMeshModel 能重建
     *   · 位姿(位置/旋转)能还原
     *
     * @return 注入的网格数(1 —— 整间房作为一个网格)
     */
    fun injectFakeRoomForTest(add: (Entity) -> Unit): Int {
        val side = 2.0f          // 2m 见方
        val h = 2.0f             // 2m 高
        val y = 1.4f             // 地面上方 1.4m(视线高度附近)
        // 顶点:底面 4 角 + 顶面 4 角
        val positions = floatArrayOf(
            -side, y - h / 2, -side,
             side, y - h / 2, -side,
             side, y - h / 2,  side,
            -side, y - h / 2,  side,
            -side, y + h / 2, -side,
             side, y + h / 2, -side,
             side, y + h / 2,  side,
            -side, y + h / 2,  side,
        )
        // 索引:地面 2 三角 + 顶面 2 三角 + 四面墙各 2 三角 = 12 三角 = 36 索引
        val indices = intArrayOf(
            // 地面
            0, 1, 2, 0, 2, 3,
            // 顶面
            4, 6, 5, 4, 7, 6,
            // 前墙
            0, 4, 5, 0, 5, 1,
            // 右墙
            1, 5, 6, 1, 6, 2,
            // 后墙
            2, 6, 7, 2, 7, 3,
            // 左墙
            3, 7, 4, 3, 4, 0,
        )
        val uuid = UUID.randomUUID().toString()
        scannedMeshes[uuid] = SavedMesh(
            uuid = uuid,
            positions = positions,
            indices = indices,
            px = 0f, py = 0f, pz = 0f,
            rx = 0f, ry = 0f, rz = 0f,
            boxX = side * 2, boxY = h, boxZ = side * 2,
        )
        android.util.Log.i(
            TAG,
            "SpatialMesh: injected FAKE room (${positions.size / 3} verts, " +
                "${indices.size / 3} tris) — 仅用于模拟器验证存档链路",
        )
        return 1
    }

    /**
     * 从本地存档重建房间 —— **不需要重新扫描**。
     *
     * 用户要的"再次打开时像回到这个房间",走的就是这条路径:
     * 不启动 MeshTrackingManager,直接读文件 → MeshModel → MeshResource。
     */
    fun loadFromDisk(context: Context, add: (Entity) -> Unit): Int {
        val f = File(context.filesDir, FILE_NAME)
        if (!f.exists() || f.length() == 0L) {
            android.util.Log.i(TAG, "SpatialMesh.load: no saved room")
            return 0
        }
        addEntity = add
        val sc = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
        scope = sc
        replaying.value = true
        buildRoot(add)

        var count = 0
        sc.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { f.readText() }.getOrNull()
            } ?: return@launch

            val arr = runCatching { JSONArray(text) }.getOrNull() ?: return@launch
            android.util.Log.i(TAG, "SpatialMesh.load: ${arr.length()} meshes from disk")

            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val positions = o.optJSONArray("pos")?.toFloatArray3() ?: continue
                val indices = o.optJSONArray("idx")?.toIntArray_() ?: continue
                if (positions.isEmpty() || indices.isEmpty()) continue
                if (indices.size % 3 != 0) {
                    // 官方明确要求:索引数必须是 3 的倍数,否则会抛异常/渲染错乱
                    android.util.Log.w(TAG, "SpatialMesh.load: bad index count, skip")
                    continue
                }
                val p = o.optJSONArray("p")
                val r = o.optJSONArray("r")
                val b = o.optJSONArray("b")?.let { ba ->
                    floatArrayOf(
                        ba.optDouble(0).toFloat(),
                        ba.optDouble(1).toFloat(),
                        ba.optDouble(2).toFloat(),
                    )
                }
                val uuidStr = o.optString("uuid")
                val uuid = runCatching { UUID.fromString(uuidStr) }.getOrNull()
                    ?: UUID.randomUUID()

                val mesh = createMeshFromData(positions, indices, b) ?: continue
                val entity = Entity().apply {
                    setName("saved_mesh_$uuid")
                    components.set(ModelComponent(mesh, buildMaterial()))
                    components.set(TransformComponent())
                }
                entity.components[TransformComponent::class.java]?.apply {
                    if (p != null) {
                        setPosition(
                            Vector3(
                                p.optDouble(0).toFloat(),
                                p.optDouble(1).toFloat(),
                                p.optDouble(2).toFloat(),
                            ),
                        )
                    }
                    if (r != null) {
                        setEulerAngles(
                            EulerAngles(
                                r.optDouble(0).toFloat(),
                                r.optDouble(1).toFloat(),
                                r.optDouble(2).toFloat(),
                            ),
                        )
                    }
                }
                meshRoot?.addChild(entity) ?: add(entity)
                entity.enabled = visible.value
                meshEntities[uuid] = entity
                meshResources[uuid] = mesh
                count++
            }
            meshCount.value = count
            android.util.Log.i(TAG, "SpatialMesh.load: rebuilt $count meshes (replay mode)")
        }
        return count
    }

    // ==================================================================
    // 显示控制
    // ==================================================================

    fun setVisible(v: Boolean) {
        visible.value = v
        meshRoot?.enabled = v
        android.util.Log.i(TAG, "SpatialMesh: visible=$v (${meshEntities.size})")
    }

    fun toggle() = setVisible(!visible.value)

    fun setStyle(s: MeshStyle) {
        if (style == s) return
        style = s
        // 材质变了,重建全部网格(顶点数据还在,不用重新扫描)
        val entries = meshEntities.entries.toList()
        entries.forEach { (uuid, e) ->
            val m = e.components[ModelComponent::class.java] ?: return@forEach
            runCatching {
                // 换材质:新 Entity 替换旧的
                val saved = scannedMeshes[uuid.toString()]
                e.destroy()
                meshEntities.remove(uuid)
                meshResources.remove(uuid)
                if (saved != null) {
                    val newMesh = createMeshFromData(saved.positions, saved.indices, null) ?: return@forEach
                    val ne = Entity().apply {
                        setName("mesh_$uuid")
                        components.set(ModelComponent(newMesh, buildMaterial()))
                        components.set(TransformComponent())
                        enabled = visible.value
                    }
                    ne.components[TransformComponent::class.java]?.apply {
                        setPosition(Vector3(saved.px, saved.py, saved.pz))
                        setEulerAngles(EulerAngles(saved.rx, saved.ry, saved.rz))
                    }
                    meshRoot?.addChild(ne) ?: addEntity?.invoke(ne)
                    meshEntities[uuid] = ne
                    meshResources[uuid] = newMesh
                }
            }
        }
        meshCount.value = meshEntities.size
        android.util.Log.i(TAG, "SpatialMesh: style -> $s")
    }

    // ==================================================================
    // 内部
    // ==================================================================

    private fun buildRoot(add: (Entity) -> Unit) {
        meshRoot?.let { runCatching { it.destroy() } }
        val rootEntity = Entity().apply {
            setName("spatial_mesh_root")
            enabled = visible.value
        }
        add(rootEntity)
        meshRoot = rootEntity
    }

    private fun clearEntities() {
        meshEntities.values.forEach { runCatching { it.destroy() } }
        meshEntities.clear()
        meshResources.clear()
        runCatching { meshRoot?.destroy() }
        meshRoot = null
        meshCount.value = 0
    }

    private fun onAnchorUpdate(update: AnchorUpdate<MeshAnchor>) {
        val anchor = update.anchor
        val uuid = anchor.anchorUUID

        when (update.event) {
            AnchorUpdate.Event.ADDED, AnchorUpdate.Event.UPDATED -> {
                // 同一个网格变了:先取消旧任务,防止旧位置覆盖新位置
                loadJobs.remove(uuid)?.cancel()
                pendingTransforms[uuid] = TransformSnapshot(
                    anchor.transform.position,
                    anchor.transform.rotation,
                )
                loadJobs[uuid] = scope?.launch { loadMesh(anchor) } ?: return
            }
            AnchorUpdate.Event.REMOVED -> {
                loadJobs.remove(uuid)?.cancel()
                pendingTransforms.remove(uuid)
                meshEntities.remove(uuid)?.let { runCatching { it.destroy() } }
                meshResources.remove(uuid)?.let { runCatching { it.close() } }
                scannedMeshes.remove(uuid.toString())
                meshCount.value = meshEntities.size
            }
            else -> {}
        }
    }

    /** 把 MeshAnchor 的几何数据存进 scannedMeshes(用于落盘) */
    private fun cacheMeshData(anchor: MeshAnchor) {
        val verts = anchor.vertices
        val idxs = anchor.indices
        if (verts.isEmpty() || idxs.isEmpty() || idxs.size % 3 != 0) return
        val flat = FloatArray(verts.size * 3)
        verts.forEachIndexed { i, v ->
            flat[i * 3] = v.x
            flat[i * 3 + 1] = v.y
            flat[i * 3 + 2] = v.z
        }
        scannedMeshes[anchor.anchorUUID.toString()] = SavedMesh(
            uuid = anchor.anchorUUID.toString(),
            positions = flat,
            indices = idxs.toIntArray(),
            px = anchor.transform.position.x,
            py = anchor.transform.position.y,
            pz = anchor.transform.position.z,
            // ⚠️ EulerAngles 的字段是 pitch/yaw/roll,**不是** x/y/z。
            //    第一次按 x/y/z 写,编译报 "Unresolved reference: x"。
            //    对应 setEulerAngles(EulerAngles(pitch, yaw, roll))。
            rx = anchor.transform.rotation.pitch,
            ry = anchor.transform.rotation.yaw,
            rz = anchor.transform.rotation.roll,
            boxX = anchor.boundingBoxSize.x,
            boxY = anchor.boundingBoxSize.y,
            boxZ = anchor.boundingBoxSize.z,
        )
    }

    private suspend fun loadMesh(anchor: MeshAnchor) {
        // 几何数据在 IO 线程处理(几万顶点 + 数组转换,主线程会卡)
        val mesh: MeshResource = withContext(Dispatchers.IO) {
            runCatching {
                // 先缓存原始数据(用于落盘)
                cacheMeshData(anchor)
                // 顶点转平铺数组
                val vs = anchor.vertices
                val flat = FloatArray(vs.size * 3)
                vs.forEachIndexed { i, v ->
                    flat[i * 3] = v.x
                    flat[i * 3 + 1] = v.y
                    flat[i * 3 + 2] = v.z
                }
                createMeshFromData(
                    positions = flat,
                    indices = anchor.indices.toIntArray(),
                    boxSize = floatArrayOf(
                        anchor.boundingBoxSize.x,
                        anchor.boundingBoxSize.y,
                        anchor.boundingBoxSize.z,
                    ),
                )
            }.getOrNull()
        } ?: return

        if (!running) return

        val uuid = anchor.anchorUUID
        val entity = Entity().apply {
            setName("mesh_$uuid")
            components.set(ModelComponent(mesh, buildMaterial()))
            components.set(TransformComponent())
        }

        pendingTransforms.remove(uuid)?.let { t ->
            entity.components[TransformComponent::class.java]?.apply {
                setPosition(t.position)
                setEulerAngles(t.rotation)
            }
        }

        // UPDATED 时替换旧实体
        meshEntities.remove(uuid)?.let { runCatching { it.destroy() } }
        meshResources.remove(uuid)?.let { runCatching { it.close() } }

        meshRoot?.addChild(entity) ?: addEntity?.invoke(entity)
        entity.enabled = visible.value
        meshEntities[uuid] = entity
        meshResources[uuid] = mesh
        meshCount.value = meshEntities.size
    }

    /**
     * 从平铺的顶点/索引数据创建 MeshResource。
     *
     * ⚠️ 官方明确要求(caution 一节):
     *    · 索引长度必须是 3 的倍数
     *    · 所有索引值不能超过顶点数组的最大下标
     *    · 否则会抛异常或渲染错乱
     */
    private fun createMeshFromData(
        positions: FloatArray,
        indices: IntArray,
        boxSize: FloatArray?,
    ): MeshResource? {
        if (positions.size < 9 || indices.isEmpty()) return null
        if (indices.size % 3 != 0) return null

        val vertexCount = positions.size / 3
        // 索引越界检查 —— 官方 caution 明确提到这条,不检查会崩
        indices.forEach { if (it < 0 || it >= vertexCount) return null }

        val verts = ArrayList<Vector3>(vertexCount)
        var i = 0
        while (i < positions.size) {
            verts.add(Vector3(positions[i], positions[i + 1], positions[i + 2]))
            i += 3
        }
        val model = MeshModel(positions = verts, triangleIndices = indices.toList())

        val bounds = if (boxSize != null && boxSize.size >= 3) {
            BoundingBox(
                center = Vector3.ZERO,
                halfExtent = Vector3(boxSize[0] * 0.5f, boxSize[1] * 0.5f, boxSize[2] * 0.5f),
            )
        } else {
            computeBounds(verts)
        }

        return runCatching {
            MeshResource.createWithMeshModel(model = model, bounds = bounds, name = "liuguang_mesh")
        }.onFailure {
            android.util.Log.w(TAG, "createWithMeshModel failed: ${it.message}")
        }.getOrNull()
    }

    private fun computeBounds(verts: List<Vector3>): BoundingBox {
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
        verts.forEach { p ->
            if (p.x < minX) minX = p.x; if (p.x > maxX) maxX = p.x
            if (p.y < minY) minY = p.y; if (p.y > maxY) maxY = p.y
            if (p.z < minZ) minZ = p.z; if (p.z > maxZ) maxZ = p.z
        }
        return BoundingBox(
            center = Vector3((minX + maxX) * 0.5f, (minY + maxY) * 0.5f, (minZ + maxZ) * 0.5f),
            halfExtent = Vector3((maxX - minX) * 0.5f, (maxY - minY) * 0.5f, (maxZ - minZ) * 0.5f),
        )
    }

    /**
     * 构建网格材质。
     *
     * 为什么用 UnlitMaterial 而不是 PhysicallyBasedMaterial:
     *   网格是"空间的抽象表示",不该被场景光照影响。
     *   PBR 会出现"背光面全黑",房间看起来像破了个洞。
     *   Unlit 保证每个面亮度一致。
     *
     * 另外:官方示例这一步**没有提供法线**,文档 caution 里明确说
     * "如果用需要光照的材质,必须提供法线,否则光照效果错误"。
     * 用 Unlit 正好绕开这个问题 —— 这也是选它的第二个原因。
     */
    private fun buildMaterial(): UnlitMaterial {
        return UnlitMaterial.create().apply {
            // 冷调青蓝,和「留光」的 LINK START 色系一致
            setBaseColor(Color4(0.55f, 0.78f, 0.92f, 1f))
            setBlendingMode(BlendingMode.TRANSPARENT)
            // 双面渲染:站在房间内部时背面的墙也要可见
            // (单面剔除会看到大量"空洞",房间不成形)
            setCullingMode(MaterialCullingMode.NONE)
            when (style) {
                MeshStyle.WIREFRAME -> {
                    setPolygonFillMode(PolygonFillMode.LINE)
                    setOpacity(0.35f)
                }
                MeshStyle.SOLID -> {
                    setOpacity(0.18f)
                }
            }
        }
    }
}

// ======================================================================
// JSON 序列化辅助
// ======================================================================

/** FloatArray -> JSON 数组(坐标保留 3 位小数,能省一半体积) */
private fun FloatArray.toJsonArray(): JSONArray {
    val arr = JSONArray()
    forEach { v ->
        // 保留 3 位小数:网格精度 1mm 已经足够,而且能显著压缩体积
        arr.put(String.format("%.3f", v).toDouble())
    }
    return arr
}

private fun IntArray.toJsonArray(): JSONArray {
    val arr = JSONArray()
    forEach { arr.put(it) }
    return arr
}

/** JSON 数组(平铺 xyz)-> FloatArray */
private fun JSONArray?.toFloatArray3(): FloatArray? {
    if (this == null) return null
    if (length() < 9) return null
    val out = FloatArray(length())
    for (i in 0 until length()) {
        out[i] = optDouble(i).toFloat()
    }
    return out
}

private fun JSONArray?.toIntArray_(): IntArray? {
    if (this == null) return null
    if (length() < 3) return null
    val out = IntArray(length())
    for (i in 0 until length()) {
        out[i] = optInt(i)
    }
    return out
}
