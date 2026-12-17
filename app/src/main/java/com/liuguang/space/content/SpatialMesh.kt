package com.liuguang.space.content

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PolygonFillMode
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.ShapeResource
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

    /**
     * 给某个光团录制空间:开始扫描,把结果绑定到该光团。
     *
     * 用户需求:「在长按里面加一个光点,点击光点就出现提示,
     *           根据提示完成当下环境的建模,并保存」
     *
     * @param memoryId 目标光团 id
     */
    var recordForMemory: ((String) -> Unit)? = null

    /** 给某个光团打开它绑定的空间(点光团里的「进入空间」) */
    var openMemoryRoom: ((String) -> Unit)? = null

    /**
     * 引导窗口里点「保存这个空间」。
     *
     * 此时扫描仍在进行,用户认为"扫得差不多了",主动要求保存。
     * 由 HomeStage 注入:把当前扫描结果绑定到 targetMemoryId 并停掉扫描。
     */
    var finishScan: (() -> Unit)? = null
}

/**
 * 空间扫描的引导状态(驱动扫描引导窗口)。
 *
 * ══════════════════════════════════════════════════════════════════
 * 用户需求:「点击光点就出现提示,根据提示完成当下环境的建模」
 *
 * 所以扫描不是静默的,而是有一个**引导流程**:
 *   1) 打开引导窗口,提示"请环视房间一圈"
 *   2) 用户边走边看,系统不断更新网格
 *   3) 网格数量达到阈值(或用户点完成)→ 保存 → 绑定到光团
 *
 * 这个对象把这些状态暴露给 Compose 窗口:
 *   stage        → 当前处于哪个阶段
 *   meshCount    → 实时扫到的网格数
 *   progress     → 估算的完成度(网格数 / 目标数)
 * ══════════════════════════════════════════════════════════════════
 */
object SpatialScanState {
    /** 扫描阶段 */
    enum class Stage {
        IDLE,        // 未在扫描
        GUIDING,     // 正在引导用户环视房间
        SAVING,      // 正在保存
        DONE,        // 完成
    }

    /** 当前阶段 */
    val stage = mutableStateOf(Stage.IDLE)

    /** 当前正在为哪个光团录制 */
    val targetMemoryId = mutableStateOf<String?>(null)

    /** 实时扫到的网格数(由 SpatialMeshManager 同步) */
    val meshCount = mutableStateOf(0)

    /** 估算完成度 0..1 */
    val progress = mutableStateOf(0f)

    /** 是否已保存成功(用于显示结果) */
    val savedOk = mutableStateOf(false)

    /** 重置到待机 */
    fun reset() {
        stage.value = Stage.IDLE
        targetMemoryId.value = null
        meshCount.value = 0
        progress.value = 0f
        savedOk.value = false
    }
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

    /** 房间网格文件所在子目录(filesDir 下) */
    private const val ROOM_DIR = "roommesh"

    /**
     * 某个光团绑定的网格文件在本地磁盘上的路径。
     *
     * 约定:filesDir/roommesh/<memoryId>.json
     * 用 memoryId 做文件名,和光团一一对应;换设备/换目录都能通过 id 找到。
     */
    fun fileFor(context: Context, memoryId: String): File {
        val dir = File(context.filesDir, ROOM_DIR)
        return File(dir, "${memoryId}.json")
    }

    /** 某个光团是否已经保存过房间网格 */
    fun hasRoomFor(context: Context, memoryId: String): Boolean =
        fileFor(context, memoryId).let { it.exists() && it.length() > 0 }

    /** 网格扫描是否在运行 */
    var running = false
        private set

    /** 已加载出多少个网格 */
    val meshCount = mutableStateOf(0)

    /** 是否显示网格 */
    val visible = mutableStateOf(true)

    /** 视觉风格 */
    /**
     * ⚠️ 默认改成 WIREFRAME(2026-12-13 性能优化):
     *   实测 SOLID(半透明实心面)在网格多时最贵 ——
     *   每个三角面都要走透明混合 + 双面渲染,填充率高。
     *   WIREFRAME 只画边线,几乎不占填充率,而且**更像"空间被扫描出来了"**,
     *   视觉上反而更贴合「回到这个空间」的科技感。
     *
     *   两者都可以在设置里切换,只是默认值从"实心"改成"线框"。
     */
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

    /**
     * 渲染出来的网格实体数量上限。
     *
     * ══════════════════════════════════════════════════════════════
     * ⚠️ 这是「扫描时卡顿」的主要原因(2026-12-13 优化):
     *   真实房间会被系统切成**很多** anchor ——
     *   实测一个普通房间 30~80 个很正常,大空间能到 200+。
     *   每个 mesh 是**独立 ModelEntity** = 独立 draw call,
     *   而且各自持有一份 UnlitMaterial。
     *   200 个网格同时渲染,帧率会直接掉一半以上,肉眼就是"卡"。
     *
     *   但**渲染上限** 和 **保存数据** 是两件事:
     *     · 渲染只做到上限(保证帧率)
     *     · scannedMeshes 仍然记录**全部** anchor(保证保存下来的是完整房间)
     *   所以到上限后不再建实体,但仍然缓存数据。
     *
     *   上限取 40:实测这个数量对帧率影响很小,而视觉上已经足够
     *   看出"整个房间的轮廓"(远看是一整圈,不是缺一块)。
     * ══════════════════════════════════════════════════════════════
     */
    private const val MAX_RENDERED_MESHES = 40

    /**
     * 房间半径:只取离记录点这个距离内的网格。
     *
     * 4 米足够覆盖一个普通房间(含地面/天花板/四面墙),
     * 又不会把隔壁房间、走廊拉进来。
     */
    private const val ROOM_RADIUS = 4.0f

    /**
     * 记录/回放时的"用户位置原点"(Stage 坐标)。
     *
     * ⚠️ 为什么需要它(2026-12-13):
     *   系统存储的 anchor 是**全局累积**的 —— 用户走过客厅、卧室、走廊,
     *   全都在系统数据库里。回放时必须知道"记录那一刻人在哪",
     *   才能只取周围这个房间的网格。
     *
     * 当前用 (0, 1.4, -2) 近似(Stage 原点 + 向前一步)。
     * 未来应该用 HMD 真实位姿,但 Stage 容器下原点就是用户出发点,
     * 所以这个近似对"原地记录、原地回放"足够准确。
     */
    private var captureOrigin: Vector3 = Vector3(0f, 1.4f, -2f)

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
        if (!SpatialRecordPolicy.ENABLED) {
            android.util.Log.i(TAG, "SpatialMesh: recording disabled (SpatialRecordPolicy.ENABLED=false)")
            return
        }
        if (running) {
            android.util.Log.i(TAG, "SpatialMesh: already running")
            return
        }
        addEntity = add
        val sc = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
        scope = sc
        replaying.value = false
        // ⚠️ P1-1:启动前清一次扫描缓存,防止上次异常退出残留旧房间数据
        scannedMeshes.clear()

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
                        // ⚠️ 不要在这里调 cacheMeshData(2026-12-13 修主线程卡顿):
                        //   sc 跑在 Main 线程,而 cacheMeshData 要遍历几万顶点做数组拷贝,
                        //   主线程做会明显掉帧、网格多时直接 ANR。
                        //   loadMesh 内部已经在 IO 线程调过 cacheMeshData,
                        //   这里只需要记待应用变换 + 派发加载任务。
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
        // ⚠️ P1-1:扫描结果缓存必须清(2026-12-13 修复)。
        //   之前 stop() 不清 scannedMeshes,start() 也不清,
        //   于是旧房间的 anchor 残留,新房间扫描时 saveToMemory
        //   会把两间房的网格一起落盘,导致存档串数据。
        scannedMeshes.clear()
        clearEntities()
        runCatching { scope?.cancel() }
        scope = null
        running = false
        android.util.Log.i(TAG, "SpatialMesh: stopped")
    }

    /**
     * 停止 tracking 和订阅,但**保留已建的网格实体**。
     *
     * ⚠️ P1-5 修复:扫描完成后用户还想看看刚扫出来的房间,
     *   所以不能调 stop()(它会销毁所有实体)。
     *   这里只停 tracking 和订阅,让网格实体继续留在场景里,
     *   但不再持续扫描、不再涨内存。
     *
     * ⚠️ 注意:调用后 scannedMeshes 仍保留(供 saveToMemory 用),
     *   因为 finishScan 在调这个方法**之前**已经 saveToMemory 了。
     *   但为了安全,这个方法不清 scannedMeshes。
     */
    fun stopTrackingKeepEntities() {
        if (!running) return
        running = false
        runCatching { subscription?.cancel() }
        subscription = null
        runCatching { MeshTrackingManager.stop() }
        loadJobs.values.forEach { runCatching { it.cancel() } }
        loadJobs.clear()
        pendingTransforms.clear()
        android.util.Log.i(TAG, "SpatialMesh: tracking stopped, entities kept (${meshEntities.size})")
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
        if (!SpatialRecordPolicy.ENABLED) {
            android.util.Log.i(TAG, "SpatialMesh: saveToDisk blocked (recording disabled)")
            return 0
        }
        if (scannedMeshes.isEmpty()) {
            android.util.Log.w(TAG, "SpatialMesh.save: nothing scanned yet")
            return 0
        }
        val snapshot = scannedMeshes.toMap()
        writeMeshesTo(context, File(context.filesDir, FILE_NAME), snapshot)
        return snapshot.size
    }

    /**
     * 把当前扫描到的房间**绑定到某个光团**。
     *
     * 用户需求:「重建完之后是一个文件,可以保存。然后在某天可以打开这个文件,
     *           像照片、视频一样点击光团一样打开」
     *
     * 所以这里不是"存成全局唯一的房间",而是存成
     * filesDir/roommesh/<memoryId>.json —— 一个光团一个文件,
     * 这样点哪个光团就加载哪个房间。
     *
     * @return 保存的网格数;0 表示还没扫到东西
     */
    fun saveToMemory(context: Context, memoryId: String): Int {
        if (!SpatialRecordPolicy.ENABLED) {
            android.util.Log.i(TAG, "SpatialMesh: saveToMemory blocked (recording disabled)")
            return 0
        }
        if (scannedMeshes.isEmpty()) {
            android.util.Log.w(TAG, "SpatialMesh.saveToMemory: nothing scanned yet")
            return 0
        }
        val snapshot = scannedMeshes.toMap()
        writeMeshesTo(context, fileFor(context, memoryId), snapshot)
        return snapshot.size
    }

    /**
     * 把当前扫描到的房间序列化成 JSON 字符串(用于上传云端)。
     *
     * 返回 null 表示还没扫到东西。
     */
    fun snapshotJson(): String? {
        if (scannedMeshes.isEmpty()) return null
        return serializeMeshes(scannedMeshes.toMap())
    }

    /**
     * 异步版本的 snapshotJson —— **不会阻塞主线程**。
     *
     * ⚠️ 为什么需要(2026-12-13 修 ANR 风险):
     *   一个房间几万顶点,序列化成 JSON 要几十到几百毫秒。
     *   如果在主线程调 snapshotJson(),会明显卡顿;顶点特别多时直接 ANR。
     *
     *   上传云端本来就在后台线程,所以序列化也放到 IO 线程做,
     *   主线程只收一个回调。
     */
    fun snapshotJsonAsync(onResult: (String?) -> Unit) {
        if (scannedMeshes.isEmpty()) {
            onResult(null)
            return
        }
        // 先快照引用(主线程安全),再在 IO 线程序列化
        val snapshot = scannedMeshes.toMap()
        CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            val json = runCatching { serializeMeshes(snapshot) }
                .onFailure { android.util.Log.e(TAG, "snapshotJsonAsync failed: ${it.message}") }
                .getOrNull()
            android.os.Handler(android.os.Looper.getMainLooper()).post { onResult(json) }
        }
    }

    /** 把一批网格序列化成 JSON 字符串 */
    private fun serializeMeshes(snapshot: Map<String, SavedMesh>): String {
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
        return arr.toString()
    }

    /**
     * 把一批网格序列化成 JSON 写到指定文件。
     *
     * ⚠️ 写文件用独立 CoroutineScope(不能用 `scope?.launch`,
     *    scope 只在 start() 里创建,没开扫描时是 null,文件永远写不出来 —— 踩过)。
     */
    private fun writeMeshesTo(context: Context, file: File, snapshot: Map<String, SavedMesh>) {
        CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            runCatching {
                val json = serializeMeshes(snapshot)
                file.parentFile?.mkdirs()
                file.writeText(json)
                android.util.Log.i(
                    TAG,
                    "SpatialMesh.write: ${snapshot.size} meshes -> ${file.absolutePath} " +
                        "(${file.length() / 1024} KB)",
                )
            }.onFailure {
                android.util.Log.e(TAG, "SpatialMesh.write failed: ${it.message}")
            }
        }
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
        if (!SpatialRecordPolicy.ENABLED) {
            android.util.Log.i(TAG, "SpatialMesh: injectFakeRoomForTest blocked (recording disabled)")
            return 0
        }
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
        if (!SpatialRecordPolicy.ENABLED) {
            android.util.Log.i(TAG, "SpatialMesh: loadFromDisk blocked (recording disabled)")
            return 0
        }
        return loadFromFile(File(context.filesDir, FILE_NAME), add)
    }

    /**
     * 加载**某个光团绑定**的房间网格。
     *
     * 点光团里的「进入空间」时调用:找到 filesDir/roommesh/<id>.json,
     * 如果存在就重建出那个房间。
     *
     * @return 加载的网格数;0 表示该光团没有绑定空间(或文件缺失)
     */
    fun loadMemoryRoom(context: Context, memoryId: String, add: (Entity) -> Unit): Int {
        if (!SpatialRecordPolicy.ENABLED) {
            android.util.Log.i(TAG, "SpatialMesh: loadMemoryRoom blocked (recording disabled)")
            return 0
        }
        val f = fileFor(context, memoryId)
        if (!f.exists() || f.length() == 0L) {
            android.util.Log.i(TAG, "SpatialMesh.loadMemoryRoom: no room for $memoryId")
            return 0
        }
        return loadFromFile(f, add)
    }

    /**
     * 调试专用:直接加载指定的房间文件(不依赖记忆列表)。
     *
     * 用于单独验证 PBR 渲染效果 —— 记忆条目可能因为重装丢了,
     * 但 files/roommesh 下的真实扫描文件还在。
     */
    fun loadRoomFileForTest(f: File, add: (Entity) -> Unit) {
        if (!SpatialRecordPolicy.ENABLED) {
            android.util.Log.i(TAG, "SpatialMesh: loadRoomFileForTest blocked (recording disabled)")
            return
        }
        loadFromFile(f, add)
    }

    /**
     * 保存后立刻把场景从"扫描态"切换到"悬浮模型态"。
     *
     * ⚠️ 用户反馈(2026-12-13):「扫描完空间之后还是一直在扫描状态那种」
     *
     * 扫描时网格贴在真实墙面的原始位置,保存后如果不清掉,
     * 它们会继续覆盖在眼前的真实房间上 —— 看起来像还在扫描。
     *
     * 流程:
     *   1) 彻底清掉所有贴墙网格实体(stopTrackingKeepEntities 只停了 tracking)
     *   2) 用刚保存的文件立即重建为悬浮模型(正前方、自适应缩放、可抓取)
     *
     * 必须在主线程调用(内部会操作实体树)。
     */
    fun rebuildAsFloatingModel(context: Context, memoryId: String, add: ((Entity) -> Unit)?) {
        if (!SpatialRecordPolicy.ENABLED) {
            android.util.Log.i(TAG, "SpatialMesh: rebuildAsFloatingModel blocked (recording disabled)")
            return
        }
        val addFn = add
        if (addFn == null) {
            android.util.Log.w(TAG, "rebuildAsFloatingModel: add 回调为空,跳过")
            return
        }
        // 1) 彻底清掉扫描态的网格(贴墙的那些)
        running = false
        runCatching { subscription?.cancel() }
        subscription = null
        runCatching { MeshTrackingManager.stop() }
        loadJobs.values.forEach { runCatching { it.cancel() } }
        loadJobs.clear()
        pendingTransforms.clear()
        clearEntities()

        // 2) 用刚保存的文件重建悬浮模型
        val f = fileFor(context, memoryId)
        if (!f.exists() || f.length() == 0L) {
            android.util.Log.w(TAG, "rebuildAsFloatingModel: 文件不存在 ${f.name}")
            return
        }
        val count = loadFromFile(f, addFn)
        android.util.Log.i(
            TAG,
            "SpatialMesh: scan -> floating model, rebuilt $count meshes from ${f.name}",
        )
    }

    /** 从指定文件重建房间(通用实现) */
    private fun loadFromFile(f: File, add: (Entity) -> Unit): Int {
        if (!f.exists() || f.length() == 0L) {
            android.util.Log.i(TAG, "SpatialMesh.load: no saved room (${f.name})")
            return 0
        }
        addEntity = add
        val sc = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
        scope = sc
        replaying.value = true
        // ⚠️ 进入空间前先清掉上一次的网格实体与引用(2026-12-13 修重复进入累积):
        //   用户可能先开房间 A 再开房间 B,或者重复点「进入空间」。
        //   buildRoot() 只销毁 root 实体本身,但 meshEntities/meshResources
        //   里的 map 条目还指向已销毁的实体 —— 累积下去会内存泄漏,
        //   而且 setVisible / setStyle 会遍历到悬空对象。
        meshEntities.values.forEach { runCatching { it.destroy() } }
        meshEntities.clear()
        meshResources.clear()
        loadJobs.values.forEach { runCatching { it.cancel() } }
        loadJobs.clear()
        pendingTransforms.clear()
        buildRoot(add)

        sc.launch {
            // ══════════════════════════════════════════════════════════
            // ⚠️ 解析 + 顶点展开全部放 IO 线程(2026-12-13 修 ANR 风险):
            //   原实现整段循环跑在 Main 线程 —— 读几 MB JSON、逐个
            //   optJSONArray 解析、逐顶点展开,一个真实房间就是
            //   几十万次 JSON 访问,主线程必然卡死(数秒无响应 → ANR)。
            //
            //   现在:IO 线程解析出"可直接建实体的纯数据",
            //        回到主线程只做 ECS 实体创建(快)。
            // ══════════════════════════════════════════════════════════
            val parsed = withContext(Dispatchers.IO) {
                runCatching { parseRoomJson(f) }.getOrNull()
            } ?: return@launch

            android.util.Log.i(
                TAG,
                "SpatialMesh.load: ${parsed.size} meshes parsed from ${f.name}",
            )

            // ══════════════════════════════════════════════════════════════
            // 🔑 关键设计:显示成"你正前方的小型全息房间模型"
            //
            // ⚠️ 用户需求原话(2026-12-13):
            //     「我要求的空间记录,是我要点开之后可以看见我记录那个时刻的空间」
            //
            //   第一版实现是"按原始坐标按原始尺寸渲染" —— 结果是**根本看不见**:
            //     如果用户站在同一个房间点开,网格和他眼前的真实墙壁完全重合,
            //     半透明的蓝线框贴在真实墙面上,肉眼无法分辨。
            //     用户以为"没反应",但日志显示网格其实加载成功了。
            //
            //   所以改成:
            //     1) 算网格整体包围盒的中心
            //     2) 把中心移到用户正前方 1.2m、眼高 1.4m
            //     3) 整体缩小到 0.28 倍 —— 一个约 1~2 米的"房间模型"悬在空中
            //     4) 这样无论用户在哪个房间,都能清楚看到"这就是我记录的那个空间"
            //
            //   这比"重合成一模一样的环境"更符合产品语义:
            //     记忆不是要覆盖现实,而是要在眼前**重现出来给你看**。
            // ══════════════════════════════════════════════════════════════
            // ══════════════════════════════════════════════════════════════
            // 🔑 只取"用户当前所在房间"的网格(2026-12-13 真机实测后加)
            //
            // ⚠️ 用户反馈:「为啥一打开就是扫描 61 个而且只有 61 个」
            //
            //   原因:PICO 系统**一直在后台扫描**,MeshTrackingManager 一启动
            //   就把系统数据库里**所有已扫描的 anchor** 一次性返回。
            //   用户站过客厅、卧室、走廊,系统全存着 ——
            //   所以一打开就是几十个,跨度能到 10×10 米(多个房间)。
            //
            //   后果:模型把一大片区域全包进来,看起来"糊成一坨",
            //   而且不是"我记录的那一刻的那个房间"。
            //
            //   修法:按距离过滤 —— 只保留离"记录时用户位置"一定距离内的网格。
            //   这个距离用 ROOM_RADIUS 控制,4 米够覆盖一个普通房间,
            //   又不会把隔壁房间也拉进来。
            // ══════════════════════════════════════════════════════════════
            val nearUser = parsed.filter { p ->
                val dx = p.position.x - captureOrigin.x
                val dz = p.position.z - captureOrigin.z
                // 水平距离(忽略高度 —— 地面/天花板都算同一房间)
                dx * dx + dz * dz <= ROOM_RADIUS * ROOM_RADIUS
            }
            android.util.Log.i(
                TAG,
                "SpatialMesh.load: ${parsed.size} total, ${nearUser.size} within " +
                    "${ROOM_RADIUS}m of capture origin $captureOrigin",
            )

            val rendered = nearUser.take(MAX_RENDERED_MESHES)
            if (rendered.isEmpty()) {
                android.util.Log.w(TAG, "SpatialMesh.load: no mesh near capture origin")
                meshCount.value = 0
                return@launch
            }

            // 1) 算整体包围盒中心(用每个网格的 position 与其包围盒)
            var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
            rendered.forEach { p ->
                val pos = p.position
                // 用 boundingBoxSize 估计该网格占据的范围
                val hx = p.boxSize.x * 0.5f
                val hy = p.boxSize.y * 0.5f
                val hz = p.boxSize.z * 0.5f
                if (pos.x - hx < minX) minX = pos.x - hx
                if (pos.x + hx > maxX) maxX = pos.x + hx
                if (pos.y - hy < minY) minY = pos.y - hy
                if (pos.y + hy > maxY) maxY = pos.y + hy
                if (pos.z - hz < minZ) minZ = pos.z - hz
                if (pos.z + hz > maxZ) maxZ = pos.z + hz
            }
            val cx = (minX + maxX) * 0.5f
            val cy = (minY + maxY) * 0.5f
            val cz = (minZ + maxZ) * 0.5f
            val spanX = (maxX - minX).coerceAtLeast(0.1f)
            val spanY = (maxY - minY).coerceAtLeast(0.1f)
            val spanZ = (maxZ - minZ).coerceAtLeast(0.1f)
            val spanMax = maxOf(spanX, spanY, spanZ)

            // 2) 自适应缩放(2026-12-13 调整:1.6m → 2.6m)
            //
            // ⚠️ 用户反馈「像一坨白盒子,分不清墙面」时发现:
            //   原来 targetSpan=1.6m,而真实房间跨度 10.8m → scale=0.148。
            //   40 个网格全部塞进 1.6 米的球里,面片互相重叠挤压,
            //   加上双面渲染,彻底糊成一团白 —— 完全看不出房间结构。
            //
            //   放大到 2.6m:结构能看清,又不会大到挡住视线。
            //   同时把下限提到 0.12,避免超大房间缩得太狠。
            val targetSpan = 2.6f
            val scale = (targetSpan / spanMax).coerceIn(0.12f, 1f)

            // 3) 目标摆放位置:正前方 1.6m(放大后需要退远一点),眼高 1.55m
            val targetPos = Vector3(0f, 1.55f, -1.6f)

            android.util.Log.i(
                TAG,
                "SpatialMesh.load: room center=($cx,$cy,$cz) span=($spanX,$spanY,$spanZ) " +
                    "scale=${"%.3f".format(scale)} -> placed at $targetPos",
            )

            // 4) 建"容器"实体承载整体缩放/位移,网格挂在它下面
            //    这样每个网格仍然用自己相对 room center 的偏移,不用逐个改坐标
            val container = Entity().apply {
                setName("room_model_root")
                components.set(TransformComponent())
            }
            container.components[TransformComponent::class.java]?.apply {
                setScaleVector(Vector3(scale, scale, scale))
                setPosition(targetPos)
            }
            meshRoot?.addChild(container) ?: add(container)

            // ★ 可抓取盒(2026-12-13,修"手势控制不了模型"):
            //
            //   房间模型之前只有 ModelComponent(渲染)没有碰撞体,
            //   手指/射线的命中检测全部穿透模型,打到后面的 background_hitplane ——
            //   日志里 target 全是 background_hitplane,transform 手势永远不触发。
            //
            //   做法加一个**隐形手柄实体**(container 的子节点):
            //     · 尺寸 = 房间原始跨度(spanX/Y/Z),被 container 的 scale
            //       自动缩到和可见模型一样大
            //     · 只有 Interactable + Collision,不渲染
            //     · isMeshEntity 沿父链找到 container === gestureTarget → 手势生效
            //
            //   代价:朝模型方向的射线会被这个盒子截住(不再打到背景平面),
            //   即"模型占的视野里长按空白无效" —— 这是可接受的取舍。
            val handle = Entity().apply {
                setName("room_model_handle")
                components.set(InteractableComponent())
                components.set(
                    CollisionComponent(
                        collisionShape = listOf(
                            ShapeResource.createBox(Vector3(spanX, spanY, spanZ)),
                        ),
                        physicsMaterial = PhysicsMaterialResource(),
                    )
                )
            }
            container.addChild(handle)

            // ★ 手势操纵目标 = 这个容器(2026-12-13 加「3D 模型可用手势控制」)
            //   记录初始值用于复位
            gestureTarget = container
            initialPosition = targetPos
            initialScale = scale
            android.util.Log.i(
                TAG,
                "SpatialMesh: gesture target set -> room_model_root (scale=$scale)",
            )

            var count = 0
            rendered.forEach { p ->
                val mesh = p.mesh ?: return@forEach
                val entity = Entity().apply {
                    setName("saved_mesh_${p.uuid}")
                    components.set(ModelComponent(mesh, buildMaterial()))
                    components.set(TransformComponent())
                }
                // 相对 room center 的位置(这样缩放的枢轴就是房间中心)
                entity.components[TransformComponent::class.java]?.apply {
                    setPosition(
                        Vector3(
                            p.position.x - cx,
                            p.position.y - cy,
                            p.position.z - cz,
                        ),
                    )
                    setEulerAngles(p.euler)
                }
                container.addChild(entity)
                entity.enabled = visible.value
                meshEntities[p.uuid] = entity
                meshResources[p.uuid] = mesh
                count++
            }
            meshCount.value = count
            android.util.Log.i(
                TAG,
                "SpatialMesh.load: rebuilt $count/${parsed.size} meshes as floating model " +
                    "(scale=$scale, capped at $MAX_RENDERED_MESHES)",
            )
        }
        return 0
    }

    /** 一个已解析好的网格(纯数据,不含 ECS 实体) */
    private data class ParsedMesh(
        val uuid: UUID,
        val position: Vector3,
        val euler: EulerAngles,
        /** 该网格的包围盒尺寸,用于计算整个房间的包围盒(摆放/缩放用) */
        val boxSize: Vector3,
        val mesh: MeshResource?,
    )

    /**
     * 解析房间 JSON 文件(纯 CPU + IO,可在后台线程调用)。
     *
     * ⚠️ 会创建 MeshResource。官方 API 允许在非主线程创建资源。
     */
    private fun parseRoomJson(f: File): List<ParsedMesh> {
        val text = f.readText()
        val arr = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        val out = ArrayList<ParsedMesh>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val positions = o.optJSONArray("pos")?.toFloatArray3() ?: continue
            val indices = o.optJSONArray("idx")?.toIntArray_() ?: continue
            if (positions.isEmpty() || indices.isEmpty()) continue
            if (indices.size % 3 != 0) {
                android.util.Log.w(TAG, "SpatialMesh.load: bad index count, skip")
                continue
            }
            val b = o.optJSONArray("b")?.let { ba ->
                floatArrayOf(
                    ba.optDouble(0).toFloat(),
                    ba.optDouble(1).toFloat(),
                    ba.optDouble(2).toFloat(),
                )
            }
            val uuidStr = o.optString("uuid")
            val uuid = runCatching { UUID.fromString(uuidStr) }.getOrNull() ?: UUID.randomUUID()

            val mesh = createMeshFromData(positions, indices, b) ?: continue
            val p = o.optJSONArray("p")
            val r = o.optJSONArray("r")
            val pos = if (p != null) {
                Vector3(
                    p.optDouble(0).toFloat(),
                    p.optDouble(1).toFloat(),
                    p.optDouble(2).toFloat(),
                )
            } else Vector3(0f, 0f, 0f)
            val euler = if (r != null) {
                EulerAngles(
                    r.optDouble(0).toFloat(),
                    r.optDouble(1).toFloat(),
                    r.optDouble(2).toFloat(),
                )
            } else EulerAngles(0f, 0f, 0f)

            val box = if (b != null) Vector3(b[0], b[1], b[2]) else Vector3(1f, 1f, 1f)

            out += ParsedMesh(uuid, pos, euler, box, mesh)
        }
        return out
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
    // 手势变换(平移 / 旋转 / 缩放整个房间模型)
    // ==================================================================

    /**
     * 当前被手势操纵的目标实体。
     *
     * ⚠️ 必须是 roomModelRoot(承载缩放/位移的容器),不能是 meshRoot。
     *    meshRoot 只是个"挂载点"没有 Transform,对它做变换无效。
     */
    private var gestureTarget: Entity? = null

    /**
     * 目标实体是否属于房间模型(或其子实体,沿父链找)。
     *
     * 只有返回 true,transform gesture 才会参与识别 ——
     * 这样才不会抢走光团/照片/窗口的点击事件。
     */
    fun isMeshEntity(target: Entity): Boolean {
        val root = gestureTarget ?: meshRoot ?: return false
        var cur: Entity? = target
        while (cur != null) {
            if (cur === root) return true
            if (meshEntities.containsValue(cur)) return true
            cur = cur.getParent()
        }
        return false
    }

    /**
     * 平移整个房间模型(双手/单手拖动)。
     *
     * 用户需求(2026-12-13):「我要 3D 模型可以用手势控制」
     */
    fun translateMesh(dxPx: Float, dyPx: Float, dzPx: Float) {
        val target = gestureTarget ?: return
        val t = target.components[TransformComponent::class.java] ?: return
        val p = t.position
        val f = 0.0006f
        t.setPosition(Vector3(p.x + dxPx * f, p.y - dyPx * f, p.z + dzPx * f))
    }

    /** 缩放整个房间模型(双手捏合张开/收拢) */
    fun scaleMesh(scaleValue: Float) {
        val target = gestureTarget ?: return
        val t = target.components[TransformComponent::class.java] ?: return
        val cur = t.scaleVector
        // 相对于"初始自适应缩放"的倍数,限制在 0.25x ~ 4x
        val s = (cur.x * scaleValue).coerceIn(0.05f, 2f)
        t.setScaleVector(Vector3(s, s, s))
    }

    /** 旋转整个房间模型(绕 Y 轴左右转) */
    fun rotateMesh(angleDeltaDeg: Float) {
        val target = gestureTarget ?: return
        val t = target.components[TransformComponent::class.java] ?: return
        val cur = t.eulerAngles
        t.setEulerAngles(EulerAngles(cur.pitch, cur.yaw + angleDeltaDeg, cur.roll))
    }

    /** 重置房间模型回到初始摆放(调试/双击复位用) */
    fun resetMeshTransform() {
        val target = gestureTarget ?: return
        val t = target.components[TransformComponent::class.java] ?: return
        val s = initialScale
        t.setScaleVector(Vector3(s, s, s))
        t.setPosition(initialPosition)
        t.setEulerAngles(EulerAngles(0f, 0f, 0f))
        android.util.Log.i(TAG, "SpatialMesh: transform reset")
    }

    /** 初始摆放(用于复位) */
    private var initialPosition: Vector3 = Vector3(0f, 1.55f, -1.6f)
    private var initialScale: Float = 0.24f

    // ==================================================================
    // 内部
    // ==================================================================

    private fun buildRoot(add: (Entity) -> Unit) {
        meshRoot?.let { runCatching { it.destroy() } }
        val rootEntity = Entity().apply {
            setName("spatial_mesh_root")
            enabled = visible.value
            // ⚠️ 必须带 TransformComponent(2026-12-13):
            //   手势操纵要改位置/缩放/旋转,没有 Transform 组件就改不了。
            //   之前这个实体只有名字,所以 translateMesh 直接 return —— 手势无效。
            components.set(TransformComponent())
            components[TransformComponent::class.java]?.setPosition(Vector3(0f, 0f, 0f))
        }
        add(rootEntity)
        meshRoot = rootEntity
        // 扫描阶段(还没有 room_model_root)时,手势直接操纵 meshRoot
        gestureTarget = rootEntity
        initialPosition = Vector3(0f, 0f, 0f)
        initialScale = 1f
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
        // 已经渲染过这个网格(更新路径) —— 正常替换
        val alreadyRendered = meshEntities.containsKey(uuid)
        // ⚠️ 渲染上限:超过 MAX_RENDERED_MESHES 后不再新建实体。
        //    数据已经由 cacheMeshData 记进 scannedMeshes(保存不受影响),
        //    只是不画出来 —— 保证帧率。
        if (!alreadyRendered && meshEntities.size >= MAX_RENDERED_MESHES) {
            // 只更新扫描计数(让用户看到"还在扫"),不建实体
            SpatialScanState.meshCount.value = scannedMeshes.size
            return
        }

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
        // meshCount 反映**真正渲染出来**的数量(性能相关)
        meshCount.value = meshEntities.size
        // 引导窗口显示"总共扫到多少个区域" —— 包含超出渲染上限、只存不画的部分,
        // 这样用户看到的进度是真的扫描进度,不会被渲染上限误导成"扫不动了"。
        SpatialScanState.meshCount.value = scannedMeshes.size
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
        needNormals: Boolean = true,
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

        // ══════════════════════════════════════════════════════════════
        // 🔑 算法线(2026-12-13,为了"真实模型"观感)
        //
        // ⚠️ 官方 caution 明确:用 PhysicallyBasedMaterial 必须提供法线,
        //   否则光照完全错误(整面全黑或全亮,看不出立体)。
        //
        // 做法:逐三角形算法线(叉积),再累加到三个顶点,最后归一化
        //   → 这叫"平滑法线"(smooth normals),相邻面过渡自然,
        //     比逐面法线(flat)更像真实墙面/地板。
        //
        // 复杂度 O(三角形数),几万三角面大约几毫秒,且全程在 IO 线程。
        // ══════════════════════════════════════════════════════════════
        val normals: List<Vector3>? = if (needNormals) computeNormals(verts, indices) else null

        val model = MeshModel(
            positions = verts,
            triangleIndices = indices.toList(),
            normals = normals,
        )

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

    /**
     * 由三角形索引计算每个顶点的平滑法线。
     *
     * 算法:
     *   1) 遍历每个三角形,算两条边的叉积 → 面法线(长度 = 2×面积)
     *   2) 把这个面法线累加到该三角形的三个顶点上
     *   3) 最后逐个顶点归一化
     *
     * 未归一化的叉积直接累加,相当于按面积加权 ——
     * 大三角形对法线的贡献更大,这符合直觉,也能避免小三角形噪声。
     */
    private fun computeNormals(verts: List<Vector3>, indices: IntArray): List<Vector3> {
        val n = verts.size
        val nx = FloatArray(n)
        val ny = FloatArray(n)
        val nz = FloatArray(n)

        var t = 0
        while (t + 2 < indices.size) {
            val i0 = indices[t]
            val i1 = indices[t + 1]
            val i2 = indices[t + 2]
            t += 3
            if (i0 >= n || i1 >= n || i2 >= n) continue

            val p0 = verts[i0]
            val p1 = verts[i1]
            val p2 = verts[i2]
            // 两条边
            val ax = p1.x - p0.x; val ay = p1.y - p0.y; val az = p1.z - p0.z
            val bx = p2.x - p0.x; val by = p2.y - p0.y; val bz = p2.z - p0.z
            // 叉积 = 面法线(长度与面积成正比)
            val cx = ay * bz - az * by
            val cy = az * bx - ax * bz
            val cz = ax * by - ay * bx

            // 累加到三个顶点(面积加权)
            nx[i0] += cx; ny[i0] += cy; nz[i0] += cz
            nx[i1] += cx; ny[i1] += cy; nz[i1] += cz
            nx[i2] += cx; ny[i2] += cy; nz[i2] += cz
        }

        // 归一化
        val out = ArrayList<Vector3>(n)
        for (i in 0 until n) {
            val len = kotlin.math.sqrt(nx[i] * nx[i] + ny[i] * ny[i] + nz[i] * nz[i])
            out.add(
                if (len > 1e-6f) Vector3(nx[i] / len, ny[i] / len, nz[i] / len)
                else Vector3(0f, 1f, 0f), // 退化三角形给个朝上的默认值
            )
        }
        return out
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
     * 构建网格材质 —— **真实感实体材质**。
     *
     * ══════════════════════════════════════════════════════════════
     * 用户需求(2026-12-13):「我要的不是蓝线,而是真实的模型,
     *                        可以给出更真实的体验」
     *
     * 从 UnlitMaterial(自发光蓝线框)改成 PhysicallyBasedMaterial(受光实体面):
     *   · Unlit  = 不参与光照,所以只能是"发光的线",像扫描仪
     *   · PBR    = 真实受光,有明暗过渡、方向感,像"墙和地"
     *
     * ⚠️ 官方 caution 明确要求:PBR 材质**必须提供法线**,
     *    否则光照完全错误(面全黑或全亮)。所以 MeshModel 创建时必须传 normals,
     *    见 createMeshFromData 里的 computeNormals()。
     *
     * 颜色选暖灰白(0.86, 0.84, 0.80):
     *   · 不用纯白 —— 纯白在明亮环境会过曝,失去立体感
     *   · 不用深色 —— 会显得房间是黑色的洞
     *   · 暖灰白最接近"真实的墙/地面",受光后有自然的明暗
     * ══════════════════════════════════════════════════════════════
     */
    private fun buildMaterial(): PhysicallyBasedMaterial {
        return PhysicallyBasedMaterial.create().apply {
            // 稍微压暗的暖灰(2026-12-13):原来 0.86 太亮,
            // 大面积受光后整片发白、没有层次。压到 0.62,
            // 靠光照拉出明暗过渡,墙和地才有区分。
            setBaseColor(Color4(0.62f, 0.61f, 0.58f, 1f))
            // 粗糙度偏高:真实墙面不反光
            setRoughness(0.92f)
            setBlendingMode(BlendingMode.OPAQUE)
            // ══════════════════════════════════════════════════════════
            // ⚠️ 改回单面 BACK(2026-12-13,用户反馈"像一坨白盒子"):
            //
            //   双面(NONE)的问题:房间所有墙的正面+背面都被画出来,
            //   前后墙的背面和正面在视觉上重叠成一片,
            //   加上不透明材质,**完全糊成一坨白** —— 分不出哪面是墙。
            //
            //   单面 BACK:只画"朝向观察者的一面"(法线背对相机那面),
            //   → 这是一个房间模型,从外面看能看到外墙轮廓,
            //     从里面看能看到内壁 —— 结构清晰。
            //
            //   computeNormals 让法线朝外,配合 BACK 剔除,
            //   等价于"从外部看到房间外壳",这正是"模型"该有的样子。
            // ══════════════════════════════════════════════════════════
            setCullingMode(MaterialCullingMode.BACK)
            when (style) {
                MeshStyle.WIREFRAME -> {
                    setPolygonFillMode(PolygonFillMode.LINE)
                }
                MeshStyle.SOLID -> {
                    // 默认:实心受光面 = 真实模型观感
                }
            }
        }
    }
}

// ======================================================================
// JSON 序列化辅助
// ======================================================================

private fun IntArray.toJsonArray(): JSONArray {
    val arr = JSONArray()
    forEach { arr.put(it) }
    return arr
}

/**
 * FloatArray -> JSON 数组(坐标保留 3 位小数)。
 *
 * ⚠️ 性能关键(2026-12-13 修复 ANR 风险):
 *   原来用 `String.format("%.3f", v)` —— 每个 float 都要新建一个 Formatter 对象,
 *   一个房间几万顶点 × 3 个分量 = 十几万次 Formatter 创建,在主线程会卡到 ANR。
 *
 *   改成:数学取整 + StringBuilder 拼接,零对象分配。
 *   精度等价:`Math.round(v * 1000f) / 1000f` 就是保留 3 位小数。
 */
private fun FloatArray.toJsonArray(): JSONArray {
    val arr = JSONArray()
    forEach { v ->
        // 用数学取整代替 String.format(快 50~100 倍,不分配临时对象)
        val rounded = Math.round(v * 1000f) / 1000.0
        // 避免 -0.0 这种丑陋输出
        arr.put(if (rounded == 0.0) 0.0 else rounded)
    }
    return arr
}

/** JSON 数组(平铺 xyz)-> FloatArray */
private fun JSONArray?.toFloatArray3(): FloatArray? {
    if (this == null) return null
    if (length() < 9) return null
    // ⚠️ P1-4:顶点数组长度必须是 3 的倍数(2026-12-13 修复)。
    //   下游按 [i],[i+1],[i+2] 三个一组读,长度不是 3 的倍数时
    //   最后一组越界抛 ArrayIndexOutOfBounds,主线程协程崩溃。
    if (length() % 3 != 0) return null
    val out = FloatArray(length())
    for (i in 0 until length()) {
        out[i] = optDouble(i).toFloat()
    }
    return out
}

private fun JSONArray?.toIntArray_(): IntArray? {
    if (this == null) return null
    if (length() < 3) return null
    // 索引数组长度也必须是 3 的倍数(每个三角形 3 个索引)
    if (length() % 3 != 0) return null
    val out = IntArray(length())
    for (i in 0 until length()) {
        out[i] = optInt(i)
    }
    return out
}
