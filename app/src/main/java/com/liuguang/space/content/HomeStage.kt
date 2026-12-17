package com.liuguang.space.content

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.LookAtComponent
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.audio.AudioPlayerController
import com.pico.spatial.core.ecs.resource.AudioResource
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.ecs.resource.VideoMaterial
import com.pico.spatial.core.ecs.VideoPlayerComponent
import com.pico.spatial.core.ecs.video.CypressMediaPlayer
import com.pico.spatial.core.ecs.video.CypressMediaPlayerCallback
import com.pico.spatial.core.ecs.video.VideoDimensionMode
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.platform.Material
import com.pico.spatial.ui.platform.MaterialHighlight
import com.pico.spatial.tracking.hmd.HMDTrackingData
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Slider
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.liuguang.space.platform.PhotoPicker
import com.liuguang.space.platform.PhotoPickerLauncher
import com.liuguang.space.platform.SpatialPermissionHelper
import com.pico.spatial.ui.foundation.gesture.detectSpatialPointerEvent
import com.pico.spatial.ui.foundation.gesture.detectSpatialScaleGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTransformGesture
import com.pico.spatial.ui.platform.LocalSpatialContainerStateManager
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.LocalSpatialContainerStateManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.sin

// ---- 记忆数据模型 ----
data class Memory(
    val id: String,
    val title: String,
    val time: String,
    val quote: String,
    val name: String = "",       // 光团命名(标签显示)
    val image: String? = null,
    val audio: String? = null,
    val model: String? = null,
    val video: String? = null,
    /**
     * 光团在空间里的世界坐标。
     *
     * ⚠️ 这是「留光」最核心的数据之一：光团必须留在它真实发生的地方。
     * 之前这里没有坐标，位置靠"创建顺序"推算 —— 用户把光团拖到床边，
     * 重启后它会回到默认的排排站位置，等于位置信息全丢了。
     *
     * 为什么用"世界坐标"而不是 Spatial Anchor：
     * Stage 的坐标系原点是**用户脚下**，换位置/重新校准后原点会变，
     * 严格来说世界坐标不是绝对稳定的。官方推荐用 `WorldTrackingManager`
     * 的空间锚点（存 UUID，重启后 loadAnchor 找回真实位置）。
     *
     * 当前策略(2026-12-10 用户决定)：
     *   先存世界坐标兜底（单房间演示足够），
     *   12/13 真机测试后再补空间锚点，届时用 anchorUuid 字段。
     *
     * null 表示"还没有位置记录"（旧数据或新建时未设置），
     * 此时由 [defaultPositionFor] 按创建顺序给一个默认位置。
     */
    val posX: Float? = null,
    val posY: Float? = null,
    val posZ: Float? = null,
    /**
     * 创建时间(Unix 毫秒)。
     *
     * 为什么存原始时间戳而不是只存"2026年12月10日 02:53"这种字符串:
     *   - 展示格式以后可能改(比如加"3天前")
     *   - 排序、按时间筛选都需要原始值
     * 旧的 time 字符串字段保留作为**展示缓存**,
     * 但以本字段为准;没有本字段的旧数据退回用 time 字符串。
     */
    val createdAt: Long = 0L,
    /**
     * 光团来源。
     *
     * 用户需求:"我的这个里面有我的光团以及地图光团但地图光团写有待开发"
     *   MINE    = 我自己留下的
     *   MAP     = 地图上的光团(别人留下的,需要服务器支持)
     *   DEMO    = 演示数据
     *
     * 现在还没有服务器,所以 MAP 类只是占位,界面上标注"待开发"。
     */
    val source: String = SOURCE_MINE,
    /**
     * 是否公开给其他人看。
     *
     * 「留光」的核心诉求(用户原话):
     *   "光团可以算作每个人的隐私,有能给别人看的,也有不想被别人看见的隐私"
     *
     * true  = 公开:别人走到这个位置也能看见并点开这团光
     * false = 私密(默认):只有自己登录后能看见
     *
     * 默认 false —— 隐私优先,用户不主动选就按最私密处理。
     */
    val isPublic: Boolean = false,
    /**
     * 这团光是谁留下的(用户名)。
     *
     * 为什么需要:
     *   用户要求「打开光团,能看见光团的主人在时间旁边,并且点击可以去看光团主人的主页」。
     *   光团本来就是"某个人的记忆",不写清是谁留下的,它只是一段无主的文字。
     *
     * 取值来源:
     *   - 自己的光团:新建时写入当前登录用户名(旧存档没有这个字段时,
     *     由 [ownerName] 退回当前登录用户 —— 存档本来就按用户名隔离,
     *     所以"自己的光团主人就是自己"永远成立);
     *   - 云端拉回来的公开光团:服务器 /api/nearby 返回的 `user` 字段。
     *
     * 空字符串 = 未知(旧数据)。界面会隐藏主人胶囊,不显示假的占位名。
     */
    val owner: String = "",
    /**
     * 这团光绑定的"空间重建"文件。
     *
     * ══════════════════════════════════════════════════════════════
     * 用户需求(2026-12-13):
     *   「对当下的房间进行扫描,当我再次打开时就像回到了这个房间一样」
     *   「重建完之后是一个文件,可以保存。然后在某天可以打开这个文件,
     *     像照片、视频一样点击光团一样打开」
     *
     * 存的是一个**本地文件名**(不是绝对路径 —— 绝对路径换目录/换设备就失效):
     *   · 自己的光团:filesDir/roommesh/<id>.json
     *   · 云端拉回来的:下载后同样放到 filesDir/roommesh/<id>.json
     *   · 只有一个文件名时,打开光团就去找这个固定目录下的同名文件
     *
     * null 表示这个光团没有空间重建(旧数据 / 没扫描过)。
     * 空字符串也要当 null 处理(JSON 序列化兼容)。
     * ══════════════════════════════════════════════════════════════
     */
    val roomMesh: String? = null,
) {
    /**
     * 展示用的主人名;null = 不知道是谁(旧数据),界面应隐藏主人胶囊。
     *
     * ⚠️ 自己的光团退回当前登录用户是**安全的**:
     *    MemoryStore 的存档 key 是按用户名隔离的(memories_json_<user>),
     *    换账号登录读的是另一份存档,拿不到别人的光团。
     */
    fun ownerName(): String? = when {
        // ⚠️ 2026-12-13 修复:owner 为空时**不要**退回当前用户。
        //
        // 旧逻辑:owner 为空 → 返回 AuthState.currentUser.value
        //   后果:换账号后,旧存档里 owner 为空的光团会被判定成"新账号的",
        //   于是新账号能改/删别人的光团 —— 归属彻底错乱。
        //   用户反馈"光团归属全是 bug"就是这个。
        //
        // 现在的规则:owner 为空 = **主人未知**,一律返回 null。
        //   null 会让 isMine() 返回 false(谁都不能改),这是安全的方向。
        owner.isNotEmpty() -> owner
        else -> null
    }

    /**
     * 这团光是**当前登录用户**自己的吗?
     *
     * ══════════════════════════════════════════════════════════════
     * 用户要求:「如果是 test 光团,cs 账号下是看不见可改私密的,
     *            别人账号的东西一般不能修改」
     *
     * 为什么必须按 owner 判断,而不能只看 source:
     *   source 只区分"我留下的 / 从云端拉回来的",它是**本地视角**的标签,
     *   不是所有权。真正的所有权只有 owner(用户名)一个来源。
     *
     * 判定规则:
     *   1) owner 非空 → 直接和当前用户比对(最可靠);
     *   2) owner 为空(旧存档)→ 退回看 source:
     *        SOURCE_MINE = 本地存档里翻出来的,那就是自己账号的(存档按用户名隔离)
     *        SOURCE_MAP  = 云端来的,一定不是自己的
     *
     * ⚠️ 未登录时一律返回 false:没登录的人没有任何可操作的东西。
     * ══════════════════════════════════════════════════════════════
     */
    fun isMine(): Boolean {
        val me = AuthState.currentUser.value ?: return false
        val who = ownerName() ?: return false
        return who == me
    }

    /** 打包成 Vector3；任一坐标为 null 就返回 null */
    fun position(): Vector3? {
        val x = posX ?: return null
        val y = posY ?: return null
        val z = posZ ?: return null
        return Vector3(x, y, z)
    }

    /**
     * 展示用的时间文本。
     *
     * 优先用真实时间戳格式化;没有时间戳的旧数据退回用 time 字符串。
     */
    fun displayTime(): String =
        if (createdAt > 0L) formatMemoryTime(createdAt) else time
}

/** 光团来源:我自己留下的 */
const val SOURCE_MINE = "mine"
/** 光团来源:地图上的光团(别人留下的,需要服务器) */
const val SOURCE_MAP = "map"

/**
 * 把创建时间格式化成"适合记忆的"人类可读文本。
 *
 * 规则(越近越具体,越远越模糊):
 *   今天      → 今天 HH:mm
 *   昨天      → 昨天 HH:mm
 *   本年      → M月d日 HH:mm
 *   更早      → yyyy年M月d日
 *
 * 为什么不用固定的"yyyy-MM-dd HH:mm":
 *   "2026年12月10日 02:53" 这种读起来像日志,不像记忆。
 *   "今天 02:53" 才有"我刚留下这一刻"的感觉。
 */
internal fun formatMemoryTime(ms: Long): String {
    val now = java.util.Calendar.getInstance()
    val then = java.util.Calendar.getInstance().apply { timeInMillis = ms }

    // 计算相差的天数(按日历日,不是 24 小时)
    val today = now.clone() as java.util.Calendar
    val day = then.clone() as java.util.Calendar
    // 归零到当天 0 点再比,避免"23:59 和次日 00:01 只差 2 分钟却算同一天"
    today.set(java.util.Calendar.HOUR_OF_DAY, 0)
    today.set(java.util.Calendar.MINUTE, 0)
    today.set(java.util.Calendar.SECOND, 0)
    today.set(java.util.Calendar.MILLISECOND, 0)
    day.set(java.util.Calendar.HOUR_OF_DAY, 0)
    day.set(java.util.Calendar.MINUTE, 0)
    day.set(java.util.Calendar.SECOND, 0)
    day.set(java.util.Calendar.MILLISECOND, 0)

    val dayDiff = ((today.timeInMillis - day.timeInMillis) / 86_400_000L).toInt()
    val hm = String.format(
        "%02d:%02d",
        then.get(java.util.Calendar.HOUR_OF_DAY),
        then.get(java.util.Calendar.MINUTE),
    )
    val md = String.format(
        "%d月%d日",
        then.get(java.util.Calendar.MONTH) + 1,
        then.get(java.util.Calendar.DAY_OF_MONTH),
    )
    val ymd = String.format(
        "%d年%d月%d日",
        then.get(java.util.Calendar.YEAR),
        then.get(java.util.Calendar.MONTH) + 1,
        then.get(java.util.Calendar.DAY_OF_MONTH),
    )

    return when {
        dayDiff == 0 -> "今天 $hm"
        dayDiff == 1 -> "昨天 $hm"
        then.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR) -> "$md $hm"
        else -> ymd
    }
}

private val demoMemories = listOf(
    Memory("m1", "天台夕阳", "2026 年 12 月 · 天台的最后一点夕阳", "「有些瞬间,只在某个地方发生。」", model = "2026_12_6.glb"),
    Memory("m2", "教室雨声", "2026 年 6 月 · 傍晚教室窗边的雨声", "「那天的雨,下在了青春里。」"),
    Memory("m3", "深夜的笑", "2026 年 9 月 · 深夜楼下的一句笑", "「笑声落进夜色,成了路标。」"),
    Memory("m4", "初雪", "2026 年 1 月 · 操场上第一片雪", "「雪落下的时候,世界很安静。」"),
    Memory("m5", "毕业那天", "2026 年 7 月 · 校门口的告别", "「我们说好,谁也不许回头。」"),
)

/**
 * 是否植入 5 个演示光团。
 *
 * 用户要求"把 5 个光团全删了":现在默认是**空场景**,由用户自己新建。
 * 演示数据保留在本文件里,把这里改成 true 就能恢复。
 */
private const val SEED_DEMO_MEMORIES = false

private val demoPositions = listOf(
    Vector3(-1.2f, 1.4f, -1.8f),
    Vector3(-0.6f, 1.15f, -2.1f),
    Vector3(0f, 1.4f, -1.8f),
    Vector3(0.6f, 1.15f, -2.1f),
    Vector3(1.2f, 1.4f, -1.8f),
)

// 动态记忆列表(初始为空,由用户在空间里新建;启动时从本地存档恢复)
object MemoryListState {
    val memories = mutableStateListOf<Memory>()

    /** 是否已经做过一次"启动初始化"(避免重复加载覆盖用户新建的数据) */
    var initialized = false

    /**
     * 启动时调用:从本地存档恢复记忆。
     * 首次启动且无存档时,按 SEED_DEMO_MEMORIES 决定是否植入演示光团。
     */
    fun initFromStorage(context: android.content.Context) {
        if (initialized) return
        initialized = true
        // ⚠️ 这里读的是"当前登录用户"的存档(MemoryStore.keyFor 内部按用户名取 key)。
        //    启动时 AuthStore.currentUser 已经有值(上次登录缓存的),
        //    所以正常重启能直接读到自己那份,不会读到 guest 的空存档。
        val saved = MemoryStore.load(context)
        memories.clear()
        if (saved.isNotEmpty()) {
            memories.addAll(saved)
        } else if (SEED_DEMO_MEMORIES) {
            memories.addAll(demoMemories)
        }
        android.util.Log.i(
            "liuguang",
            "MemoryListState.init: user=${AuthStore.currentUser(context)} memories=${memories.size}",
        )
    }

    /** 任何增删改后调用,把最新列表落盘 */
    fun persist(context: android.content.Context) {
        MemoryStore.save(context, memories)
    }
}

// 每个光团独立窗口:记录"哪个窗口当前开着"
object MemoryState {
    val openIds = mutableStateOf(setOf<String>())

    // 窗口被用户关掉时的回调(由 HomeStage 注入 scene.closeContentById)
    var followClose: ((String) -> Unit)? = null
}

// 可选的素材清单(预打包进 assets,新建时从中选择;照片用压缩小图避免卡死)
private val imageChoices = listOf("images/winter_road_small.jpg", "images/street_small.jpg")
private val audioChoices = listOf("sounds/ambient.wav", "sounds/rain.wav", "sounds/wind.wav", "sounds/bell.wav")
private val modelChoices = listOf("2026_12_6.glb", "box.usdz")
private val videoChoices = listOf("videos/2.mp4", "videos/1.mp4")

// 新建光团的输入与确认状态
object CreateState {
    // 用 TextFieldValue 保留光标/选区信息(PICO 空间输入法下 String 版会丢光标,导致一直重复输入)
    val title = mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(""))
    val content = mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(""))
    val name = mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(""))
    val image = mutableStateOf<String?>(null)
    val audio = mutableStateOf<String?>(null)
    val model = mutableStateOf<String?>(null)
    val video = mutableStateOf<String?>(null)
    val naming = mutableStateOf(false) // 是否进入"命名"步骤
    val pending = mutableStateOf(false)
    val renameTargetId = mutableStateOf<String?>(null) // 非空=重命名模式,值为目标记忆 id
    /**
     * 公开 / 私密。
     *
     * 默认 false(私密)—— 隐私优先,用户不主动选就按最私密处理。
     * 新建和「修改」共用这个字段:进入修改模式时会先预填原值。
     */
    val isPublic = mutableStateOf(false)
    /**
     * 非空 = 编辑已有光团(而不是新建)。
     * 值为目标记忆 id。
     *
     * 用来区分两种模式:
     *   null    → 新建:点「创建」会 createMemory
     *   非 null → 修改:点「保存」会 updateMemory(保留 id 和位置)
     */
    val editTargetId = mutableStateOf<String?>(null)
}

// 长按光团弹出的菜单:记录目标记忆 id(以及是否要删除/修改/重命名)
object MenuState {
    val targetId = mutableStateOf<String?>(null)
    val deleteRequested = mutableStateOf(false)
    val editRequested = mutableStateOf(false)
    val renameRequested = mutableStateOf(false)
    /**
     * 用户点了「记录这个空间」。
     *
     * 触发扫描引导流程:打开引导窗口 → 环视房间 → 保存 → 绑定到光团。
     */
    val recordSpaceRequested = mutableStateOf(false)
}

/**
 * 「我的」页里的光团管理动作(由 HomeStage 注入)。
 *
 * 为什么要单独一套而不是直接复用 MenuState:
 *   MenuState 那套是**长按光团菜单**用的,依赖"先长按选中再操作"的流程,
 *   而「我的」页是直接从列表里点某一项 —— 用户没长按过任何光团。
 *   所以这里直接带 id 调用,不复用选中状态,避免互相干扰。
 */
object ProfileControl {
    /** 切换某个光团的公开/私密 */
    var togglePublic: ((String) -> Unit)? = null
    /** 打开某个光团的编辑窗口 */
    var edit: ((String) -> Unit)? = null
    /** 删除某个光团 */
    var delete: ((String) -> Unit)? = null
}

// 音频播放状态(每个带音频的光团独立一个 controller;音量全局)
object AudioState {
    val controllers = mutableStateMapOf<String, AudioPlayerController>()
    val playingIds = mutableStateOf(setOf<String>()) // 正在播放的记忆 id 集合(驱动 UI 刷新)
    val volume = mutableStateOf(0.8f)
    // 进度/时长按光团分桶:同时开多个音频窗口时互不干扰(否则两个窗口共用一个值会串台)
    val positions = mutableStateMapOf<String, Long>()  // memoryId -> 当前进度(毫秒)
    val durations = mutableStateMapOf<String, Long>()  // memoryId -> 总时长(毫秒)
    // 正在被拖动进度的光团(拖动期间暂停轮询覆盖,避免进度条被拉回去)
    val seekingIds = mutableStateMapOf<String, Boolean>()

    fun positionOf(id: String): Long = positions[id] ?: 0L
    fun durationOf(id: String): Long = durations[id] ?: 0L
    fun isSeeking(id: String): Boolean = seekingIds[id] == true

    fun setSeeking(id: String, v: Boolean) {
        if (v) seekingIds[id] = true else seekingIds.remove(id)
    }
}

/**
 * 视频播放状态。
 *
 * ══════════════════════════════════════════════════════════════
 * ⚠️ 从"全局单例"改成"按光团 id 分组"(2026-12-11)
 *
 * 用户要求:
 *   「不要就算光团有视频用户不关原来的视频就不关,
 *     而且应该每个视频都有独立的控制条,允许几个视频共存」
 *
 * 旧设计的问题(都是"只有一个 activeId"导致的):
 *   1. 打开任何光团都会杀掉正在播的视频(哪怕新光团根本没视频);
 *   2. 控制条只有一个实例,addChild 会把它从旧视频面板上"搬走",
 *      所以同时开两个视频时,只有一个有控制条;
 *   3. 关掉非 active 的视频会把 active 视频的控制条一起藏掉。
 *
 * 新结构:每个光团 id 一份独立状态,互不干扰。
 *   控制条也改成每个视频一个(见 videoControlPanels)。
 * ══════════════════════════════════════════════════════════════
 */
object VideoState {
    /**
     * 已打开视频的状态表:光团 id → 该视频的播放状态。
     *
     * 用一个可观察的 Map,是因为 Compose 里每个控制条要读自己那一份;
     * 用 mutableStateMapOf 才能在某一项变化时只重组对应的控制条。
     */
    val states = androidx.compose.runtime.mutableStateMapOf<String, VideoPlaybackState>()

    /** 取某个视频的状态;不存在就创建一份默认值(暂停、音量 0.8) */
    fun of(id: String): VideoPlaybackState =
        states.getOrPut(id) { VideoPlaybackState() }

    /**
     * 兼容旧代码的"当前视频"。
     *
     * ⚠️ 现在不再有"唯一当前视频"的概念,这个字段只用于
     *    「最近一次被操作的那个视频」—— 比如调试广播需要知道该操作谁。
     *    真正的播放状态请用 [of] 按 id 取。
     */
    val activeId = mutableStateOf<String?>(null)

    /** 当前是否存在任意正在播放的视频(用于统计/调试) */
    fun anyPlaying(): Boolean = states.values.any { it.playing.value }
}

/**
 * 单个视频的播放状态。
 *
 * 每个字段都是独立的 Compose 状态 —— 多个视频各自的进度/音量/播放中互不影响。
 */
class VideoPlaybackState {
    val playing = mutableStateOf(false)
    val positionMs = mutableStateOf(0L)
    val durationMs = mutableStateOf(0L)
    val volume = mutableStateOf(0.8f)
    val seekTargetMs = mutableStateOf(-1L)
    val isSeeking = mutableStateOf(false)
}


// 调试用:让 ADB 广播能直接唤出工具条(真机上仍走长按空白处)
internal object DockControl {
    var debugShow: (() -> Unit)? = null
    // 工具条三个按钮的动作。由 HomeStage 注入,
    // 这样 Compose 里的点击和场景层的几何命中可以复用同一套逻辑。
    var debugCreate: (() -> Unit)? = null
    var debugSettings: (() -> Unit)? = null
    var debugProfile: (() -> Unit)? = null
    /**
     * 工具条里的「记录空间」入口。
     *
     * 用户需求(2026-12-13):「记录空间要和我的、新建是同一个窗口(工具球)」。
     * 点击后打开扫描引导窗口,引导用户环视房间,扫完绑定到"最近新建/选中的光团"。
     * 绑定逻辑见 SpatialMeshControl.recordForMemory / finishScan。
     */
    var debugRecordSpace: (() -> Unit)? = null
    /**
     * 调试专用:直接创建一个测试光团(带一个序号后缀的名字)。
     * 由 LaunchActivity 的 DEBUG_CREATE_MEMORY 广播触发,
     * 用于在模拟器上自动化验证"位置持久化"是否生效。
     */
    var debugCreateFromBroadcast: ((String) -> Unit)? = null
    /**
     * 调试专用:按 id 直接打开某个光团(相当于模拟一次"点光团")。
     * 用于在模拟器上验证视频右上角关闭按钮 —— 模拟器的射线点不到 3D 实体,
     * 没有这条通道就没法看到视频面板出现。
     */
    var debugOpenMemory: ((String) -> Unit)? = null
    /**
     * 调试专用:造一个自带视频的光团并立刻打开。
     * 干净的模拟器环境里没法"点进新建窗口选视频",这条直接绕过,
     * 用于验证 3D 视频面板 + 右上角关闭按钮。
     */
    var debugMakeVideoOrb: (() -> Unit)? = null
    /**
     * 调试专用:绕过射线,模拟"射线命中了关闭按钮的圆钮子实体"。
     *
     * 模拟器的射线点不到 3D 实体,真机上"点 ✕"没法在这里复现。
     * 这条广播直接走 isVideoCloseButton → closeVideoById 这条真实路径,
     * 用来确认父链查找和关闭逻辑都正确。
     */
    var debugTestCloseButton: (() -> Unit)? = null
    /**
     * 调试专用:绕过射线,验证视频控制条的点击接收盒。
     * 模拟器射线点不到 3D 实体,真机"点暂停"没法在这里复现。
     */
    var debugTestPlayButton: (() -> Unit)? = null
    /**
     * 调试专用:用当前账号建一个**公开**光团并上传云端。
     * 用于验证「A 设为公开的光团,B 登录后能不能看到」。
     */
    var debugMakePublicOrb: (() -> Unit)? = null
    /**
     * 调试专用:真正打开第 N 个光团的**内容窗口**(不只是场景内容)。
     *
     * ⚠️ 和 [debugOpenMemory] 的区别(别搞混):
     *   debugOpenMemory 走 toggleContentById —— 只切换场景里的照片/视频/3D,
     *   **不开窗口**。所以用它验证"主人胶囊在哪、长什么样"永远看不到,
     *   因为主人胶囊是画在 Compose 窗口里的。
     *
     *   这条走的是 pointer 处理里那条真实路径:
     *   scene.toggleMemory(...) + navigator.openWindowContainer("memory_window_$i")
     */
    var debugOpenMemoryWindow: ((Int) -> Unit)? = null
    /**
     * 调试专用:造一个**只有内容、没有标题**的光团。
     *
     * 用于复现/回归 2026-12-12 那个 bug:
     *   标题不是必填,但短按光团时原来只判 title/audio,
     *   所以这种光团点下去不开窗口,看起来像"新建失败"。
     */
    var debugMakeEmptyTitleOrb: (() -> Unit)? = null
    /**
     * 调试专用:对**别人的光团**角色跑一遍所有越权操作,验证全部被拒绝。
     *
     * 对应用户要求:「别人账号的东西一般不能修改」。
     * 模拟真机长按别人的光团后,依次尝试改私密 / 改内容 / 改名 / 删除,
     * 正确行为是 logcat 里出现 4 条「拒绝 xxx」。
     */
    var debugTryHackOtherOrb: (() -> Unit)? = null
    /**
     * 调试专用:只负责打开菜单窗口(目标已由调用方设进 MenuState.targetId)。
     *
     * 为什么单独拆出来:菜单窗口里现在分"自己的"和"别人的"两种形态,
     * 要分别截图验证。真机上长按别人的光团很难复现(得两个账号+空间锚点对齐),
     * 所以给一条直接通道。
     */
    var debugOpenMenu: (() -> Unit)? = null
    /**
     * 调试专用:主动朝视频关闭按钮打一条射线,打印命中的实体名。
     *
     * 用于诊断「关闭按钮点不动」到底是判定逻辑的问题还是射线命中目标的问题。
     */
    var debugRayCastCloseBtn: (() -> Unit)? = null
    /**
     * 调试专用:尝试拖动**别人的**光团,验证被拒绝。
     *
     * 对应用户要求:「别人放置的光团,不能改变它的位置」。
     * 模拟射线拖拽,对比拖动前后的世界坐标 —— 必须一模一样。
     */
    var debugTryDragOtherOrb: (() -> Unit)? = null
    /**
     * 调试专用:启停空间网格扫描。
     */
    var debugToggleMesh: (() -> Unit)? = null
    /** 调试专用:切换网格显示/隐藏 */
    var debugToggleMeshVisible: (() -> Unit)? = null
    /** 调试专用:保存当前扫描到的房间 */
    var debugSaveMesh: (() -> Unit)? = null
    /** 调试专用:从存档恢复房间(不重新扫描) */
    var debugRestoreMesh: (() -> Unit)? = null
    /**
     * 调试专用:注入假房间数据,用于在模拟器上验证存档链路。
     *
     * 模拟器不产生真实空间网格,所以"保存→恢复"这两步没法真跑。
     * 这条命令造一个 2m×2m×2m 的假房间,证明序列化/重建/位姿还原都对。
     */
    var debugInjectFakeRoom: (() -> Unit)? = null
    /**
     * 调试专用:端到端验证「记录空间 → 保存绑定 → 上传」全流程。
     *
     * 模拟器扫描拿不到真网格(state=PAUSED),所以用假房间数据代替,
     * 但**后续所有逻辑**(保存到 filesDir/roommesh/<id>.json、更新 roomMesh 字段、
     * 上传云端)都是真实路径。
     *
     * 流程:
     *   1) 找最后一个自己的光团
     *   2) 注入假房间(模拟"扫到了网格")
     *   3) 调 finishScan 逻辑:保存 + 绑定 + 上传
     */
    var debugRecordRoomToLastOrb: (() -> Unit)? = null
    /**
     * 调试专用:直接对"第一个有空间的自己的光团"执行「进入空间」。
     *
     * 模拟器/真机上点 UI 太慢,这条直接走 SpatialMeshControl.openMemoryRoom,
     * 用于验证悬浮房间模型是否正确重建 + 摆到正前方。
     */
    var debugEnterSpace: (() -> Unit)? = null
    /**
     * 调试专用:直接按文件名加载房间网格(不依赖记忆条目)。
     *
     * 用途:测试 PBR 真实模型渲染效果时,记忆条目可能丢了但房间文件还在,
     * 这条可以绕过列表、直接用最大的房间文件重建。
     */
    var debugLoadLargestRoom: (() -> Unit)? = null
}

// 注:工具条已改为 WindowContainer("dock_window") 实现,
// 不再需要 DOCK_SCALE / DOCK_HALF_* / SCREEN_*_EST 这一整套贴片时代的几何常量。
// 点击由系统窗口的 Compose 控件直接处理,不需要场景层几何判定。

@Composable
fun HomeStage() {
    val context = LocalContext.current
    val navigator = LocalSpatialNavigator.current
    val scene = remember { LightClusterScene() }
    val hmdProvider = remember { HMDTrackingProvider() }
    var modelEntity by remember { mutableStateOf<Entity?>(null) }
    scene.appContext = context
    // 窗口防重复标记(和 dockShown 同一套思路)。
    // me_window / settings_window 之前没有保护。
    // ---- 登录状态:未登录时不能看任何光团(光团是隐私) ----
    // 先确保内置演示账号存在(cs / 123456),演示时可直接登录
    AuthStore.seedBuiltinIfNeeded(context)
    val loggedUser = AuthStore.currentUser(context)
    AuthState.currentUser.value = loggedUser

    // ---- 账号走云端 ----
    //
    // ⚠️ 用户明确要求:「账号和密码是否能通过云端,都需要云端验证」。
    //    现在 login/register 直接调服务器:
    //      - 用户名是否重复 → 服务器判断
    //      - 密码是否正确   → 服务器比对 PBKDF2 哈希
    //      - 本地只存 token,不存密码
    //    改本地文件绕过密码这条路已经走不通了。
    //
    // ⚠️ 为什么这里不能同步返回结果:
    //    AuthControl.login 的签名是 (String,String) -> String?,
    //    但网络请求必须在后台线程(主线程发网络会抛 NetworkOnMainThreadException)。
    //    所以这里立即返回 null 表示"已受理",真正的结果通过 AuthState.error
    //    和 AuthState.currentUser 异步回填,界面会自己重组。
    //
    // ⚠️ 内置演示账号:
    //    服务器上可能还没有这些账号。首次登录失败时自动注册一次 ——
    //    演示现场不会因为"忘了先注册"而卡住。
    //
    //    注意:必须检查**整个内置账号列表**,不能只认 cs。
    //    之前写死 cs,导致新加的 test 账号登录失败时不会自动注册,
    //    表现就是「test / 123456 提示用户名或密码不正确」。
    AuthControl.login = { n, p ->
        AuthState.pending.value = true
        AuthState.error.value = null
        CloudApi.login(context, n, p) { err ->
            if (err == null) {
                AuthStore.saveUserLocally(context, n)
                AuthState.currentUser.value = n
                AuthState.error.value = null
                AuthState.pending.value = false
            } else if (AuthStore.builtinAccounts.any { it.first == n && it.second == p }) {
                // 内置演示账号在服务器上还不存在 → 自动注册
                android.util.Log.i("liuguang", "builtin $n not in cloud, auto-register")
                CloudApi.register(context, n, p) { regErr ->
                    if (regErr == null) {
                        AuthStore.saveUserLocally(context, n)
                        AuthState.currentUser.value = n
                        AuthState.error.value = null
                    } else {
                        AuthState.error.value = regErr
                    }
                    AuthState.pending.value = false
                }
            } else {
                AuthState.error.value = err
                AuthState.pending.value = false
            }
        }
        // 返回 null 表示"没有即时错误",真正的错误稍后写进 AuthState.error
        null
    }
    AuthControl.register = { n, p ->
        AuthState.pending.value = true
        AuthState.error.value = null
        CloudApi.register(context, n, p) { err ->
            if (err == null) {
                AuthStore.saveUserLocally(context, n)
                AuthState.currentUser.value = n
                AuthState.error.value = null
            } else {
                AuthState.error.value = err
            }
            AuthState.pending.value = false
        }
        null
    }
    AuthControl.logout = {
        CloudApi.logout(context)
        AuthStore.logout(context)
        // ★ 退出登录后:
        //   1) 立刻隐藏光团(未登录不能看别人的光团 —— 隐私设计)
        //   2) 回到 LINK START 确认页,让用户重新「登录」或「进入空间」
        //   之前只清了账号,人停在空场景里,不知道下一步该干什么。
        scene.leaveScene()
        IntroControl.showConfirmPage?.invoke()
        android.util.Log.i("liuguang", "logout -> back to intro confirm page")
    }
    // 调试:模拟用户点标题栏 ✕ 关掉登录窗口(射线点不到窗口内控件)
    AuthControl.closeWindow = {
        navigator.closeWindowContainer("auth_window")
    }
    // 调试:模拟用户**最小化**登录窗口
    //
    // 和 closeWindow 的差别(两条路要分别验证):
    //   closeWindow    → 窗口销毁,走 AuthUi 的 DisposableEffect.onDispose
    //   minimizeWindow → 窗口离场,走 AuthUi 的 isOnstage 监听
    // 两条都应该回退到 LINK START,但触发机制完全不同。
    AuthControl.minimizeWindow = {
        val ok = navigator.minimizeWindowContainer("auth_window")
        android.util.Log.i("liuguang", "minimize auth_window -> $ok")
    }
    // 登录/注册页之间切换:**只切状态,不动窗口**。
    //
    // 原来这里是 close 一个窗口 + open 另一个窗口,每次都要走一遍
    // WindowContainer 的创建/销毁(SpatialStubActivity 生命周期),所以会明显卡一下。
    // 现在两个界面共用一个 auth_window,切换只是 Compose 内部重组,瞬间完成。
    AuthEvents.onOpenRegister = {
        AuthState.showSession("register")
    }
    AuthEvents.onOpenLogin = {
        AuthState.showSession("login")
    }
    // 设置里点「我的」
    //
    // ⚠️ 「我的窗口打不开」和「出现两个我的窗口」两个 bug 的真凶是**窗口 ID 不一致**:
    //    Main.kt 里声明的 ID 是 `me_window`(内容是 ProfileWindowContent),
    //    但代码里有的地方写成 `profile_window` ——
    //    这个 ID **根本不存在**,所以:
    //      · 从工具条点(me_window)→ 能打开;
    //      · 从设置里点(profile_window)→ **打不开**;
    //      · 两个入口都用过 → 看到两个内容一样、ID 不同的窗口。
    //
    //    修法只有一个:全部统一成 Main.kt 里真实存在的 `me_window`。
    //    ⚠️ 以后新增窗口,ID 必须以 Main.kt 的声明为准,不能凭印象写。
    AuthEvents.onOpenProfile = {
        navigator.openWindowContainer("me_window")
    }

    // 启动即从本地存档恢复记忆(必须在 scene.bind() 之前,否则光团会被创建两次)
    // 先做一次旧数据迁移:老版本把所有人光团存在同一个 key 里,
    // 现在按用户名隔离,不迁移的话老用户会以为光团全丢了。
    MemoryStore.migrateLegacyIfNeeded(context)
    MemoryListState.initFromStorage(context)
    // 启动时探一次云端连通性(纯后台,失败不影响任何功能)
    LaunchedEffect(Unit) {
        CloudApi.probe()
        CloudApi.refreshStats()
    }
    // ---- 光团可见性:唯一真相 = 有没有登录 ----
    //
    // ══════════════════════════════════════════════════════════════
    // ⚠️ 这里修的是一个**隐私缺陷**(2026-12-12):
    //    用户反馈「没登录时在登录窗口可以看见光团,把登录关闭还可以看见光团」。
    //
    //    根因是"可见性有两个写入口",而且顺序不确定:
    //      入口 A:HomeStage 的 LaunchedEffect(currentUser) → setClustersVisible(false)
    //      入口 B:LightCluster.endIntro() → root.enabled = true  (无条件!)
    //              LightCluster.updateIntro() → root.enabled = true (无条件!)
    //
    //    开场结束/确认页都会调 endIntro(),它把光团强行点亮 ——
    //    如果它比入口 A 晚执行(实际就是),光团就留在可见状态。
    //    关掉登录窗口不会触发任何重算,所以"关了还能看见"。
    //
    //    修法不只是把 endIntro 改掉(那是治标),而是:
    //      1) endIntro / updateIntro / bind / createMemory 全部改成读登录态;
    //      2) 这里再加一路兜底:只要登录态变化(包括变成 null),就重新刷一次;
    //      3) 把"未登录必须隐藏"写成 setClustersVisible 内部的断言式逻辑,
    //         调用方传 true 也没用 —— 未登录时它永远只隐藏。
    // ══════════════════════════════════════════════════════════════
    LaunchedEffect(AuthState.currentUser.value) {
        scene.setClustersVisible(AuthState.currentUser.value != null)
    }
    // 开场/确认页状态变化时重算光团可见性。
    //
    // ⚠️ 这条是「启动界面还有光团」的直接修复(2026-12-12):
    //    光团可见性 = 已登录 且 已进入主场景。
    //    第二个条件(IntroState.active)变化时必须重算,否则:
    //      · 启动 → active=true → 光团隐藏 ✓
    //      · 点「进入空间」→ active=false → **没人通知光团显示**,场景空着
    //      · 退出登录 → showConfirmPage → active=true → 需要重新隐藏
    //   所以这个 effect 本身就是"第二个条件的执行点"。
    LaunchedEffect(IntroState.active.value) {
        scene.refreshClusterVisibility()
        android.util.Log.i(
            "liuguang",
            "intro active=${IntroState.active.value} -> refresh cluster visibility",
        )
    }
    // 开场导演(黑场 / 光之隧道 / 光团飞入 / HUD / 音效)
    //
    // ⚠️ 必须声明在下面的登录 LaunchedEffect **之前**:
    //    登录成功时要调 intro.finishForLogin() 收掉 HUD,
    //    Kotlin 的局部变量作用域按声明顺序,放后面会编译不过。
    val intro = remember { IntroDirector(context) }

    // 登录/注册成功后:装载这个账号的存档、显示光团、关掉认证窗口
    //
    // ⚠️ 注意:这个 effect 必须放在 `val intro = remember { IntroDirector(...) }` **之后**,
    //    因为下面要调 intro.finishForLogin()。Kotlin 的局部变量作用域是按声明顺序的,
    //    放前面会编译不过(Unresolved reference: intro)。
    //    历史上一度放在前面(那时不需要 intro),这次修 bug 时往下挪的。
    //
    // 周期同步协程(登录态变化时重启/停止)
    var syncJob: kotlinx.coroutines.Job? = null
    LaunchedEffect(AuthState.currentUser.value) {
        val user = AuthState.currentUser.value
        if (user != null) {
            // ⚠️ 必须先装**这个账号的**存档(2026-12-12 修复的串号缺陷)。
            //    MemoryListState.initFromStorage 只跑一次(initialized 标记),
            //    而且是在组合最开始、还没登录时跑的 —— 那时读的是 guest 存档。
            //    于是 cs 登录后场景里是空的,得重启 App 才能看到自己的光团。
            //    现在登录时强制重新加载,切账号也不会串(存档按用户名隔离)。
            // ⚠️ 顺序很重要:先 enterScene() 把开关翻过来,再 reload。
            //
            //    reloadMemoriesForUser 内部最后会调 refreshClusterVisibility(),
            //    如果那时 sceneEntered 还是 false,刚建好的光团会被判成"不该显示",
            //    虽然紧接着 enterScene() 会再刷一次,但中间多一次无效的翻转,
            //    而且日志容易看混。先翻开关再装配,一次到位。
            // ══════════════════════════════════════════════════════════
            // ⚠️ 登录成功后**必须真正结束开场**(2026-12-13 修复)
            //
            //   上一版为了"最小化登录窗口后能看见 LINK START",
            //   把 loginInstead 里的 intro.confirm() 换成了
            //   intro.showConfirmPage()(只定格,不结束)。
            //
            //   结果出了个更严重的问题:
            //     用户登录成功进入场景,**LINK START 面板一直挂着不消失**,
            //     挡在场景中间,光团/窗口都被它挡着。
            //   因为"结束开场"这件事原来只在 confirm() 里做,
            //   而 confirm() 被我们拿掉了,就再也没人做了。
            //
            //   修法:登录成功这条路径上显式收掉开场。
            //   这里的语义也很清楚:**登录完成 = 确认页使命结束**,
            //   该把面板收起来,让用户看到真正的场景。
            // ══════════════════════════════════════════════════════════
            intro.finishForLogin()
            scene.enterScene()
            scene.reloadMemoriesForUser(context)
            // 只在这里关一次。登录按钮的 onClick 里不再调 closeWindowContainer,
            // 否则重复关闭会让系统的窗口管理器状态错乱。
            navigator.closeWindowContainer("auth_window")
            // 认证结束,Stage 收回输入控制权
            AuthState.showLogin.value = false
            AuthState.showRegister.value = false
            // ---- 登录成功后:从云端拉取附近的公开光团 ----
            // 这是"别人留下的光团"唯一的来源。失败(断网/服务器挂了)时
            // 回调会收到空列表,场景里只有自己的光团,App 照常可用。
            scene.syncNearbyFromCloud(context)
        } else {
            // 退出登录 / 从没登录过:光团必须立刻全部消失。
            scene.leaveScene()
        }
    }
    // ══════════════════════════════════════════════════════════════
    // 云端周期同步(2026-12-13 修复「都不同步」)
    //
    // 原来同步**只在登录成功那一瞬间**触发一次。后果:
    //   A 账号登录后,B 才上传了新光团 → A 永远看不到,除非重登。
    //   用户反馈「test 显示 cs 有光团但都不同步」。
    //
    // 现在登录期间每 30 秒拉一次。30 秒的权衡:
    //   太短会频繁打服务器(演示时画面反复闪动),太长感觉不到"在同步"。
    // 同步本身幂等(先清旧 MAP 光团再拉新的),重复调用安全。
    // 登出后这个 effect 会被取消(currentUser 变 null → LaunchedEffect 判定不满足)。
    // ══════════════════════════════════════════════════════════════
    LaunchedEffect(AuthState.currentUser.value) {
        if (AuthState.currentUser.value == null) return@LaunchedEffect
        while (true) {
            delay(30_000L)
            // 每轮都重新确认:期间可能已经登出
            if (AuthState.currentUser.value != null && IntroState.active.value.not()) {
                scene.syncNearbyFromCloud(context)
            }
        }
    }
    // 窗口被关掉时同步关闭场景内容(见 MemoryWindowContent 里的监听)
    MemoryState.followClose = { id -> scene.closeContentById(id) }
    // ══════════════════════════════════════════════════════════════
    // 光团可见性的唯一真相:scene.enterScene() / scene.leaveScene()
    //
    // 为什么收得这么死(2026-12-13):
    //   用户反复反馈「启动界面还有光团」「没登录时能看见光团」。
    //   查下来根因是可见性有太多写入口,而且任何一个时序缝隙都会漏:
    //     · DisposableEffect 里 IntroState.reset() 把 active 置 false →
    //       那一瞬间看起来"已经在场景里了" → 光团亮一帧 → 又被藏起来。
    //   一帧的闪现用户就能看见。
    //
    //   现在改成显式的单向开关:只有下面这几个回调能改它。
    //     replay        → leaveScene()(重播 = 回到开场)
    //     confirm       → enterScene()(用户亲手点了进入)
    //     showConfirmPage → leaveScene()(退出登录回确认页)
    //     loginInstead  → leaveScene()(未登录,场景不该有光团)
    // ══════════════════════════════════════════════════════════════
    IntroControl.replay = {
        scene.leaveScene()
        intro.replay()
    }
    // 「进入空间」按钮 → 由使用者亲手确认,开场不会自己收尾
    IntroControl.confirm = {
        intro.confirm()
        // intro.confirm() 内部会 endIntro(),但可见性由这里显式打开:
        // 不依赖 endIntro 里的任何判断,避免顺序问题。
        scene.enterScene()
    }
    // 退出登录后回到 LINK START 确认页(不重播隧道动画)
    IntroControl.showConfirmPage = {
        scene.leaveScene()
        intro.showConfirmPage()
    }
    // 调试:直接用按钮中心坐标验证命中判定(模拟器射线测不了)
    IntroControl.debugTestConfirmHit = { intro.debugTestConfirmHit() }
    // 未登录时的「登录」按钮:弹登录窗口,**但让 LINK START 留在背后**
    //
    // ══════════════════════════════════════════════════════════════
    // ⚠️ 关键改动(2026-12-13):不再调用 intro.confirm()
    //
    //   用户反馈两轮:
    //     1) 「进入空间之后把登录窗口关了就什么都没有了」
    //     2) 「最小化登录窗口也要回弹 link 页面」
    //
    //   第一次修:监听到窗口关闭/最小化再调 showConfirmPage 把面板找回来。
    //   但「最小化」这个事件**SDK 根本没暴露** —— 实测:
    //     · isOnstage 最小化后仍是 true
    //     · isSighted 最小化后仍是 true
    //   两条路都不通,因为最小化不是"看不见",是"被系统收起来了"。
    //
    //   ✔ 最终思路:与其检测到再补救,**不如一开始就不让它消失**。
    //     点「登录」时**不结束开场**(不调 intro.confirm()),
    //     只把 HUD 保持在确认页状态,然后把登录窗口叠在上面。
    //     这样用户:
    //       · 关窗口 → 背后就是 LINK START(不需要任何检测)✓
    //       · 最小化 → 背后还是 LINK START                    ✓
    //
    //   代价:开场导演的 active 保持 true,主循环仍在 tick。
    //   但 tick 在 awaitingConfirm 状态下只做轻微刷新,开销可忽略;
    //   而且这本来就是"停在确认页"的正常状态。
    // ══════════════════════════════════════════════════════════════
    IntroControl.loginInstead = {
        val nav = navigator
        // 未登录点「登录」:场景里不能有光团(隐私)
        scene.leaveScene()
        // ★ 不调 intro.confirm(),改为调 showConfirmPage():
        //   后者把 HUD/光团定到"确认页姿势"但**不结束开场**,
        //   面板会一直留在场景里。
        intro.showConfirmPage()
        // 标记登录态:让 Stage 让出输入(否则登录窗口点不动)
        AuthState.showLogin.value = true
        nav.openWindowContainer("auth_window")
    }

    // ⚠️ 防御性重绑:每次 HomeStage 重组都重新挂一遍回调。
    // 因为 IntroDirector.destroy() 会把这三个全局回调置 null,
    // 如果组合重建时没有重新赋值,按钮就会彻底失效(表现为"点进入空间没反应")。
    LaunchedEffect(Unit) {
        IntroControl.replay = {
            scene.leaveScene()
            intro.replay()
        }
        IntroControl.confirm = {
            intro.confirm()
            scene.enterScene()
        }
        IntroControl.showConfirmPage = {
            scene.leaveScene()
            intro.showConfirmPage()
        }
        IntroControl.loginInstead = {
            val nav = navigator
            scene.leaveScene()
            // 和上面那份保持一致:不结束开场,只定格到确认页
            intro.showConfirmPage()
            AuthState.showLogin.value = true
            nav.openWindowContainer("auth_window")
        }
    }
    // 唤出快捷面板(WindowContainer)
    //
    // ⚠️ 卡顿根因(2026-12-09 实测):
    // 每次 openWindowContainer 都会**新建一个 SpatialStubActivity**,
    // 而关闭只是让它离场、Activity 并不销毁。反复点长按/调试广播时,
    // stub 会一路堆到十几个(实测 18 个),每次点击都要遍历这么多窗口,
    // 于是"点起来越来越卡"。
    //
    // 修法:用一个状态标记"面板是否已开",
    //   - 已开:直接忽略,不再重复 open;
    //   - 未开:先 close 一次(清掉可能残留的实例)再 open。
    // 这样无论点多少次,场景里最多只有一个 dock_window。
    var dockShown by remember { mutableStateOf(false) }
    DockControl.debugShow = {
        if (dockShown) {
            android.util.Log.i("liuguang", "dock already shown, skip open")
        } else {
            dockShown = true
            android.util.Log.i("liuguang", "open dock_window (single)")
            // 先关一次:清掉之前可能残留的实例,避免叠加
            runCatching { navigator.closeWindowContainer("dock_window") }
            navigator.openWindowContainer("dock_window")
        }
    }

    // ---- 启动空间网格扫描(带 SPATIAL_DATA 权限门)----
    //
    // ⚠️ 代码缺陷审查报告 P0-1(2026-12-13 坐实):
    //   空间网格扫描必须运行时申请 SPATIAL_DATA 权限,否则真机拿不到网格。
    //   之前的实现直接 MeshTrackingManager.start(),无任何权限检查。
    //
    //   这里统一收口:所有"开始扫描"的入口都先过这个门:
    //     · 已有权限 → 直接 start,回调 true
    //     · 无权限   → 发起运行时申请,授权后回调里 start
    //
    //   申请是异步的(系统弹框),所以回调 true 只表示"已启动"。
    fun startMeshScanWithPermission(onStarted: (Boolean) -> Unit) {
        // ⚠️ 2026-12-17:空间记录功能已关闭(见 SpatialRecordPolicy)。
        //   在权限门之前短路:不申请 SPATIAL_DATA,也不启动扫描。
        if (!SpatialRecordPolicy.ENABLED) {
            android.util.Log.i("liuguang", "MESH: recording disabled -> scan not started")
            onStarted(false)
            return
        }
        val has = SpatialPermissionHelper.hasPermission?.invoke() ?: true
        if (has) {
            val ok = scene.startSpatialMesh()
            android.util.Log.i("liuguang", "MESH: start (has permission) -> $ok")
            onStarted(ok)
        } else {
            android.util.Log.i("liuguang", "MESH: requesting SPATIAL_DATA permission")
            SpatialPermissionHelper.request?.invoke { granted ->
                if (granted) {
                    val ok = scene.startSpatialMesh()
                    android.util.Log.i("liuguang", "MESH: start (after grant) -> $ok")
                    onStarted(ok)
                } else {
                    android.util.Log.w("liuguang", "MESH: SPATIAL_DATA denied by user")
                    SpatialScanState.stage.value = SpatialScanState.Stage.IDLE
                    onStarted(false)
                }
            }
        }
    }

    // ---- 三个快捷动作 ----
    // 点击后先关掉工具条窗口,再打开目标窗口(关的是不同窗口,不会冲突)。
    // 同时把 dockShown 复位,这样下次长按还能正常唤出。
    DockControl.debugCreate = {
        CreateState.title.value = androidx.compose.ui.text.input.TextFieldValue("")
        CreateState.content.value = androidx.compose.ui.text.input.TextFieldValue("")
        CreateState.name.value = androidx.compose.ui.text.input.TextFieldValue("")
        CreateState.image.value = null
        CreateState.audio.value = null
        CreateState.model.value = null
        CreateState.video.value = null
        CreateState.naming.value = false
        CreateState.renameTargetId.value = null
        // 新建时清空编辑模式与可见性(默认私密)
        CreateState.editTargetId.value = null
        CreateState.isPublic.value = false
        dockShown = false
        navigator.closeWindowContainer("dock_window")
        navigator.openWindowContainer("create_window")
    }
    DockControl.debugSettings = {
        android.util.Log.i("liuguang", "dock 设置 -> open settings_window")
        dockShown = false
        navigator.closeWindowContainer("dock_window")
        navigator.openWindowContainer("settings_window")
    }
    DockControl.debugProfile = {
        // ⚠️ 窗口 ID 必须和 Main.kt 的声明一致(是 me_window)。
        //    两个 ID 不通,但内容都是 ProfileWindowContent ——
        //    两个入口各点一次就会看到**两个一模一样的内容窗口**(用户反馈的 bug)。
        //    原来这里写 profile_window —— 那个 ID 不存在,窗口打不开。
        android.util.Log.i("liuguang", "dock 我的 -> open me_window")
        dockShown = false
        navigator.closeWindowContainer("dock_window")
        // 和 AuthEvents.onOpenProfile 用同一个窗口 ID,避免出现两个内容相同的窗口
        navigator.openWindowContainer("me_window")
    }
    DockControl.debugRecordSpace = {
        // ⚠️ 2026-12-17:空间记录功能已关闭(见 SpatialRecordPolicy)。
        //   工具球里的「记录空间」不再启动扫描/不再申请权限,
        //   只打开占位说明窗口(scan_window 内容已改为「敬请期待」)。
        android.util.Log.i("liuguang", "dock 记录空间 -> placeholder notice (recording disabled)")
        dockShown = false
        navigator.closeWindowContainer("dock_window")
        SpatialScanState.reset()
        SpatialScanState.targetMemoryId.value = null
        runCatching { navigator.closeWindowContainer("scan_window") }
        navigator.openWindowContainer("scan_window")
    }

    // 调试:广播直接建一个测试光团(用于自动化验证位置持久化)
    DockControl.debugCreateFromBroadcast = { suffix ->
        scene.createMemory(
            titleText = "测试光团$suffix",
            contentText = "用于验证位置是否落盘",
            nameText = "测试$suffix",
            image = null, audio = null, model = null, video = null,
        )
        android.util.Log.i("liuguang", "broadcast created memory: 测试光团$suffix")
    }

    DockControl.debugTestCloseButton = {
        // 找到当前视频的关闭按钮根实体,再拿它的一个**子实体**去模拟命中 ——
        // 这样才真正验证了"命中子实体也能找到按钮"这个修复。
        val entry = scene.firstVideoCloseChildForTest()
        if (entry == null) {
            android.util.Log.w("liuguang", "DEBUG_TEST_CLOSE_BTN: no video close button")
        } else {
            val matches = scene.isVideoCloseButton(entry)
            val owner = scene.videoCloseOwnerId(entry)
            android.util.Log.i(
                "liuguang",
                "DEBUG_TEST_CLOSE_BTN: isButton=$matches owner=$owner",
            )
            if (matches && owner != null) scene.closeVideoById(owner)
        }
    }
    DockControl.debugTestPlayButton = {
        // 拿控制条接收盒自己当 target:验证能否识别出"是哪个视频的控制条" + 播放状态翻转
        val target = scene.videoControlHitBoxForTest()
        if (target == null) {
            android.util.Log.w("liuguang", "DEBUG_TEST_PLAY_BTN: no hitbox")
        } else {
            val owner = scene.videoControlOwnerOf(target)
            val before = owner?.let { VideoState.of(it).playing.value }
            android.util.Log.i(
                "liuguang",
                "DEBUG_TEST_PLAY_BTN: owner=$owner playingBefore=$before",
            )
            if (owner != null) {
                scene.toggleVideoPlayById(owner)
                android.util.Log.i(
                    "liuguang",
                    "DEBUG_TEST_PLAY_BTN: playingAfter=${VideoState.of(owner).playing.value}",
                )
            }
        }
    }

    DockControl.debugMakePublicOrb = {
        // 用当前登录账号建一个公开光团。
        // isPublic=true 会让 createMemory 里自动调 CloudApi.shareMemory 上传。
        val me = AuthState.currentUser.value ?: "unknown"
        scene.createMemory(
            titleText = "公开测试光团",
            contentText = "这条应该能被另一个账号看到",
            nameText = "$me 的公开光团",
            image = null, audio = null, model = null, video = null,
            isPublic = true,
        )
        android.util.Log.i(
            "liuguang",
            "DEBUG_MAKE_PUBLIC_ORB: created public orb by user=$me",
        )
    }

    // ---- 「我的」页里的光团管理动作 ----
    // 这三个都不依赖"长按选中",直接带 id 调,因为用户是从列表里点的。
    ProfileControl.togglePublic = { id -> scene.toggleMemoryPublic(id) }

    // 调试:按 id 直接打开光团(等价于模拟一次短按)。
    // 仅用于模拟器上验证 3D 视频面板 —— 模拟器射线点不到实体。
    DockControl.debugOpenMemory = { id ->
        scene.toggleContentById(id)
        android.util.Log.i("liuguang", "debugOpenMemory: $id")
    }
    DockControl.debugMakeVideoOrb = {
        scene.createMemory(
            titleText = "带视频的光团",
            contentText = "用来验证视频面板和右上角关闭按钮",
            nameText = "海边",
            image = null,
            audio = null,
            model = null,
            // assets 里自带的示例视频
            video = "videos/2.mp4",
            isPublic = false,
        )
        // 建完立刻打开最后一个光团
        val last = MemoryListState.memories.lastOrNull()
        if (last != null) {
            scene.toggleContentById(last.id)
            android.util.Log.i("liuguang", "debugMakeVideoOrb: created+opened ${last.id}")
        }
    }

    DockControl.debugMakeEmptyTitleOrb = {
        // 标题留空、只写内容 —— 这是产品允许的用法,但之前点不开
        scene.createMemory(
            titleText = "",
            contentText = "只有内容没有标题的光团",
            nameText = "",
            image = null, audio = null, model = null, video = null,
            isPublic = false,
        )
        val last = MemoryListState.memories.lastOrNull()
        android.util.Log.i(
            "liuguang",
            "DEBUG_MAKE_EMPTY_TITLE_ORB: created id=${last?.id} title=[${last?.title}] " +
                "quote=[${last?.quote}]",
        )
        // 建完立刻按"真机短按"的路径打开它,直接验证窗口会不会弹
        if (last != null) {
            val idx = MemoryListState.memories.indexOfFirst { it.id == last.id }
            DockControl.debugOpenMemoryWindow?.invoke(idx)
        }
    }

    // 空间网格的开关(设置页用)
    //
    // on=true  → 首次打开时启动扫描;已启动则只恢复显示
    // on=false → 停止扫描并销毁网格(彻底关掉,省电省性能)
    SpatialMeshControl.toggle = { on ->
        if (!SpatialRecordPolicy.ENABLED) {
            android.util.Log.i("liuguang", "MESH: toggle blocked (recording disabled)")
        } else {
            if (on) {
                if (!SpatialMeshManager.running) {
                    val ok = scene.startSpatialMesh()
                    android.util.Log.i("liuguang", "MESH: start -> $ok")
                }
                SpatialMeshManager.setVisible(true)
            } else {
                SpatialMeshManager.stop()
                android.util.Log.i("liuguang", "MESH: stopped by user")
            }
        }
    }
    // 保存当前扫描到的房间(用户要的"下次打开还回到这个房间")
    SpatialMeshControl.save = {
        val n = SpatialMeshManager.saveToDisk(context)
        android.util.Log.i("liuguang", "MESH: saved $n meshes")
        n
    }
    // 从存档重建(不重新扫描)
    SpatialMeshControl.restore = {
        val add = scene.entityAdder()
        if (add == null) {
            android.util.Log.w("liuguang", "MESH: restore skipped, scene not bound")
            0
        } else {
            val n = SpatialMeshManager.loadFromDisk(context, add)
            android.util.Log.i("liuguang", "MESH: restoring $n meshes from disk")
            n
        }
    }
    SpatialMeshControl.hasSaved = { SpatialMeshManager.hasSaved(context) }
    SpatialMeshControl.clearSaved = { SpatialMeshManager.clearSaved(context) }

    // ---- 给某个光团录制空间(长按菜单「记录这个空间」)----
    //
    // 流程:
    //   1) 记录目标 id,重置扫描状态
    //   2) 启动网格扫描
    //   3) 打开引导窗口,提示环视房间
    //   4) 用户在引导窗口点「保存」→ finishScan 里落盘 + 绑定到光团
    SpatialMeshControl.recordForMemory = { memoryId ->
        // ⚠️ 2026-12-17:空间记录功能已关闭(见 SpatialRecordPolicy)。
        //   长按菜单里的「记录这个空间」不再启动扫描,只打开占位说明窗口。
        android.util.Log.i("liuguang", "MESH: record space for $memoryId -> placeholder notice (disabled)")
        SpatialScanState.reset()
        SpatialScanState.targetMemoryId.value = memoryId
        runCatching { navigator.closeWindowContainer("scan_window") }
        navigator.openWindowContainer("scan_window")
    }

    // finishScan 的实际逻辑(被下面的 try/catch 包住调用)
    //
    // ⚠️ 必须定义在 SpatialMeshControl.finishScan 赋值**之前**:
    //    Kotlin 局部函数按声明顺序生效,放后面会 Unresolved reference。
    fun doFinishScan() {
        // ---- 决定目标光团 ----
        // 两种模式:
        //   A) 长按光团 →「记录这个空间」:targetMemoryId 已有值,绑定到它
        //   B) 工具球 →「记录空间」:targetMemoryId 为 null,扫完**新建**一个光团
        var mid = SpatialScanState.targetMemoryId.value
        if (mid == null) {
            // 新建模式:造一个光团,标题默认「记录的空间」
            val newId = "space_" + System.currentTimeMillis()
            scene.createMemory(
                titleText = "记录的空间",
                contentText = "这个空间里的一段记忆",
                nameText = "空间",
                image = null, audio = null, model = null, video = null,
                idOverride = newId,
            )
            mid = newId
            SpatialScanState.targetMemoryId.value = newId
            android.util.Log.i("liuguang", "MESH: finishScan new-orb mode -> created $newId")
        }

        // 绑定网格到光团:写 filesDir/roommesh/<id>.json
        val n = SpatialMeshManager.saveToMemory(context, mid)
        // 更新 Memory.roomMesh 字段并落盘
        val idx = MemoryListState.memories.indexOfFirst { it.id == mid }
        if (idx >= 0) {
            val old = MemoryListState.memories[idx]
            val updated = old.copy(roomMesh = "${mid}.json")
            MemoryListState.memories[idx] = updated
            scene.updateClusterMemory(mid, updated)
            scene.persistMemories()
        }
        // ---- 上传云端(仅公开光团) ----
        // 用户需求:「保存上传云端」
        // 私密光团的空间只留本地,公开光团的空间才上传 —— 和光团本体同一规则。
        //
        // ⚠️ 用 snapshotJsonAsync 而不是 snapshotJson(2026-12-13 修 ANR 风险):
        //   几万顶点序列化要几十~几百毫秒,在主线程直接做会卡顿甚至 ANR。
        //   异步版本在 IO 线程做完再回调主线程。
        val mem = MemoryListState.memories.firstOrNull { it.id == mid }
        if (mem?.isPublic == true) {
            SpatialMeshManager.snapshotJsonAsync { json ->
                if (json != null) {
                    CloudApi.uploadRoomMesh(context, mid, json) { err ->
                        android.util.Log.i(
                            "liuguang",
                            "MESH: upload room to cloud -> ${err ?: "ok"}",
                        )
                    }
                }
            }
        }
        // 停掉 tracking(网格实体保留 —— 用户刚扫完想看看效果)
        // ⚠️ P1-5:之前注释写"只停 tracking"但实际没调 stop,
        //   导致保存后 tracking 仍跑,持续产网格、耗电涨内存。
        //   现在真正停掉 tracking,但**保留已建的网格实体**供用户查看。
        SpatialMeshManager.stopTrackingKeepEntities()
        SpatialScanState.savedOk.value = n > 0
        SpatialScanState.stage.value = SpatialScanState.Stage.DONE
        android.util.Log.i("liuguang", "MESH: finishScan saved $n meshes to $mid")

        // ★ 保存后立刻转为"悬浮模型"展示(2026-12-13,修「一直在扫描状态」):
        //
        //   用户反馈:「扫描完空间之后还是一直在扫描状态那种」
        //
        //   原因:扫描模式下网格**贴在真实墙面的原始位置**(那是它们被扫到的地方),
        //   半透明/实体面片覆盖在眼前的真实房间上 —— 用户看起来就像"还在扫描"。
        //
        //   修法:保存成功后:
        //     1) 清掉贴墙的网格实体
        //     2) 直接用刚存的文件重建为悬浮模型(正前方、缩放、可抓取)
        //   这样"扫描态"和"模型态"彻底分离,一眼能看出扫描结束了。
        if (n > 0) {
            SpatialMeshManager.rebuildAsFloatingModel(context, mid, scene.entityAdder())
        }
    }

    // ---- 引导窗口点「保存这个空间」----
    //
    // ⚠️ 整体必须包 try/catch(2026-12-13 补):
    //   保存过程要序列化几万顶点(snapshotJson)、写文件、更新列表。
    //   其中任何一步抛异常(内存不足 / 顶点数据异常 / 磁盘满),
    //   stage 就会永远停在 SAVING —— 用户看到"正在保存…"卡在那儿。
    //   虽然标题栏的 ✕ 仍然可点(能退出),但会让人以为死机。
    //
    //   所以这里保证:**无论成功失败,一定走到 DONE**,失败时 savedOk=false。
    SpatialMeshControl.finishScan = finishScan@{
        if (!SpatialRecordPolicy.ENABLED) {
            android.util.Log.i("liuguang", "MESH: finishScan blocked (recording disabled)")
            return@finishScan
        }
        SpatialScanState.stage.value = SpatialScanState.Stage.SAVING
        try {
            doFinishScan()
        } catch (t: Throwable) {
            android.util.Log.e("liuguang", "MESH: finishScan failed: ${t.message}", t)
            SpatialScanState.savedOk.value = false
            SpatialScanState.stage.value = SpatialScanState.Stage.DONE
            // 保存失败要把 tracking 停掉,否则它会一直在后台跑
            runCatching { SpatialMeshManager.stopTrackingKeepEntities() }
        }
    }

    // ---- 点光团里的「进入空间」----
    SpatialMeshControl.openMemoryRoom = openRoom@{
        if (!SpatialRecordPolicy.ENABLED) {
            android.util.Log.i("liuguang", "MESH: openMemoryRoom blocked (recording disabled)")
            return@openRoom
        }
        val memoryId = it
        val add = scene.entityAdder()
        if (add == null) {
            android.util.Log.w("liuguang", "MESH: openMemoryRoom skipped, scene not bound")
            return@openRoom
        }
        // 1) 本地有文件就本地加载。
        //    ⚠️ P1-2 修复(2026-12-13):loadMemoryRoom 内部协程异步加载,
        //    同步返回的 count 恒为 0,不能用它判断"本地有没有"。
        //    改用 hasRoomFor(同步查文件是否存在)来判断是否走云端下载。
        if (SpatialMeshManager.hasRoomFor(context, memoryId)) {
            SpatialMeshManager.loadMemoryRoom(context, memoryId, add)
            android.util.Log.i("liuguang", "MESH: openMemoryRoom $memoryId -> loading local")
            SpatialMeshManager.setVisible(true)
            return@openRoom
        }
        // 2) 本地没有 → 尝试从云端下载(公开光团的空间)
        CloudApi.downloadRoomMesh(context, memoryId) { data ->
            if (data == null) {
                android.util.Log.w("liuguang", "MESH: $memoryId no local and no cloud room")
                return@downloadRoomMesh
            }
            // 下载到的 JSON 写到本地,再用本地加载路径重建
            val f = SpatialMeshManager.fileFor(context, memoryId)
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                runCatching {
                    f.parentFile?.mkdirs()
                    f.writeText(data)
                }
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    // ⚠️ loadMemoryRoom 的返回值恒为 0(内部协程异步加载),
                    //    不能用它判成功。文件已经写下来了,直接加载 + 设为可见即可。
                    SpatialMeshManager.loadMemoryRoom(context, memoryId, add)
                    android.util.Log.i(
                        "liuguang",
                        "MESH: openMemoryRoom $memoryId -> downloaded, loading from local",
                    )
                    SpatialMeshManager.setVisible(true)
                }
            }
        }
    }

    // 调试:启停空间网格
    DockControl.debugToggleMesh = {
        if (!SpatialRecordPolicy.ENABLED) {
            android.util.Log.i("liuguang", "MESH: debugToggleMesh blocked (recording disabled)")
        } else {
            if (SpatialMeshManager.running) {
                SpatialMeshManager.stop()
                android.util.Log.i("liuguang", "MESH: stopped")
            } else {
                // 网格实体通过 content.addEntity 加入场景。
                // 这里没有 content 引用,用 scene 里保存的 addEntity 回调。
                val ok = scene.startSpatialMesh()
                android.util.Log.i("liuguang", "MESH: start -> $ok")
            }
        }
    }
    DockControl.debugToggleMeshVisible = {
        SpatialMeshManager.toggle()
    }
    DockControl.debugSaveMesh = {
        val n = SpatialMeshControl.save?.invoke() ?: 0
        android.util.Log.i("liuguang", "MESH: debug save -> $n meshes")
    }
    DockControl.debugRestoreMesh = {
        val n = SpatialMeshControl.restore?.invoke() ?: 0
        android.util.Log.i("liuguang", "MESH: debug restore -> $n meshes")
    }
    DockControl.debugInjectFakeRoom = {
        val add = scene.entityAdder()
        if (add == null) {
            android.util.Log.w("liuguang", "MESH: inject skipped, scene not bound")
        } else {
            val n = SpatialMeshManager.injectFakeRoomForTest(add)
            android.util.Log.i("liuguang", "MESH: injected fake room -> $n")
        }
    }
    DockControl.debugRecordRoomToLastOrb = {
        // 1) 注入假房间(模拟扫描到网格)
        val add = scene.entityAdder()
        if (add != null) SpatialMeshManager.injectFakeRoomForTest(add)
        // 2) 走 finishScan 真实逻辑。
        //    如果场景里有自己的光团 → 绑定到它(旧路径)
        //    如果没有 → targetMemoryId 保持 null,触发"新建光团"模式(dock 入口)
        val last = MemoryListState.memories.lastOrNull { it.isMine() }
        SpatialScanState.targetMemoryId.value = last?.id
        SpatialMeshControl.finishScan?.invoke()
        val newId = SpatialScanState.targetMemoryId.value
        android.util.Log.i(
            "liuguang",
            "MESH: end-to-end record done, target=$newId " +
                "roomMesh=${newId?.let { id -> MemoryListState.memories.firstOrNull { it.id == id }?.roomMesh }}",
        )
    }
    DockControl.debugEnterSpace = {
        // 找一个绑定了空间的、自己的光团,直接走「进入空间」的真实路径
        val target = MemoryListState.memories.firstOrNull {
            it.isMine() && it.roomMesh != null
        }
        if (target == null) {
            android.util.Log.w("liuguang", "ENTER_SPACE: 没有绑定空间的光团")
        } else {
            android.util.Log.i(
                "liuguang",
                "ENTER_SPACE: 进入 ${target.id} (roomMesh=${target.roomMesh})",
            )
            SpatialMeshControl.openMemoryRoom?.invoke(target.id)
        }
    }
    DockControl.debugLoadLargestRoom = {
        // 直接找 files/roommesh 下最大的那个 json(通常是真实扫描的房间)
        val dir = java.io.File(context.filesDir, "roommesh")
        val largest = dir.listFiles()?.filter { it.name.endsWith(".json") }
            ?.maxByOrNull { it.length() }
        if (largest == null) {
            android.util.Log.w("liuguang", "LOAD_ROOM: files/roommesh 下没有 json")
        } else {
            val add = scene.entityAdder()
            if (add == null) {
                android.util.Log.w("liuguang", "LOAD_ROOM: 场景未绑定")
            } else {
                android.util.Log.i(
                    "liuguang",
                    "LOAD_ROOM: 加载 ${largest.name} (${largest.length()/1024} KB)",
                )
                SpatialMeshManager.loadRoomFileForTest(largest, add)
                SpatialMeshManager.setVisible(true)
            }
        }
    }

    DockControl.debugRayCastCloseBtn = {
        scene.debugCloseButtonGeometry()
    }

    // 调试:尝试拖动别人的光团,验证被拒绝
    DockControl.debugTryDragOtherOrb = {
        val me = AuthState.currentUser.value
        val other = MemoryListState.memories.firstOrNull { !it.isMine() }
        if (other == null) {
            android.util.Log.w("liuguang", "DRAG_TEST: 场景里没有别人的光团(user=$me)")
        } else {
            val root = scene.clusterRootOf(other.id)
            if (root == null) {
                android.util.Log.w("liuguang", "DRAG_TEST: 找不到实体 ${other.id}")
            } else {
                val before = root.components[TransformComponent::class.java]?.position
                // 模拟一次明显的拖动(100px,约 4cm)
                scene.moveCluster(root, 100f, 100f, 100f)
                val after = root.components[TransformComponent::class.java]?.position
                val moved = before != after
                android.util.Log.i(
                    "liuguang",
                    "DRAG_TEST 目标=${other.id}(${other.ownerName()}) " +
                        "before=$before after=$after moved=$moved " +
                        "结论=${if (moved) "❌ 失败,被拖动了" else "✓ 正确,拒绝拖动"}",
                )
            }
        }
    }
    // 调试:只打开菜单窗口(目标已在 MenuState.targetId 里)
    DockControl.debugOpenMenu = {        runCatching { navigator.closeWindowContainer("menu_window") }
        navigator.openWindowContainer("menu_window")
        android.util.Log.i("liuguang", "debugOpenMenu: target=${MenuState.targetId.value}")
    }

    // 调试:对别人的光团跑一遍越权操作,验证全部被拒绝
    DockControl.debugTryHackOtherOrb = {
        val me = AuthState.currentUser.value
        // 找一个"不是当前用户"的光团(云端拉回来的地图光团最典型)
        val other = MemoryListState.memories.firstOrNull { !it.isMine() }
        if (other == null) {
            android.util.Log.w(
                "liuguang",
                "HACK_TEST: 场景里没有别人的光团(user=$me)",
            )
        } else {
            android.util.Log.i(
                "liuguang",
                "HACK_TEST 开始: 目标是 ${other.ownerName()} 的光团 ${other.id}" +
                    "(原始 isPublic=${other.isPublic}),当前用户=$me",
            )
            // 1) 改可见性(用户点名的那条)
            scene.toggleMemoryPublic(other.id)
            // 2) 改内容
            scene.updateMemory(
                id = other.id, title = "被篡改的标题", quote = "被篡改的内容",
                name = "被篡改的名字", image = null, audio = null,
                model = null, video = null, isPublic = true,
            )
            // 3) 改名
            scene.renameMemory(other.id, "被篡改")
            // 4) 删除
            scene.deleteMemory(other.id)
            // 5) 校验:数据必须一个字节都没变
            val after = MemoryListState.memories.firstOrNull { it.id == other.id }
            android.util.Log.i(
                "liuguang",
                "HACK_TEST 结果: 还在=${after != null} " +
                    "title=[${after?.title}] name=[${after?.name}] " +
                    "isPublic=${after?.isPublic}",
            )
        }
    }

    // 调试:真正打开第 N 个光团的内容窗口(走和真机点击完全相同的那条路径)
    DockControl.debugOpenMemoryWindow = { index ->        val mem = MemoryListState.memories.getOrNull(index)
        if (mem == null) {
            android.util.Log.w("liuguang", "debugOpenMemoryWindow: no memory at $index")
        } else {
            val clusterRoot = scene.clusterRootOf(mem.id)
            if (clusterRoot == null) {
                android.util.Log.w("liuguang", "debugOpenMemoryWindow: no cluster for ${mem.id}")
            } else {
                scene.toggleMemory(clusterRoot) { memory, idx, open ->
                    val winId = "memory_window_$idx"
                    val audioWinId = "audio_window_$idx"
                    if (open) {
                        // 和真机点击路径保持一致:只有内容没有标题时也要开文字窗口
                        val hasTextContent = memory.title.isNotEmpty() ||
                            memory.quote.isNotEmpty()
                        if (hasTextContent) {
                            navigator.openWindowContainer(winId)
                        } else if (memory.audio != null) {
                            navigator.openWindowContainer(audioWinId)
                        }
                    } else {
                        scene.closeContentById(memory.id)
                        navigator.closeWindowContainer(winId)
                        navigator.closeWindowContainer(audioWinId)
                    }
                }
                android.util.Log.i("liuguang", "debugOpenMemoryWindow: opened $index (${mem.id})")
            }
        }
    }

    ProfileControl.edit = { id ->        // 复用菜单的编辑流程:设好 targetId 再触发 editRequested,
        // 由 LaunchedEffect 统一处理"预填 + 打开 create_window"
        MenuState.targetId.value = id
        MenuState.editRequested.value = true
    }

    // 光团内容窗口里点「主人胶囊」→ 打开这个人的主页。
    //
    // 为什么先 close 再 open(和 dock_window 同一套手法):
    //   WindowContainer 的 open 不会自动去重,连点两次就会出现**两个内容相同的窗口**
    //   (之前「我的」窗口就是这么出现两个的)。
    //   先关一次能清掉可能残留的实例,保证场景里最多只有一个 owner_window。
    OwnerControl.open = { name ->
        OwnerProfileState.user.value = name
        android.util.Log.i("liuguang", "open owner_window: $name")
        runCatching { navigator.closeWindowContainer("owner_window") }
        navigator.openWindowContainer("owner_window")
    }

    ProfileControl.delete = { id ->
        val index = MemoryListState.memories.indexOfFirst { it.id == id }
        scene.deleteMemory(id)
        // 如果这个光团的文字窗口正开着,一并关掉
        if (index >= 0) navigator.closeWindowContainer("memory_window_$index")
        android.util.Log.i("liuguang", "profile delete: $id")
    }

    DisposableEffect(Unit) {
        // 进入主场景时先兜一次底:清掉可能残留的开场状态。
        // 这是"返回主界面卡死"的第一道防线 —— 单例状态如果停在 active=true,
        // pointerInput 会把后续所有点击吞掉,整屏看起来就是卡死。
        IntroState.reset()
        hmdProvider.start()
        onDispose {
            hmdProvider.stop()
            intro.destroy()
            scene.destroy()
            // 第二道防线:离开主场景时再次清空,保证下次进来是干净的
            IntroState.reset()
        }
    }

    LaunchedEffect(Unit) {
        // 主循环:驱动光团呼吸 + 开场演出。
        //
        // ⚠️ 重要教训(2026-12-10,别再犯):
        // 这里**必须保持 16ms(60fps)**。
        // 我之前为了"省 CPU"改成 33ms,结果 FPS 直接被锁在 31 ——
        // 因为这个需求循环会牵动整个 Compose/渲染管线的刷新节奏,
        // 不是"动画变慢"那么简单,而是**整机帧率掉一半**,
        // 表现为"整体一直不流畅"(用户原话)。
        //
        // 实测:PxrMetric 显示 CPU 只有 3.0ms、GPU 1.9ms,
        // 远低于 16.6ms 的帧预算 —— 性能完全够,之前的降频纯属自伤。
        while (true) {
            // ⚠️ 2026-12-17 修「主循环无异常保护」缺陷:
            //   之前任一 ECS 调用抛异常,整个协程终止 —— 呼吸动画、视频控制条
            //   同步、开场 tick 全部永久停止,而且没有任何日志。
            //   现在单帧异常只记日志,下一帧继续跑。
            try {
                scene.animate()
                // 视频控制条是独立实体(不能 addChild 到视频面板下,否则不渲染),
                // 每帧把它的世界坐标贴到视频下方,视频跟着观察者转动时它也跟着走。
                scene.syncVideoControlPosition()
                // 控制条的**点击接收器**:贴片里的 Compose 按钮收不到空间射线点击,
                // 所以每个视频各配一个隐形碰撞盒。它是独立实体,必须每帧同步位置,
                // 否则"看到的按钮位置"和"能点到的位置"会错开。
                // 这个调用是幂等的:只为还没有盒子的视频补建,已有的不动。
                scene.ensureVideoControlHitBoxes()
                scene.syncVideoControlHitBox()
                intro.tick()
            } catch (t: Throwable) {
                if (t !is kotlinx.coroutines.CancellationException) {
                    android.util.Log.e("liuguang", "main loop frame failed: ${t.message}", t)
                }
            }
            delay(16L)
        }
    }

    // 异步加载"天台夕阳"光团的 3D 场景模型(大 glb 不能阻塞主线程)
    LaunchedEffect(Unit) {
        // ⚠️ 2026-12-17 修「GLB 加载无失败处理」缺陷:
        //   glb 损坏 / 内存不足时之前会抛异常静默终止协程。
        //   现在失败只记日志,场景其余部分照常工作(光团仍显示,只是没有 3D 模型)。
        try {
            val root = Entity.loadSuspend("asset://2026_12_6.glb")
            scene.attachSceneModel(root)
            modelEntity = root
        } catch (t: Throwable) {
            if (t !is kotlinx.coroutines.CancellationException) {
                android.util.Log.e("liuguang", "load 3D model failed: ${t.message}", t)
            }
        }
    }

    // 监听"确认":新建光团 / 修改已有光团 / 重命名已有光团
    LaunchedEffect(CreateState.pending.value) {
        if (CreateState.pending.value) {
            val renameTarget = CreateState.renameTargetId.value
            val editTarget = CreateState.editTargetId.value
            when {
                // ---- 重命名模式:只更新名字 ----
                renameTarget != null -> {
                    val name = CreateState.name.value.text.trim()
                    scene.renameMemory(renameTarget, name)
                }
                // ---- 编辑模式:更新已有光团的内容 + 公开/私密 ----
                editTarget != null -> {
                    scene.updateMemory(
                        id = editTarget,
                        title = CreateState.title.value.text.trim(),
                        quote = CreateState.content.value.text.trim(),
                        name = CreateState.name.value.text.trim(),
                        image = CreateState.image.value,
                        audio = CreateState.audio.value,
                        model = CreateState.model.value,
                        video = CreateState.video.value,
                        isPublic = CreateState.isPublic.value,
                    )
                    android.util.Log.i("liuguang", "updated memory $editTarget")
                }
                // ---- 新建模式 ----
                else -> {
                    val title = CreateState.title.value.text.trim()
                    val content = CreateState.content.value.text.trim()
                    val name = CreateState.name.value.text.trim()
                    val image = CreateState.image.value
                    val audio = CreateState.audio.value
                    val model = CreateState.model.value
                    val video = CreateState.video.value
                    if (title.isNotEmpty() || content.isNotEmpty() || name.isNotEmpty() || image != null || audio != null || model != null || video != null) {
                        scene.createMemory(
                            title, content, name, image, audio, model, video,
                            isPublic = CreateState.isPublic.value,
                        )
                    }
                }
            }
            CreateState.pending.value = false
            CreateState.title.value = androidx.compose.ui.text.input.TextFieldValue("")
            CreateState.content.value = androidx.compose.ui.text.input.TextFieldValue("")
            CreateState.name.value = androidx.compose.ui.text.input.TextFieldValue("")
            CreateState.image.value = null
            CreateState.audio.value = null
            CreateState.model.value = null
            CreateState.video.value = null
            CreateState.naming.value = false
            CreateState.renameTargetId.value = null
            CreateState.editTargetId.value = null
            CreateState.isPublic.value = false
            // 关闭新建窗口
            navigator.closeWindowContainer("create_window")
        }
    }

    // 记忆数量变化(新建光团)时,下一帧补挂新光团的命名标签
    LaunchedEffect(MemoryListState.memories.size) {
        delay(50L) // 等 attachments 重组出新面板
        android.util.Log.i(
            "liuguang",
            "relink attachments: memories=${MemoryListState.memories.size}",
        )
        MemoryListState.memories.forEachIndexed { i, m ->
            scene.attachmentsProvider?.invoke("label_$i")?.let { panel ->
                scene.attachLabel(i, panel)
            } ?: android.util.Log.w("liuguang", "relink: label_$i 不存在")
            // ★ 控制条也要在这里补注册。
            //
            // 原来只补挂标签,漏了控制条 —— 新建的光团永远拿不到自己的控制条,
            // 表现就是"第二个视频没有控制条"。
            // attachments 是按 MemoryListState.memories 的索引声明的,
            // 所以新光团出现后第 i 个 video_control_$i 才会存在,这里正好取到。
            val ctrlPanel = scene.attachmentsProvider?.invoke("video_control_$i")
            if (ctrlPanel != null) {
                scene.registerVideoControlPanel(m.id, ctrlPanel)
                android.util.Log.i(
                    "liuguang",
                    "relink: video_control_$i -> ${m.id} (video=${m.video != null})",
                )
                // 如果这个光团的视频已经打开了,立刻把控制条挂上去
                if (MemoryState.openIds.value.contains(m.id)) {
                    scene.attachVideoControlToPanel(m.id)
                }
            } else {
                android.util.Log.w(
                    "liuguang",
                    "relink: video_control_$i 不存在(memory=${m.id} video=${m.video != null})",
                )
            }
        }
    }

    // ---- 视频状态同步:每个视频各自独立,互不干扰 ----
    //
    // ⚠️ 这段原来是"跟随唯一 activeId"的写法,现在改成遍历所有已打开的视频。
    //    用户要求允许多个视频共存、各自独立控制,所以同步逻辑也必须按 id 处理,
    //    不能再"只同步当前那一个"。

    /** 已打开视频的 id 集合快照,用于让下面的 LaunchedEffect 感知增删 */
    val openVideoIds = VideoState.states.keys.toList()

    // 播放/暂停:逐个比对状态,只对变化过的播放器下发指令
    LaunchedEffect(openVideoIds, VideoState.states.entries.map { it.value.playing.value }) {
        VideoState.states.forEach { (id, st) ->
            val p = scene.playerOf(id) ?: return@forEach
            try {
                if (st.playing.value) p.play() else p.pause()
            } catch (e: Exception) {
                android.util.Log.e("liuguang", "sync play failed $id: ${e.message}")
            }
        }
    }
    // 音量
    LaunchedEffect(openVideoIds, VideoState.states.entries.map { it.value.volume.value }) {
        VideoState.states.forEach { (id, st) ->
            scene.playerOf(id)?.setVolume(st.volume.value)
        }
    }
    // seek 桥接:每个视频各自的 seekTargetMs 独立处理
    LaunchedEffect(openVideoIds, VideoState.states.entries.map { it.value.seekTargetMs.value }) {
        VideoState.states.forEach { (id, st) ->
            val t = st.seekTargetMs.value
            if (t >= 0) {
                st.isSeeking.value = true
                st.positionMs.value = t
                scene.playerOf(id)?.seekTo(t)
                st.seekTargetMs.value = -1L
            }
        }
    }
    // 进度轮询:所有正在播放的视频都刷新自己的进度
    LaunchedEffect(openVideoIds) {
        // 注意:不能提前 return 退出。视频是异步 prepare 的,
        // 光团刚打开时播放器可能还没就绪,提前退出会导致进度条再也不更新。
        while (VideoState.states.isNotEmpty()) {
            VideoState.states.forEach { (id, st) ->
                val p = scene.playerOf(id) ?: return@forEach
                if (st.playing.value && !st.isSeeking.value) {
                    st.positionMs.value = p.getCurrentPosition()
                    val d = p.getDuration()
                    if (d > 0L) st.durationMs.value = d
                }
            }
            delay(500L)
        }
    }

    // 监听"删除请求":菜单里点删除后,删光团 + 关菜单/记忆窗口
    // 监听「记录这个空间」:长按菜单里的光点按钮
    LaunchedEffect(MenuState.recordSpaceRequested.value) {
        if (MenuState.recordSpaceRequested.value) {
            val id = MenuState.targetId.value
            if (id != null) {
                // 所有权校验:只有自己的光团能补充空间
                val target = MemoryListState.memories.firstOrNull { it.id == id }
                if (target == null || !target.isMine()) {
                    android.util.Log.w(
                        "liuguang",
                        "拒绝记录空间: $id 不是当前用户的光团",
                    )
                } else {
                    navigator.closeWindowContainer("menu_window")
                    SpatialMeshControl.recordForMemory?.invoke(id)
                }
            }
            MenuState.recordSpaceRequested.value = false
            MenuState.targetId.value = null
        }
    }

    LaunchedEffect(MenuState.deleteRequested.value) {
        if (MenuState.deleteRequested.value) {            val id = MenuState.targetId.value
            if (id != null) {
                // ⚠️ 所有权校验(2026-12-12):只能删自己的光团。
                //    菜单里已经把"别人的光团"那三个按钮藏掉了,
                //    但这里**必须再校验一次** —— UI 藏起来的按钮不等于操作被禁止,
                //    以后任何新入口(语音指令、快捷手势、调试广播)都可能直接设这个标志。
                val target = MemoryListState.memories.firstOrNull { it.id == id }
                if (target != null && !target.isMine()) {
                    android.util.Log.w(
                        "liuguang",
                        "拒绝删除: ${id} 属于 ${target.ownerName()},不是当前用户" +
                            "(${AuthState.currentUser.value})",
                    )
                    MenuState.deleteRequested.value = false
                    MenuState.targetId.value = null
                    navigator.closeWindowContainer("menu_window")
                    return@LaunchedEffect
                }
                val index = MemoryListState.memories.indexOfFirst { it.id == id }
                scene.deleteMemory(id)
                if (index >= 0) navigator.closeWindowContainer("memory_window_$index")
                navigator.closeWindowContainer("menu_window")
            }
            MenuState.deleteRequested.value = false
            MenuState.targetId.value = null
        }
    }

    // 监听"修改请求":菜单里点「修改」→ 打开**编辑页**(标题/内容/素材/命名/可见性全都能改)。
    //
    // ⚠️ 这里以前有个严重混淆:点「修改」也走 CreateState.naming 分支,
    //    结果打开的是**命名页**(只显示"给这个光团命名" + 可见性),
    //    标题、内容、素材根本看不到 —— 用户报"长按光团需要可以修改内容",
    //    根因就是"修改"和"重命名"走了同一个 naming 分支。
    //
    // 现在严格分开:
    //   renameRequested → 只改名字(命名页)
    //   editRequested   → 改全部内容(编辑页,走 naming=false 的完整表单)
    LaunchedEffect(MenuState.editRequested.value) {
        if (MenuState.editRequested.value) {
            val id = MenuState.targetId.value
            if (id != null) {
                val mem = MemoryListState.memories.firstOrNull { it.id == id }
                // ⚠️ 所有权校验(2026-12-12):只能改自己的光团。
                //    别人公开出来的光团可以看,但不能编辑 ——
                //    改了会连内容一起被重新上传,等于篡改对方的记忆。
                if (mem != null && !mem.isMine()) {
                    android.util.Log.w(
                        "liuguang",
                        "拒绝编辑: $id 属于 ${mem.ownerName()},不是当前用户" +
                            "(${AuthState.currentUser.value})",
                    )
                    MenuState.editRequested.value = false
                    MenuState.targetId.value = null
                    navigator.closeWindowContainer("menu_window")
                    return@LaunchedEffect
                }
                if (mem != null) {
                    // 预填所有可编辑字段
                    CreateState.title.value =
                        androidx.compose.ui.text.input.TextFieldValue(mem.title)
                    CreateState.content.value =
                        androidx.compose.ui.text.input.TextFieldValue(mem.quote)
                    CreateState.name.value =
                        androidx.compose.ui.text.input.TextFieldValue(mem.name)
                    CreateState.image.value = mem.image
                    CreateState.audio.value = mem.audio
                    CreateState.model.value = mem.model
                    CreateState.video.value = mem.video
                    CreateState.isPublic.value = mem.isPublic
                    // ★ 关键区别:编辑模式走**完整表单页**(naming=false),
                    //   而不是命名页 —— 这样标题/内容/素材都能改。
                    CreateState.editTargetId.value = id
                    CreateState.naming.value = false
                    CreateState.renameTargetId.value = null

                    navigator.closeWindowContainer("menu_window")
                    navigator.openWindowContainer("create_window")
                    android.util.Log.i("liuguang", "edit mode opened for $id")
                }
            }
            MenuState.editRequested.value = false
            MenuState.targetId.value = null
        }
    }

    // 监听"重命名请求":菜单里点「重命名」→ 只改名字。
    //
    // ⚠️ 和「修改」严格区分:
    //   重命名 = 只改 name 一个字段,走 naming 页(名字 + 可见性)
    //   修改   = 改全部内容,走完整表单页
    // 两者共用 create_window,靠 naming / editTargetId 两个标记区分流程。
    LaunchedEffect(MenuState.renameRequested.value) {
        if (MenuState.renameRequested.value) {
            val id = MenuState.targetId.value
            if (id != null) {
                val mem = MemoryListState.memories.firstOrNull { it.id == id }
                // ⚠️ 所有权校验(2026-12-12):只能重命名自己的光团。
                if (mem != null && !mem.isMine()) {
                    android.util.Log.w(
                        "liuguang",
                        "拒绝重命名: $id 属于 ${mem.ownerName()},不是当前用户" +
                            "(${AuthState.currentUser.value})",
                    )
                    MenuState.renameRequested.value = false
                    MenuState.targetId.value = null
                    navigator.closeWindowContainer("menu_window")
                    return@LaunchedEffect
                }
                CreateState.name.value =
                    androidx.compose.ui.text.input.TextFieldValue(mem?.name ?: "")
                CreateState.renameTargetId.value = id
                // ★ 必须清掉编辑标记,否则会同时具备"重命名"和"编辑"两种身份
                CreateState.editTargetId.value = null
                CreateState.naming.value = true
                navigator.closeWindowContainer("menu_window")
                navigator.openWindowContainer("create_window")
                android.util.Log.i("liuguang", "rename mode opened for $id")
            }
            MenuState.renameRequested.value = false
            MenuState.targetId.value = null
        }
    }

    SpatialView(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                // 长按(无位移)= 弹菜单;短按 = 切换;拖动 = 移动光团
                var pressTarget: Entity? = null
                var pressTime: Long = 0L
                var pressX = 0f
                var pressY = 0f
                detectSpatialPointerEvent(context, targetedToEntity = TargetEntity.any()) { infos ->
                    // ══════════════════════════════════════════════════════════
                    // 【真机诊断】打印每一次空间指针事件的来源与命中目标
                    //
                    // 为什么加这个(2026-12-13):
                    //   用户问「能不能用手指直接交互,还是只能用手柄」。
                    //   官方文档确认:detectSpatialPointerEvent + TargetEntity.any()
                    //   **会自动接收全部四种输入源**:
                    //     DirectPinch(手指捏合) / Poke(手指戳) /
                    //     GazePinch(视线+捏合) / RayBasedPinch(手柄射线)
                    //   也就是说代码层面不需要任何额外开启。
                    //
                    //   但「代码支持」≠「设备当前真的开了手势」——
                    //   PICO 系统设置里手部和手柄是两种交互模式,用户可能只启用了手柄。
                    //   真机现场如果发现手柄能点、手指不能,就是系统设置的问题,
                    //   不是 App 的 bug。
                    //
                    //   这条日志就是为了区分这两种情况:
                    //     · 日志里出现 source=hand → 手指输入被收到了
                    //     · 完全没日志,但手柄能操作 → 设备处于手柄模式
                    // ══════════════════════════════════════════════════════════
                    if (infos.isNotEmpty()) {
                        val info = infos.first()
                        val tgt = info.targetedEntity
                        val tgtName = tgt?.let { runCatching { it.getName() }.getOrNull() }
                        android.util.Log.i(
                            "liuguang",
                            "SPATIAL_INPUT down=${info.isDownEvent()} up=${info.isUpEvent()} " +
                                "target=[${tgtName ?: "null"}] pos3d=${info.position3D}",
                        )
                    }
                    // 开场动画期间:吞掉所有场景点击/长按,避免误开窗口或把光团拖离原位。
                    // 确认页唯一出路 = 点到「进入空间」按钮本身(点面板别处无效)。
                    //
                    // ⚠️ 卡死防护:这个分支一旦因为状态残留一直为 true,整屏就点不动了
                    // (用户反馈"返回主界面卡死"就是这种表现)。
                    // 所以这里追加两条自救规则:
                    //   1) 不在确认页(演出还在放)→ 最多吞 12 秒,超时自动收掉开场;
                    //   2) 在确认页 → 保留按钮判定,同时保留键盘应急出口(见 IntroControl)。
                    if (IntroState.active.value) {
                        val now = System.currentTimeMillis()
                        val stale = !IntroState.awaitingConfirm.value &&
                            intro.activeForMs(now) > 12_000L
                        if (stale) {
                            android.util.Log.w(
                                "liuguang",
                                "intro watchdog: active but not awaiting for >12s, force end",
                            )
                            intro.confirm()
                        }
                        for (info in infos) {
                            if (info.isUpEvent() && IntroState.awaitingConfirm.value) {
                                // 通道一:命中 HUD 面板实体(unity 里那个按钮是贴图,
                                // Compose 的 clickable 在 3D 中不一定收得到事件,实测点不动)
                                val hitPanel = intro.isHudTarget(info.targetedEntity)
                                // 通道二:纯几何判定(面板没有碰撞体时射线会打空,position3D 不可靠)
                                val p = info.position3D
                                val hitGeo = intro.isConfirmButtonPoint(p.x, p.y, p.z)
                                // 通道三:兜底 —— 落在面板范围内也算。
                                // 模拟器/真机上射线经常打空,不能让用户卡死在确认页。
                                val hitAny = intro.isAnyHudPoint(p.x, p.y, p.z)
                                // 通道四:纯 2D 屏幕坐标兜底。
                                // 模拟器打空时 position3D 会返回几千米外的值(实测 x=1225,y=-3028),
                                // 完全不可靠;但 info.x/info.y 是屏幕坐标,始终有效。
                                // 只要点在屏幕下半部中央区域,就认为是想点「进入空间」。
                                val hit2D = intro.isConfirmButtonScreenPoint(info.x, info.y)
                                android.util.Log.i(
                                    "liuguang",
                                    "intro confirm probe panel=$hitPanel geo=$hitGeo any=$hitAny " +
                                        "2d=$hit2D screen=(${info.x},${info.y}) target=${info.targetedEntity} " +
                                        "p3d=(${p.x},${p.y},${p.z})",
                                )
                                if (hitPanel || hitGeo || hitAny || hit2D) {
                                    android.util.Log.i("liuguang", "intro confirm ACCEPTED")
                                    // 关键:这里要和按钮的 onClick 走同一套分支。
                                    // 之前无脑调 intro.confirm(),导致未登录时直接收掉开场、
                                    // 但不弹登录窗口 —— 用户看到的就是"点了登录没反应"。
                                    if (AuthState.currentUser.value != null) {
                                        intro.confirm()
                                    } else if (IntroControl.loginInstead != null) {
                                        IntroControl.loginInstead?.invoke()
                                    } else {
                                        intro.confirm()
                                    }
                                }
                            }
                        }
                        return@detectSpatialPointerEvent false
                    }
                    for (info in infos) {
                        if (info.isDownEvent()) {
                            pressTarget = info.targetedEntity
                            pressTime = info.uptimeMillis
                            pressX = info.x
                            pressY = info.y
                        } else if (info.isUpEvent()) {
                            val target = pressTarget
                            pressTarget = null
                            val held = info.uptimeMillis - pressTime
                            // 用指针屏幕坐标判断位移(照片 LookAt 旋转会漂移 3D 命中点,用 2D 坐标更稳)
                            val dx = info.x - pressX
                            val dy = info.y - pressY
                            val dist2 = dx * dx + dy * dy

                            // ══════════════════════════════════════════════════════
                            // 手势宽容度(2026-12-13 用户反馈「有些选项有点不灵敏」)
                            //
                            // 真机上的实际情况:戴着头盔用手柄/手势时,即使想"按住不动",
                            // 指针也会有明显抖动 —— 手抖 + 头部微动会让屏幕坐标漂 50~150px。
                            // 之前 90px 的阈值意味着:"想长按,但手抖了一点" → 被判成拖动 →
                            // 长按永远不触发;而拖动又因为位移太小而没效果 → **两边都不响应**。
                            //
                            // 现在的分级(不是单一阈值):
                            //   · 位移 < 160px 且 时长 ≥ 500ms  → 算长按(宽容,能容忍手抖)
                            //   · 位移 ≥ 220px                  → 才算拖动
                            //   · 中间 160~220px                → **两者都算**,按上下文取更合理的一个
                            //     (有目标就拖动,没目标(空白)就长按唤出面板)
                            //
                            // 这样「按住想长按」不会被误判成拖动,而真的拖也不会误触发长按。
                            // ══════════════════════════════════════════════════════
                            val steadyEnough = dist2 < 160f * 160f
                            val reallyDragging = dist2 >= 220f * 220f
                            val longEnough = held >= 500L
                            val isLong = longEnough && !reallyDragging
                            val moved = reallyDragging
                            // ⚠️ 打印 target 的**实体名**而不只是对象(2026-12-13)。
                            //    排查「视频关闭按钮点不动」时,只有对象引用根本看不出
                            //    射线到底命中了什么 —— 是关闭按钮、视频面板、还是背景平面?
                            //    加上名字后,日志形如:
                            //      target=video_close_vid_test_01   → 命中按钮,逻辑应该生效
                            //      target=video_panel               → 命中了面板,会走播放/暂停
                            //      target=background_hitplane       → 打到空白,什么都不做
                            val targetName = target?.let { runCatching { it.getName() }.getOrNull() }
                            android.util.Log.i(
                                "liuguang",
                                "pointer up: held=${held}ms dist=${kotlin.math.sqrt(dist2).toInt()}px " +
                                    "steady=$steadyEnough dragging=$reallyDragging " +
                                    "isLong=$isLong moved=$moved " +
                                    "target=[${targetName ?: (if (target == null) "null" else "?")}] " +
                                    "isCloseBtn=${target != null && scene.isVideoCloseButton(target)} " +
                                    "isVideoPanel=${target != null && scene.isVideoPanel(target)} " +
                                    "isCtrlBox=${target != null && scene.isVideoControlPanel(target)}",
                            )
                            // "空白"有两种情况:
                            // 1) target == null —— 射线完全没命中任何实体(极少,因为现在有背景碰撞平面兜底)
                            // 2) 命中了背景碰撞平面 —— 这是"点空白处"的正常路径
                            val isBlank = target == null || scene.isBackground(target)
                            if (isBlank) {
                                // ---- 长按空白处:唤出 3D 快捷球(新建 / 设置 / 我的)----
                                //
                                // 为什么是 3D 实体而不是窗口:
                                // WindowContainer 宽度有系统硬下限(640px),做成工具条必然又宽又笨;
                                // 3D 实体尺寸完全自由,点击也可靠(和光团同一套机制)。
                                if (isLong) {
                                    android.util.Log.i("liuguang", "long-press blank -> open dock_window")
                                    DockControl.debugShow?.invoke()
                                }
                            } else {
                                when {
                                    scene.isSceneModel(target) -> {
                                        scene.closeSceneModel()
                                    }
                                    // ⚠️ 关闭按钮必须排在 isVideoPanel 之前判断。
                                    //    因为它是视频面板的**子实体**,两者都命中时
                                    //    要让"更具体的按钮"优先,否则点关闭会被当成"点视频=暂停"。
                                    scene.isVideoCloseButton(target) -> {
                                        android.util.Log.i(
                                            "liuguang",
                                            "hit video close button, moved=$moved",
                                        )
                                        if (!moved) {
                                            val mid = scene.videoCloseOwnerId(target)
                                            if (mid != null) scene.closeVideoById(mid)
                                        }
                                    }
                                    // 视频控制条的点击接收器(贴片本身收不到点击)
                                    // 必须排在 isVideoPanel 之前:接收盒是独立实体,
                                    // 但它落在视频面板的视觉范围内,两者可能都命中。
                                    scene.isVideoControlPanel(target) -> {
                                        if (!moved) {
                                            val mid = scene.videoControlOwnerOf(target)
                                            if (mid != null) {
                                                scene.toggleVideoPlayById(mid)
                                                android.util.Log.i(
                                                    "liuguang",
                                                    "hit video control box -> toggle $mid",
                                                )
                                            }
                                        }
                                    }
                                    scene.isVideoPanel(target) -> {
                                        // 点视频面板 → 播放/暂停切换(只影响这一个视频)
                                        if (!moved) {
                                            val mid = scene.videoPanelOwnerId(target)
                                            if (mid != null) scene.toggleVideoPlayById(mid)
                                        }
                                    }
                                    scene.isPhotoPanel(target) -> {
                                        if (isLong) {
                                            // 长按照片 → 弹光团菜单
                                            val mid = scene.photoOwnerId(target)
                                            if (mid != null) {
                                                MenuState.targetId.value = mid
                                                MenuState.deleteRequested.value = false
                                                navigator.openWindowContainer("menu_window")
                                            }
                                        } else if (!moved) {
                                            // 短按照片 → 切换该光团内容(照片/视频/3D 显示或隐藏)
                                            val mid = scene.photoOwnerId(target)
                                            if (mid != null) {
                                                scene.toggleContentById(mid)
                                            }
                                        }
                                    }
                                    else -> {
                                        if (isLong) {
                                            val mid = scene.memoryIdOf(target)
                                            if (mid != null) {
                                                MenuState.targetId.value = mid
                                                MenuState.deleteRequested.value = false
                                                navigator.openWindowContainer("menu_window")
                                            }
                                        } else if (!moved) {
                                            // 短按(没拖动)→ 有文字开文字窗口,有音频开音频窗口(两个独立);纯照片/3D 只切换内容
                                            //
                                            // ⚠️ 条件必须包含 quote(2026-12-12 修复的真实 bug):
                                            //   原来只判 `title.isNotEmpty() || audio != null`。
                                            //   但新建光团时**标题不是必填** —— 用户完全可以只填
                                            //   「内容」不填「标题」,这是产品设计允许的
                                            //   (createMemory 的判断也是"标题/内容/名字/素材任一非空"即可)。
                                            //
                                            //   结果:一个只有内容、没有标题、没有音频的光团,
                                            //   点它不进 else 分支 → 只 toggleContent(点亮+显示素材),
                                            //   **一个窗口都不开**。用户看到"光团亮了但什么都没弹出来",
                                            //   以为"新建失败了"。
                                            //   云端实测就有这种数据:test 的 u77158
                                            //   title="" name="" quote="11122132" —— 正是这个 bug 的产物。
                                            //
                                            //   修法:判空改成"有任何一个能显示的文字"。
                                            val mem = scene.memoryOf(target)
                                            val hasText = mem != null &&
                                                (mem.title.isNotEmpty() ||
                                                    mem.quote.isNotEmpty() ||
                                                    mem.audio != null)
                                            if (mem != null && hasText) {
                                                scene.toggleMemory(target) { memory, index, open ->
                                                    val winId = "memory_window_$index"
                                                    val audioWinId = "audio_window_$index"
                                                    if (open) {
                                                        // 有文字 → 开文字窗口;有音频 → 开音频窗口(错开时间让系统自动排布)
                                                        //
                                                        // ⚠️ 同样要判 quote:只有内容没有标题时也必须开文字窗口,
                                                        //    否则内容永远看不到。
                                                        val hasTextContent = memory.title.isNotEmpty() ||
                                                            memory.quote.isNotEmpty()
                                                        if (hasTextContent) {
                                                            navigator.openWindowContainer(winId)
                                                            // 有音频再叠开音频窗口,系统会自动错开位置避免重叠
                                                            if (memory.audio != null) {
                                                                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                                                                    navigator.openWindowContainer(audioWinId)
                                                                }, 120L)
                                                            }
                                                        } else if (memory.audio != null) {
                                                            navigator.openWindowContainer(audioWinId)
                                                        }
                                                    } else {
                                                        // 关闭时也要走场景,让照片/视频/3D/音频一起关掉,
                                                        // 否则窗口关了内容还挂在场景里,下次要点两次才能重开
                                                        scene.closeContentById(memory.id)
                                                        navigator.closeWindowContainer(winId)
                                                        navigator.closeWindowContainer(audioWinId)
                                                    }
                                                }
                                            } else {
                                                scene.toggleContent(target)
                                            }
                                        }
                                        // 拖动时 moved=true,这里不做点击/长按处理
                                    }
                                }
                            }
                        }
                    }
                    false
                }
            }
            .pointerInput(modelEntity) {
                val model = modelEntity ?: return@pointerInput
                detectSpatialDragGesture(context, targetedToEntity = TargetEntity.hit(model)) { value ->
                    if (IntroState.active.value) return@detectSpatialDragGesture
                    scene.moveModel(value.dragAmount.x, value.dragAmount.y, value.dragAmount.z)
                }
            }
            .pointerInput(Unit) {
                // 拖动:光团/照片/视频
                //
                // ⚠️ 目标必须**限定到可拖动的实体**(2026-12-13 修 手势点击失效):
                //   原来用 TargetEntity.any(),拖动手势在"识别阶段"就会
                //   消费掉所有按下事件 —— detectSpatialPointerEvent 收不到
                //   完整的 down/up 序列,于是**手指点击全都失效**
                //   (和之前 transform gesture 完全同一个坑)。
                //
                //   现在只对这三类实体参与识别:
                //     光团 / 照片面板 / 视频面板
                //   点空白、点工具球、点窗口都不再被拖动手势拦截。
                detectSpatialDragGesture(
                    context,
                    targetedToEntity = TargetEntity.any { e ->
                        scene.isCluster(e) || scene.isPhotoPanel(e) || scene.isVideoPanel(e)
                    },
                ) { value ->
                    if (IntroState.active.value) return@detectSpatialDragGesture
                    val target = value.targetEntity ?: return@detectSpatialDragGesture
                    when {
                        scene.isVideoPanel(target) -> scene.moveVideo(target, value.dragAmount.x, value.dragAmount.y, value.dragAmount.z)
                        scene.isPhotoPanel(target) -> scene.movePhoto(target, value.dragAmount.x, value.dragAmount.y, value.dragAmount.z)
                        scene.isCluster(target) -> {
                            scene.moveCluster(target, value.dragAmount.x, value.dragAmount.y, value.dragAmount.z)
                            // ★ 拖动光团后把新坐标记下来(否则重启后回到原处)。
                            scene.markClusterMoved(target)
                        }
                    }
                }
            }
            .pointerInput(modelEntity) {
                val model = modelEntity ?: return@pointerInput
                detectSpatialScaleGesture(context, targetedToEntity = TargetEntity.hit(model)) { value ->
                    if (IntroState.active.value) return@detectSpatialScaleGesture
                    scene.scaleModel(value.scaleValue)
                }
            }
            .pointerInput(Unit) {
                // 捏合缩放照片/视频
                //
                // ⚠️ 同样限定目标(2026-12-13):只用 any() 会抢走点击事件。
                //    只有照片/视频面板参与缩放手势识别。
                detectSpatialScaleGesture(
                    context,
                    targetedToEntity = TargetEntity.any { e ->
                        scene.isPhotoPanel(e) || scene.isVideoPanel(e)
                    },
                ) { value ->
                    if (IntroState.active.value) return@detectSpatialScaleGesture
                    val target = value.targetEntity
                    if (target != null) {
                        when {
                            scene.isVideoPanel(target) -> scene.scaleVideo(target, value.scaleValue)
                            scene.isPhotoPanel(target) -> scene.scalePhoto(target, value.scaleValue)
                        }
                    }
                }
            }
            // ══════════════════════════════════════════════════════════════
            // 空间模型手势变换:平移 + 旋转 + 缩放(2026-12-13 重新启用)
            //
            // 用户需求:「我要 3D 模型可以用手势控制」
            //
            // ⚠️ 之前两次禁用/失效的原因(务必理解,别再踩):
            //   1) 第一次用 TargetEntity.any() → 抢走所有事件,长按失效
            //   2) 第二次改成 any{ isMeshEntity(it) } → 仍失效,
            //      因为当时 isMeshEntity 判断的是 meshRoot,
            //      而 meshRoot 根本没有 TransformComponent,
            //      更关键的是 isMeshEntity 恒返回 false 的情况很多 ——
            //      目标条件几乎从不成立,手势块形同虚设还占着事件流。
            //
            //   现在:
            //     · isMeshEntity 正确指向 room_model_root(有 Transform)
            //     · 目标条件精确:只有命中房间模型时才参与识别
            //     · 其它区域(光团/照片/空白/窗口)完全不受影响
            // ══════════════════════════════════════════════════════════════
            .pointerInput(Unit) {
                detectSpatialTransformGesture(
                    context,
                    targetedToEntity = TargetEntity.any { SpatialMeshManager.isMeshEntity(it) },
                ) { value ->
                    if (IntroState.active.value) return@detectSpatialTransformGesture
                    // 平移
                    SpatialMeshManager.translateMesh(
                        value.dragAmount.x, value.dragAmount.y, value.dragAmount.z,
                    )
                    // 缩放
                    if (value.scaleValue != 1f) {
                        SpatialMeshManager.scaleMesh(value.scaleValue)
                    }
                    // 旋转(取 Y 轴分量)
                    val euler = value.rotation.toQuaternion().toEulerAngles()
                    if (euler.yaw != 0f) {
                        SpatialMeshManager.rotateMesh(euler.yaw)
                    }
                }
            },
        attachments = {
            // 每个光团一个名字牌,优先显示命名(name),否则标题(title)
            MemoryListState.memories.forEachIndexed { i, m ->
                AttachmentPanel("label_$i") {
                    MemoryLabel(
                        text = when {
                            m.name.isNotEmpty() -> m.name
                            m.title.isNotEmpty() -> m.title
                            else -> m.quote
                        },
                    )
                }
            }
            // 视频控制条:每个光团一条(用户要求「每个视频都有独立的控制条」)。
            //
            // ⚠️ 为什么按索引预声明多条,而不是共用一条:
            //    AttachmentPanel 一旦被 addChild 到某个视频面板下,
            //    再 addChild 到另一个面板时会被"搬走"(同一个实体只能有一个父节点)。
            //    所以"共用一条"在物理上不可能支持多视频共存。
            //
            //    这里按光团索引预声明,和 memory_window_$i / label_$i 是同一套做法:
            //    窗口/贴片数量在编译期确定,内容是运行期按索引取。
            MemoryListState.memories.forEachIndexed { i, _ ->
                AttachmentPanel("video_control_$i") {
                    // 按索引取当前对应的光团 id;光团被删/重排时也能对上
                    val memId = MemoryListState.memories.getOrNull(i)?.id
                    if (memId != null) {
                        VideoControlPanel(memId)
                    }
                }
            }
            // 注:视频右上角的关闭按钮不再用贴片实现 ——
            // 贴片在这个位置怎么挂都渲染不出来(踩了 3 轮,详见 attachVideoCloseButton 的注释),
            // 现在完全用 3D 几何体拼(深色扁球 + 两根白条),不依赖贴片。
            // 开场 HUD(WRAP_CONTENT 让面板按内容真实尺寸展开;显式 CENTER 对齐,否则默认锚在角落)
            AttachmentPanel(
                "intro_hud",
                alignment = com.pico.spatial.core.ecs.AttachmentPanelComponent.Alignment.CENTER,
            ) {
                IntroHud()
            }
            // 注意:原来这里有个 "spatial_dock" AttachmentPanel,
            // 因为贴片面板里的 Compose 控件收不到点击,已改为 WindowContainer("dock_window"),
            // 声明在 Main.kt 里。
        },
    ) { content, attachments ->
        // ⚠️ 顺序很重要:attachmentsProvider 必须在 scene.bind() **之前**赋值。
        //    bind() 里会立刻挂载所有光团的素材(照片/视频/音频),
        //    而视频右上角的关闭按钮需要 provider 去取 "vclose_N" 贴片。
        //    原来 provider 在 bind() 之后才赋值,导致 bind 期间 provider 是 null,
        //    关闭按钮的贴片取不到 —— 实测按钮完全不显示。
        scene.attachmentsProvider = { id -> attachments.entity(id) }
        scene.bind { e -> content.addEntity(e); Unit }
        // ══════════════════════════════════════════════════════════════
        // ⚠️ 这两个 forEach 必须移到**组合之后**执行(2026-12-13 修复崩溃)
        //
        // 崩溃:
        //   IllegalStateException: Unsupported concurrent change during composition.
        //
        // 原因:这个 content 块是在**组合期间**执行的。
        //   而下面两件事都会写入 Compose 可观察状态或场景结构:
        //     · scene.attachLabel()          → 改 Entity 父子关系
        //     · scene.registerVideoControlPanel() → 写 videoControlPanels(Map)
        //   如果这时 MemoryListState.memories(mutableStateListOf)刚好正在被
        //   别的路径修改(比如登录后的 reloadMemoriesForUser),
        //   Compose 就会检测到"组合过程中状态被改"并直接抛异常。
        //
        //   这个崩溃的表现非常迷惑:App 会**在拉到云端光团的瞬间闪退**,
        //   用户看到的是"光团没显示/按钮点不动",完全联想不到是崩溃。
        //
        // 修法:用 Handler.post 推到当前帧的组合提交之后再做。
        //   那时组合已结束,改 state 是安全的,会触发一次正常重组。
        // ══════════════════════════════════════════════════════════════
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            // 每个光团的标签,挂在光团上
            MemoryListState.memories.forEachIndexed { i, _ ->
                scene.attachmentsProvider?.invoke("label_$i")?.let { panel ->
                    scene.attachLabel(i, panel)
                }
            }
            // 视频控制条:按索引收集成一个"光团 id → 控制条实体"的映射
            MemoryListState.memories.forEachIndexed { i, m ->
                scene.attachmentsProvider?.invoke("video_control_$i")?.let { panel ->
                    scene.registerVideoControlPanel(m.id, panel)
                    panel.enabled = false
                }
            }
        }
        // 竖向快捷面板已改为 WindowContainer(dock_window),这里不再挂贴片实体
        // 开场:HUD 面板 + 3D 特效 + 光团飞入
        intro.attach(
            add = { e -> content.addEntity(e); Unit },
            scene = scene,
            hudPanel = attachments.entity("intro_hud"),
            hmdProvider = hmdProvider,
        )
    }
}

/**
 * 视频播放控制条。
 *
 * 布局参照官方 SpatialVideo 示例的 `PlaybackToolbar`:
 *   播放/暂停 · 当前时间 · 进度条 · 总时长 · 音量
 * 全部排成一行,而不是竖排 —— 横排更紧凑,不遮挡视频画面,
 * 而且符合"播放器控件条"的通用心智模型(和手机/网页视频一致)。
 *
 * 交互细节(也从官方学的):
 * - 拖动进度条时只更新 UI 预览(isSeeking),**松手才真正 seek**,
 *   避免拖动过程中频繁 seek 造成的卡顿和进度回跳。
 * - 时长未就绪时(durMs<=0)不显示进度条,避免出现 0..0 的无效控件。
 */
// 注:曾有一个 VideoCloseGlyph() 贴片用来画视频关闭按钮的 ✕,
// 但贴片挂到视频面板下后完全不渲染(踩了 3 轮),已改为纯 3D 几何体实现,
// 见 LightClusterScene.attachVideoCloseButton()。
/**
 * 视频播放控制条。
 *
 * ⚠️ 必须带 memoryId(2026-12-11 改):
 *    用户要求「每个视频都有独立的控制条,允许几个视频共存」。
 *    原来是全局单例状态,只能控制"当前那一个视频";
 *    现在每个视频面板下挂自己的一条控制条,各自读自己那份 [VideoPlaybackState]。
 *
 * 视觉部分一行没改 —— 宽度、颜色、圆角、按钮尺寸、字色全部保持原样。
 */
@Composable
fun VideoControlPanel(memoryId: String) {
    val state = VideoState.of(memoryId)
    val playing = state.playing.value
    val vol = state.volume.value
    val durMs = state.durationMs.value
    val posMs = state.positionMs.value

    Row(
        modifier = Modifier
            .width(1000.dp)
            .height(96.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xE61A1E26))
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // ---- 播放 / 暂停 ----
        Button(
            onClick = { state.playing.value = !state.playing.value },
            modifier = Modifier.width(96.dp).height(48.dp),
        ) {
            Text(text = if (playing) "暂停" else "播放", fontSize = 16.sp, color = Color.White)
        }

        Spacer(modifier = Modifier.width(16.dp))

        // ---- 当前时间 ----
        Text(
            text = formatTime(posMs),
            fontSize = 15.sp,
            color = Color.White.copy(alpha = 0.92f),
        )

        Spacer(modifier = Modifier.width(12.dp))

        // ---- 进度条 ----
        if (durMs > 0) {
            Slider(
                value = (posMs.toFloat() / 1000f).coerceIn(0f, durMs.toFloat() / 1000f),
                onValueChange = { sec ->
                    // 拖动中:只改 UI 预览,并标记正在拖动
                    state.isSeeking.value = true
                    state.positionMs.value = (sec * 1000f).toLong()
                },
                onValueChangeFinished = {
                    // 松手才真正 seek
                    state.seekTargetMs.value = state.positionMs.value
                },
                modifier = Modifier.weight(1f),
                valueRange = 0f..(durMs.toFloat() / 1000f),
            )
        } else {
            // 时长未就绪:占位,保持布局稳定
            Spacer(modifier = Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.width(12.dp))

        // ---- 总时长 ----
        Text(
            text = formatTime(durMs),
            fontSize = 15.sp,
            color = Color.White.copy(alpha = 0.92f),
        )

        Spacer(modifier = Modifier.width(16.dp))

        // ---- 音量 ----
        Text(text = "音量", fontSize = 14.sp, color = Color.White.copy(alpha = 0.85f))
        Spacer(modifier = Modifier.width(8.dp))
        Slider(
            value = vol,
            onValueChange = { v -> state.volume.value = v },
            modifier = Modifier.width(150.dp),
            valueRange = 0f..1f,
        )
    }
}

// ---------------------------------------------------------------------------
/**
 * 竖向快捷面板内容(新建 / 设置 / 我的)。
 *
 * ⚠️ 架构演进(2026-12-09,三条硬事实都实测过):
 * 1. 最早是 `AttachmentPanel`(3D 贴片面板)—— **Compose 控件收不到点击**
 *    (ViewRootImpl 日志一直 `entityUUID=0, hitHoverNodeIds=[]`),
 *    手势冲突修复、去掉 graphicsLayer、拖动把手、场景层几何判定、屏幕兜底全部无效。
 * 2. 改为 `WindowContainer` 后点击正常,但**宽度有系统硬下限 640px**
 *    (屏宽 2560 的 1/4),windowConstraints 和 resizeCurrentWindowContainer
 *    都改不动 —— 做成工具条必然又宽又笨。
 * 3. 最终解法:窗口设 `enableMaterialBackground = false` 关掉自带磨砂底板,
 *    内容自己画一条 **136dp(≈285px)的窄胶囊** —— 视觉窄了、点击也有效。
 *
 * 视觉:半透明白磨砂渐变 + 渐变白描边 + 纯白图标。
 *   (白色图标在**不透明**白底上会完全看不见,所以胶囊必须半透明)
 */
@Composable
fun SpatialDockContent(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current

    // 宽度:请求 420px。系统有硬下限,实测最终给 640px —— 这已经是能做到的最窄。
    // 高度给到 1240px,让整体比例是竖长条而不是方块。
    LaunchedEffect(Unit) {
        val ok = runCatching {
            com.pico.spatial.ui.platform.resize.SpatialContainerUtils
                .resizeCurrentWindowContainer(ctx, 420, 1240)
        }.getOrElse { false }
        android.util.Log.i("liuguang", "dock resize -> $ok")
    }

    // 磨砂底由窗口级的 backgroundMaterial(Material.Thick)提供,
    // 这里只负责把三个按钮均匀铺满窗口 —— **不再自绘背景**,
    // 否则会和窗口磨砂叠成两层,看起来又假又死白。
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                // ★ 宽度压到 148dp ≈ 310px(窗口实际 640px 的 48%)
                .width(148.dp)
                .height(1180.dp)
                .clip(RoundedCornerShape(74.dp))
                // 真磨砂玻璃:由系统做实时模糊。
                //
                // 📊 实测结论(2026-12-10):磨砂**不是**帧率瓶颈。
                //    关掉磨砂后 FPS 依然 25-28(和开着时一样),
                //    说明瓶颈是模拟器本身的软件渲染(skiavk + ranchu 虚拟 GPU):
                //    PxrMetric 显示 FrmCpu 仅 4.76ms、FrmGpu 1.31ms,
                //    但 FrmTime 高达 38.10ms —— 其余 32ms 全耗在模拟器渲染管线里。
                //    真机(PICO Space Pro)有真实 GPU,这类场景能跑 72-90 FPS。
                //    所以保留磨砂,不必为模拟器的数字牺牲质感。
                .backgroundMaterial(enable = true, style = Material.Regular),
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // ---- 新建 ----
            DockItem(label = "新建", onClick = { DockControl.debugCreate?.invoke() }) {
                Box(modifier = Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                    // 光晕
                    Box(
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(22.dp))
                            .background(
                                Brush.radialGradient(
                                    listOf(Color(0x1FFFFFFF), Color(0x00FFFFFF))
                                )
                            ),
                    )
                    // 加号:深青灰,在白色磨砂上清晰
                    Box(
                        modifier = Modifier.size(2.5.dp, 22.dp)
                            .clip(RoundedCornerShape(2.dp)).background(authInk)
                    )
                    Box(
                        modifier = Modifier.size(22.dp, 2.5.dp)
                            .clip(RoundedCornerShape(2.dp)).background(authInk)
                    )
                }
            }

            DockDivider()

            // ---- 记录空间(空间重建)----
            //
            // 用户需求:「记录空间要和我的、新建是同一个窗口(工具球)」。
            // 图标:一个带"扫描环"的立方体 —— 表示"把空间扫下来存住"。
            //
            // ⚠️ 2026-12-17:空间记录功能已关闭(见 SpatialRecordPolicy)。
            //   入口保留,但点了只出现说明(需要原始传感器流或官方重建服务 · 敬请期待),
            //   不再申请权限、不再启动扫描。
            DockItem(
                label = "记录空间",
                subLabel = SpatialRecordPolicy.COMING_SOON,
                onClick = { DockControl.debugRecordSpace?.invoke() },
            ) {
                Box(modifier = Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(22.dp))
                            .background(
                                Brush.radialGradient(
                                    listOf(Color(0x1FFFFFFF), Color(0x00FFFFFF))
                                )
                            ),
                    )
                    // 立方体 + 外圈扫描环,表达"空间重建"
                    Box(
                        modifier = Modifier.size(22.dp).clip(RoundedCornerShape(5.dp))
                            .border(1.5.dp, authInk, RoundedCornerShape(5.dp))
                    )
                    Box(
                        modifier = Modifier.size(30.dp).clip(RoundedCornerShape(15.dp))
                            .border(1.dp, authInk.copy(alpha = 0.5f), RoundedCornerShape(15.dp))
                    )
                }
            }

            DockDivider()

            // ---- 设置 ----
            DockItem(label = "设置", onClick = { DockControl.debugSettings?.invoke() }) {
                Box(modifier = Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(22.dp))
                            .background(
                                Brush.radialGradient(
                                    listOf(Color(0x1AFFFFFF), Color(0x00FFFFFF))
                                )
                            ),
                    )
                    // 齿轮:细外圈 + 中心点
                    Box(
                        modifier = Modifier.size(22.dp).clip(RoundedCornerShape(11.dp))
                            .border(1.5.dp, authInk, RoundedCornerShape(11.dp))
                    )
                    Box(
                        modifier = Modifier.size(6.dp)
                            .clip(RoundedCornerShape(3.dp)).background(authInk)
                    )
                }
            }

            DockDivider()

            // ---- 我的 ----
            DockItem(label = "我的", onClick = { DockControl.debugProfile?.invoke() }) {
                Box(modifier = Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(22.dp))
                            .background(
                                Brush.radialGradient(
                                    listOf(Color(0x1AFFFFFF), Color(0x00FFFFFF))
                                )
                            ),
                    )
                    // 人形:头 + 肩(offset 摆位,align+padding 会压扁)
                    Box(
                        modifier = Modifier.offset(y = (-6).dp).size(11.dp)
                            .clip(RoundedCornerShape(6.dp)).background(authInk)
                    )
                    Box(
                        modifier = Modifier.offset(y = 7.dp).width(21.dp).height(10.dp)
                            .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
                            .background(authInk)
                    )
                }
            }
            }
        }
}

/**
 * 工具条图标与文字颜色:中性中灰。
 *
 * ⚠️ 为什么不能用纯白(用户反馈"图标有点看不清"):
 *   磨砂玻璃底是乳白/浅灰(明度 ~92%),纯白图标明度 100%,
 *   两者只差 8% —— 在真实环境光照下几乎糊成一片。
 *
 * 现在用 #6E7A80(明度约 48%),和乳白底拉开 44% 的明度差,
 * 在任何环境光下都清晰。
 *
 * 色相严格中性:R=110, G=122, B=128,三通道差仅 18,是中性灰 ——
 * **不会泛绿**(之前 #1E6E8C 就是因为 G 明显偏高才发绿,用户指出过)。
 * 也不黑(明度 48% 是中等灰,不是黑)、不刺眼。
 */
private val authInk = Color(0xFF6E7A80)

/** 图标背后的柔光:比底色稍亮一点点,让图标有"浮起来"的层次 */
private val iconHalo = Color(0x33FFFFFF)

/** 工具条里的水平渐隐分隔线(白色低透明度,磨砂白底上很淡) */
@Composable
private fun DockDivider() {
    Box(
        modifier = Modifier
            .width(72.dp)
            .height(1.dp)
            .background(
                brush = Brush.horizontalGradient(
                    listOf(Color.Transparent, Color(0x4DFFFFFF), Color.Transparent)
                )
            ),
    )
}

/**
 * 工具条里的一项:图标在上、文字在下,整块可点,带按压反馈。
 *
 * ⚠️ 关键:只能有一个手势检测器。
 * 之前同时用了 `pointerInput { detectTapGestures }`(做按压反馈)
 * 和 `clickable`(做点击),两者会抢同一个点击事件 ——
 * detectTapGestures 先消费掉手势,clickable 就永远收不到 onClick,
 * 表现为"按钮怎么点都没反应"。
 *
 * 现在只用 clickable 的 interactionSource 做按压反馈,不再自己拦手势。
 *
 * 按压时:背景浮出淡白柔光 + 轻微放大。
 */
@Composable
private fun DockItem(
    label: String,
    // 第二行小字(仅「记录空间」等停止使用的入口用来显示「敬请期待」)
    subLabel: String? = null,
    // 中灰文字/图标:和乳白磨砂底拉开明度差(纯白会看不清,用户反馈过)
    accent: Color = authInk,
    glow: Color = Color(0x261E6E8C),
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // 按压时轻微放大,做"按下去有反应"的手感
    val scale by animateFloatAsState(
        targetValue = if (pressed) 1.08f else 1f,
        animationSpec = tween(durationMillis = 90),
        label = "dock_item_scale",
    )

    Column(
        modifier = Modifier
            .width(104.dp)
            .height(112.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(30.dp))
            .background(if (pressed) glow else Color.Transparent)
            // 系统级空间悬停效果(参照官方 SpatialUI 示例):
            // 高亮由 PICO OS 在**客户端进程之外**完成,不占应用渲染开销。
            .spatialHoverEffect()
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        icon()
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = label,
            fontSize = 16.sp,
            color = accent,
        )
        if (subLabel != null) {
            Text(
                text = subLabel,
                fontSize = 11.sp,
                color = accent.copy(alpha = 0.78f),
            )
        }
    }
}

/**
 * 窗口内文字色:深蓝灰。
 *
 * ⚠️ 这个坑踩过三次(工具条图标、我的页面、新建/修改表单、光团内容窗口)。
 *   这些窗口都是**乳白磨砂玻璃底**(明度约 92%),
 *   白字(明度 100%)只差 8%,肉眼几乎看不见。
 *
 *   前几次只修了局部,现在统一成常量:
 *   凡是 backgroundMaterial 浅底上的文字/图标,一律用这一组。
 */
private val formInk = Color(0xFF1F2A33)
private val formInkDim = Color(0x991F2A33)
private val formInkFaint = Color(0x661F2A33)

@Composable
fun MemoryWindowContent(memory: Memory) {
    val navigator = LocalSpatialNavigator.current
    // 用户点系统标题栏 ✕ 关掉窗口时,让场景里的照片/视频/3D 一起关掉,
    // 否则窗口关了但内容还在场景里,下次点光团会被判成"已打开"而要连点两次。
    val containerState = LocalSpatialContainerStateManager.current
    val onstage by containerState.isOnstage
    var everOnstage by remember { mutableStateOf(false) }
    LaunchedEffect(onstage) {
        if (onstage) {
            everOnstage = true
        } else if (everOnstage) {
            // 曾经上过舞台又离场 = 被用户关掉了
            MemoryState.followClose?.invoke(memory.id)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // ⚠️ 必须可滚动:标题 44sp + 时间 28sp + 引言 24sp + 来源标,
            //    光团标题/内容一长就会超出窗口(最大 420dp),
            //    超出部分被裁掉 —— 用户会以为"内容丢了"。
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 40.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        // 顶部:标题(若有)+ 自定义关闭按钮
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (memory.title.isNotEmpty()) {
                // ⚠️ 深色文字:窗口是乳白磨砂底,白字会糊掉(和表单同一问题)
                Text(text = memory.title, fontSize = 44.sp, color = formInk)
            } else {
                // 标题不是必填。标题为空时给一个兜底标题,而不是让这一行
                // 只剩一个 ✕ 按钮悬在右上角 —— 那样看起来像窗口没加载出来。
                Text(text = "留光", fontSize = 44.sp, color = formInkFaint)
            }
            Button(
                onClick = { navigator.closeWindowContainer() },
            ) {
                // 按钮内白字正确(Button 自带深色底)
                Text(text = "✕", fontSize = 26.sp, color = Color.White)
            }
        }
        // ---- 主人 + 时间(同一行)----
        //
        // 用户要求:「在光团内可以看见光团的主人在时间旁边,
        //            并且点击可以去看光团主人的主页」。
        //
        // 排版理由:把「谁」和「什么时候」放在同一行,
        //   读起来就是 "cs · 今天 20:31" 一句完整的交代,
        //   下面才是他说的内容 —— 和人读一条记忆的自然顺序一致。
        //   如果主人单独占一行,视觉上会和下面的内容混在一起,
        //   反而看不出"这是别人留下的还是我自己的"。
        val timeText = memory.displayTime()
        val ownerName = memory.ownerName()
        if (timeText.isNotEmpty() || ownerName != null) {
            Spacer(modifier = Modifier.height(22.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // 主人胶囊:整颗可点 → 打开主人主页
                if (ownerName != null) {
                    OwnerChip(name = ownerName)
                }
                // 时间:靠右,和主人胶囊在同一行对齐
                if (timeText.isNotEmpty()) {
                    Spacer(modifier = Modifier.weight(1f))
                    Text(text = timeText, fontSize = 24.sp, color = formInkDim)
                }
            }
        }
        if (memory.quote.isNotEmpty()) {
            Spacer(modifier = Modifier.height(22.dp))
            Text(text = memory.quote, fontSize = 24.sp, color = formInkDim)
        }

        // ---- 来源标注 ----
        //
        // ⚠️ 文案必须如实(2026-12-12 改):
        //   地图光团之前标「待开发」,因为那时还没有服务器。
        //   现在云端已经能真的拉到别人公开的光团了,再写"待开发"就是在撒谎,
        //   评委一眼能看出来的低级失分。
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = when (memory.source) {
                SOURCE_MAP -> "Ta 公开的光团"
                else -> "我的光团"
            },
            fontSize = 16.sp,
            color = formInkFaint,
        )

        // ---- 空间记录(2026-12-17 功能已关闭,只保留占位说明)----
        //
        // 原来这里是绑定了 roomMesh 时的「进入空间」按钮;功能关闭后
        // 只展示「需要原始传感器流或官方重建服务 · 敬请期待」,不再加载房间。
        if (memory.roomMesh != null) {
            Spacer(modifier = Modifier.height(18.dp))
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "空间记录 · ${SpatialRecordPolicy.COMING_SOON}",
                    fontSize = 18.sp,
                    color = formInk,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = SpatialRecordPolicy.REASON,
                    fontSize = 14.sp,
                    color = formInkDim,
                )
            }
        }
    }
}

/**
 * 光团主人胶囊 —— 光团内容窗口里、时间旁边的那一颗。
 *
 * ══════════════════════════════════════════════════════════════
 * 用户要求:「在光团内可以看见光团的主人在时间旁边,
 *            并且点击可以去看光团主人的主页」。
 *
 * 为什么做成"胶囊"而不是纯文字:
 *   纯文字看不出可点。胶囊有边、有底、有 › 箭头,
 *   是用户在任何 App 里都见过的"点进去看详情"的视觉语言,
 *   不需要额外贴一行"点这里"的说明。
 *
 * 为什么自己的光团也显示:
 *   一致性。用户看到别人的光团有这个胶囊,自己想找自己的主页时
 *   也会去点它 —— 点进去是自己的主页,文案写"这是你自己",不会困惑。
 *   如果自己的光团不显示,同一个窗口在不同光团下长得不一样,反而是 bug 感。
 * ══════════════════════════════════════════════════════════════
 *
 * @param name 主人用户名
 */
@Composable
private fun OwnerChip(name: String) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            // 浅磨砂底上的"凹陷感":极淡的黑底 + 一圈更淡的描边
            .background(if (pressed) Color(0x1F1F2A33) else Color(0x0F000000))
            .border(
                width = 1.dp,
                color = Color(0x1F1F2A33),
                shape = RoundedCornerShape(20.dp),
            )
            // 系统级空间悬停高亮(参照官方 SpatialUI 示例):
            // 高亮由 PICO OS 在应用进程之外完成,不占应用渲染开销。
            .spatialHoverEffect()
            .clickable(
                interactionSource = interaction,
                indication = null,
            ) {
                // 走 OwnerControl 而不是直接 openWindowContainer:
                // 防重复打开的逻辑集中在 HomeStage(和 dock/settings 同一套)。
                OwnerProfileState.user.value = name
                OwnerControl.open?.invoke(name)
            }
            .padding(start = 10.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // 小头像:比纯文字更容易一眼区分"不同的人"
            OwnerAvatar(name = name, size = 34)
            Spacer(modifier = Modifier.width(9.dp))
            Text(
                text = name,
                fontSize = 20.sp,
                color = formInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.width(8.dp))
            // › 箭头:可点进详情的通用信号
            Text(text = "›", fontSize = 22.sp, color = formInkDim)
        }
    }
}

@Composable
fun AudioWindowContent(memory: Memory) {
    val navigator = LocalSpatialNavigator.current
    // 与文字窗口同样的逻辑:窗口被关掉时,停掉这个光团的音频并复位进度
    val containerState = LocalSpatialContainerStateManager.current
    val onstage by containerState.isOnstage
    var everOnstage by remember { mutableStateOf(false) }
    LaunchedEffect(onstage) {
        if (onstage) {
            everOnstage = true
        } else if (everOnstage) {
            AudioState.controllers[memory.id]?.stop()
            AudioState.playingIds.value = AudioState.playingIds.value - memory.id
            AudioState.positions.remove(memory.id)
            AudioState.durations.remove(memory.id)
            AudioState.setSeeking(memory.id, false)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // 音频窗口内容不高,但也加滚动兜底(进度条 + 音量 + 时间可能叠超)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 40.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        // 顶部:标题 + 关闭按钮
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "音频", fontSize = 36.sp, color = formInk)
            Button(
                onClick = {
                    AudioState.controllers[memory.id]?.stop()
                    AudioState.playingIds.value = AudioState.playingIds.value - memory.id
                    navigator.closeWindowContainer()
                },
            ) {
                Text(text = "✕", fontSize = 26.sp, color = Color.White)
            }
        }
        Spacer(modifier = Modifier.height(24.dp))

        val ctrl = AudioState.controllers[memory.id]
        val playing = AudioState.playingIds.value.contains(memory.id)
        val vol = AudioState.volume.value

        // 轮询更新播放进度(按光团分桶,多个音频窗口同时开也不会串台)
        LaunchedEffect(playing, ctrl) {
            while (playing) {
                ctrl?.let { c ->
                    if (!AudioState.isSeeking(memory.id)) {
                        AudioState.positions[memory.id] = c.getCurrentPosition()
                        AudioState.durations[memory.id] = c.getDuration()
                    }
                }
                delay(500L)
            }
        }

        Button(
            onClick = {
                if (ctrl != null) {
                    if (playing) {
                        ctrl.pause()
                        AudioState.playingIds.value = AudioState.playingIds.value - memory.id
                    } else {
                        ctrl.resume()
                        if (!ctrl.isPlaying()) ctrl.play()
                        AudioState.playingIds.value = AudioState.playingIds.value + memory.id
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = if (playing) "暂停" else "播放", fontSize = 22.sp, color = Color.White)
        }

        // 进度条(拖动预览,松手才 seek)
        Spacer(modifier = Modifier.height(14.dp))
        val durMs = AudioState.durationOf(memory.id)
        val posMs = AudioState.positionOf(memory.id)
        if (durMs > 0) {
            Slider(
                value = (posMs.toFloat() / 1000f).coerceIn(0f, durMs.toFloat() / 1000f),
                onValueChange = { sec ->
                    AudioState.setSeeking(memory.id, true)
                    AudioState.positions[memory.id] = (sec * 1000f).toLong()
                },
                onValueChangeFinished = {
                    AudioState.setSeeking(memory.id, false)
                    ctrl?.seekTo(AudioState.positionOf(memory.id))
                },
                modifier = Modifier.fillMaxWidth(),
                valueRange = 0f..(durMs.toFloat() / 1000f),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = formatTime(posMs), fontSize = 14.sp, color = formInkDim)
                Text(text = formatTime(durMs), fontSize = 14.sp, color = formInkDim)
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        Text(text = "音量", fontSize = 18.sp, color = formInkDim)
        Spacer(modifier = Modifier.height(6.dp))
        Slider(
            value = vol,
            onValueChange = { v ->
                AudioState.volume.value = v
                ctrl?.setVolume(v)
            },
            modifier = Modifier.fillMaxWidth(),
            valueRange = 0f..1f,
        )
    }
}

@Composable
fun MenuWindowContent() {
    val navigator = LocalSpatialNavigator.current
    // 当前目标光团的可见性(让用户进来就知道这团是公开还是私密)
    val targetId = MenuState.targetId.value
    val targetMem = MemoryListState.memories.firstOrNull { it.id == targetId }

    // ══════════════════════════════════════════════════════════════
    // 是不是别人的光团?
    //
    // 用户要求:「别人账号的东西一般不能修改」。
    // 别人的光团只能"看",不能改、不能删、更不能改可见性 ——
    // 把别人的私密光团改成公开,或者把公开的改成私密,都是在动别人的东西。
    //
    // 所以这个窗口有两种形态:
    //   自己的   → 三个操作按钮(修改 / 重命名 / 删除)
    //   别人的   → 没有任何操作按钮,只显示"这是 Ta 的光团"+ 关闭
    // ══════════════════════════════════════════════════════════════
    val isMine = targetMem?.isMine() == true

    Column(
        modifier = Modifier
            .fillMaxSize()
            // 光团操作菜单:标题 + 状态行 + 三个按钮 + 间距 ≈ 320dp,
            // 已接近窗口上限 360dp。加滚动兜底,避免不同字号下按钮被裁。
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        Text(
            text = if (isMine) "光团操作" else "Ta 的光团",
            fontSize = 30.sp,
            // ⚠️ 必须深色:menu_window 用的是 backgroundMaterial(Material.Regular),
            //    乳白磨砂底(明度约 92%),白字几乎看不见 —— 这个坑已经踩了第七次。
            //    formInk = #1F2A33(明度约 15%),三通道接近,不泛绿。
            color = formInk,
        )

        // ---- 别人的光团:说明 + 只能关闭 ----
        if (targetMem != null && !isMine) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "这是 ${targetMem.ownerName() ?: "别人"} 留下的一团光",
                fontSize = 17.sp,
                color = formInk,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                // 隐私说明:别人的私密光团本来就看不到,不需要特别强调「看不见私密的」,
                // 直接说"只有 Ta 自己能改"更贴合用户想表达的规则。
                text = "只有 Ta 自己能修改或删除",
                fontSize = 15.sp,
                color = formInkDim,
            )
            Spacer(modifier = Modifier.height(22.dp))
            Button(
                onClick = { navigator.closeWindowContainer("menu_window") },
                modifier = Modifier.fillMaxWidth(),
            ) {
                // Button 自带深色底 → 里面用白字才对
                Text(text = "关闭", fontSize = 22.sp, color = Color.White)
            }
            return@Column
        }

        // 状态行:公开 / 私密
        //
        // ⚠️ 文案必须如实描述当前能力(2026-12-10 修):
        //   原来写「公开 · 路过的人都能看见」,但当前还没有服务器,
        //   别的设备根本收不到 —— 这是一句做不到的承诺。
        //   现在改为说明"标记为公开,分享功能接入后别人可见",
        //   既有期待又不撒谎。服务器接入后把这两句换回"路过的人都能看见"。
        if (targetMem != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (targetMem.isPublic) "● 公开 · 其他人可见(分享已在开发中)"
                else "○ 仅自己 · 只有你能看见",
                fontSize = 15.sp,
                color = formInkDim,
            )
        }
        Spacer(modifier = Modifier.height(18.dp))

        // ---- 修改:改内容(标题/内容/素材/名字/可见性全都能改)----
        Button(
            onClick = { MenuState.editRequested.value = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = "修改内容", fontSize = 22.sp, color = Color.White)
        }
        Spacer(modifier = Modifier.height(10.dp))

        // ---- 重命名:只改名字 ----
        Button(
            onClick = { MenuState.renameRequested.value = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = "重命名", fontSize = 22.sp, color = Color.White)
        }
        Spacer(modifier = Modifier.height(10.dp))

        // ---- 记录空间(2026-12-17 功能已关闭,只保留占位说明)----
        //
        // 用户要求:停止空间记录功能,入口上写「需要原始传感器流或官方重建服务」
        // 与「敬请期待」,并关闭接口。这里不再有可点的按钮,不再触发扫描。
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0x121F2A33))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "记录空间 · ${SpatialRecordPolicy.COMING_SOON}",
                fontSize = 20.sp,
                color = formInk,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = SpatialRecordPolicy.REASON,
                fontSize = 14.sp,
                color = formInkDim,
            )
        }
        Spacer(modifier = Modifier.height(10.dp))

        // ---- 删除 ----
        Button(
            onClick = { MenuState.deleteRequested.value = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = "删除", fontSize = 22.sp, color = Color.White)
        }
    }
}

@Composable
fun CreateWindowContent() {
    val context = LocalContext.current

    // 监听照片选择结果:用户从系统文件选择器选中图片后,把 URI 存进 CreateState.image
    LaunchedEffect(PhotoPicker.version) {
        if (PhotoPicker.version > 0) {
            val uri = PhotoPicker.selectedUri
            if (uri != null) {
                // 把 content URI 转成绝对文件路径(TextureResource 需要 file 路径)
                val path = resolveContentUri(context, uri)
                CreateState.image.value = path
            }
        }
    }

    val scroll = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            // ⚠️ 必须可滚动:编辑模式的内容比新建长得多(多出名字 + 可见性区块),
            //    内容超出窗口时若不能滚,底部按钮就会被裁掉、看不见也点不到。
            //    这是"修改光团有问题"的直接原因之一。
            .verticalScroll(scroll)
            .padding(horizontal = 28.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        if (CreateState.naming.value) {
            // 第二步:命名页
            // 两种用途共用:
            //   新建 → 给新光团命名 + 选可见性
            //   重命名 → 只改名字(可见性也能顺手改)
            val renaming = CreateState.renameTargetId.value != null
            Column {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (renaming) "重命名" else "留光",
                        fontSize = 36.sp,
                        color = formInk,
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text = if (renaming) "给这个光团换一个名字" else "给这个光团命名",
                    fontSize = 18.sp,
                    color = formInkDim,
                )
                Spacer(modifier = Modifier.height(10.dp))
                TextField(
                    value = CreateState.name.value,
                    onValueChange = { CreateState.name.value = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )

                Spacer(modifier = Modifier.height(26.dp))

                // ---- 公开 / 私密 ----
                // 这是「留光」的隐私核心:有的光团想给别人看,有的只想自己看见。
                // 默认私密(不主动选就按最私密处理)。
                Text(
                    text = "谁能看见",
                    fontSize = 18.sp,
                    color = formInk,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // 私密
                    VisibilityOption(
                        title = "仅自己",
                        desc = "只有你登录后能看见",
                        selected = !CreateState.isPublic.value,
                        modifier = Modifier.weight(1f),
                        onClick = { CreateState.isPublic.value = false },
                    )
                    // 公开
                    // ⚠️ desc 必须如实:当前没有服务器,别人收不到。
                    //    写"路过这里的人都能看见"是做不到的承诺,被人一测就穿帮。
                    //    服务器接入后改回"路过这里的人都能看见"。
                    VisibilityOption(
                        title = "公开",
                        desc = "标记为可分享 · 同步功能开发中",
                        selected = CreateState.isPublic.value,
                        modifier = Modifier.weight(1f),
                        onClick = { CreateState.isPublic.value = true },
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
            // 底部按钮
            // 注意:编辑模式**不会**走到这里(它在上一步表单页直接提交),
            // 所以这里只有两种:新建「确认创建」/ 重命名「保存名称」。
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Button(
                    onClick = { CreateState.pending.value = true },
                    modifier = Modifier,
                ) {
                    Text(
                        text = if (renaming) "保存名称" else "确认创建",
                        fontSize = 18.sp,
                        color = Color.White,
                    )
                }
            }
        } else {
            // 第一步:填写内容
            // 新建和编辑共用这一页(编辑时各字段已预填),
            // 只有标题和底部按钮文案不同。
            val editing = CreateState.editTargetId.value != null
            Column {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (editing) "修改光团" else "留光",
                        fontSize = 36.sp,
                        color = formInk,
                    )
                }
                Spacer(modifier = Modifier.height(22.dp))

                // 标题输入框(窗口第一行)
                Text(text = "标题", fontSize = 16.sp, color = formInkDim)
                Spacer(modifier = Modifier.height(6.dp))
                TextField(
                    value = CreateState.title.value,
                    onValueChange = { CreateState.title.value = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )

                Spacer(modifier = Modifier.height(14.dp))

                // 内容输入框(想说的话)
                //
                // ⚠️ 标签和输入框之间的间距从 6dp 加到 10dp(2026-12-11):
                //    用户反馈「内容」显示成「_容」——首字被输入框盖住。
                //    原因是 PICO 的 TextField 在有焦点时,绘制区域会略微超出自身 bounds
                //    (给 caret/下划线留空间),6dp 的间距不够,它就把上面那个 Text 的下缘盖掉了。
                //    10dp 是实测下来既不影响紧凑感、又能完全避开遮挡的最小值。
                Text(text = "内容", fontSize = 16.sp, color = formInkDim)
                Spacer(modifier = Modifier.height(10.dp))
                TextField(
                    value = CreateState.content.value,
                    onValueChange = { CreateState.content.value = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(90.dp),
                )

                Spacer(modifier = Modifier.height(18.dp))

                // 素材选项(一行 4 个,短标签)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChipButton(
                        text = if (CreateState.image.value == null) "照片" else "照片✓",
                        active = CreateState.image.value != null,
                        onClick = { cycleImage() },
                    )
                    ChipButton(
                        text = if (CreateState.audio.value == null) "音频" else "音频✓",
                        active = CreateState.audio.value != null,
                        onClick = { cycleAudio() },
                    )
                    ChipButton(
                        text = if (CreateState.video.value == null) "视频" else "视频✓",
                        active = CreateState.video.value != null,
                        onClick = { cycleVideo() },
                    )
                    ChipButton(
                        text = if (CreateState.model.value == null) "3D" else "3D✓",
                        active = CreateState.model.value != null,
                        onClick = { cycleModel() },
                    )
                }
                val selectedText = buildString {
                    CreateState.image.value?.let { append("照片:${shortName(it)}  ") }
                    CreateState.audio.value?.let { append("音频:${shortName(it)}  ") }
                    CreateState.video.value?.let { append("视频:${shortName(it)}  ") }
                    CreateState.model.value?.let { append("3D:${shortName(it)}") }
                }
                if (selectedText.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(text = selectedText, fontSize = 15.sp, color = formInk)
                }

                // ---- 编辑模式:名字和可见性直接在这一页改 ----
                // 新建时这两项走"下一步:命名"页;
                // 编辑时没必要再翻一页,就地改完直接保存更顺。
                if (editing) {
                    Spacer(modifier = Modifier.height(18.dp))
                    Text(text = "名字", fontSize = 16.sp, color = formInkDim)
                    // 同上:6dp → 10dp,避免输入框盖住标签下缘
                    Spacer(modifier = Modifier.height(10.dp))
                    TextField(
                        value = CreateState.name.value,
                        onValueChange = { CreateState.name.value = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                    // 「谁能看见」显示成「_能看见」也是同一个原因:
                    // 它紧跟在上面那个 TextField 之后,被输入框的绘制区域盖住了首字。
                    // 16dp 间距本来够,但 PICO 的 TextField 多行/单行表现不同,
                    // 这里再加一条上移保险:给标签自身留一点上边距。
                    Text(
                        text = "谁能看见",
                        fontSize = 16.sp,
                        color = formInkDim,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        VisibilityOption(
                            title = "仅自己",
                            desc = "只有你能看见",
                            selected = !CreateState.isPublic.value,
                            modifier = Modifier.weight(1f),
                            onClick = { CreateState.isPublic.value = false },
                        )
                        VisibilityOption(
                            title = "公开",
                            // 同创建页:如实描述,不承诺做不到的事
                            desc = "标记为可分享 · 同步功能开发中",
                            selected = CreateState.isPublic.value,
                            modifier = Modifier.weight(1f),
                            onClick = { CreateState.isPublic.value = true },
                        )
                    }
                }
            }

            // 底部按钮:新建 → 下一步命名;编辑 → 直接保存
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Button(
                    onClick = {
                        if (editing) {
                            // 编辑模式:直接提交保存(不经过命名页)
                            CreateState.pending.value = true
                        } else {
                            // 新建:进入命名步骤
                            CreateState.naming.value = true
                        }
                    },
                    modifier = Modifier,
                ) {
                    Text(
                        text = if (editing) "保存修改" else "下一步:命名",
                        fontSize = 18.sp,
                        color = Color.White,
                    )
                }
            }

            // ---- 空内容提示 ----
            //
            // ⚠️ 为什么需要(2026-12-12 修复):
            //   新建页允许什么都不填就点「下一步」→ 再点「确认创建」,
            //   会得到一个 title / quote / name / 素材**全空**的光团。
            //   那种光团在场景里是个空壳:点它不进窗口、也看不出任何内容,
            //   用户会以为"新建失败了"。
            //   这里提示"至少写点什么",但**不拦着**用户点按钮 ——
            //   拦着会让人困惑(按钮看起来坏了),提示更符合直觉。
            val isEmptyForm = !editing &&
                CreateState.title.value.text.isBlank() &&
                CreateState.content.value.text.isBlank() &&
                CreateState.image.value == null &&
                CreateState.audio.value == null &&
                CreateState.video.value == null &&
                CreateState.model.value == null
            if (isEmptyForm) {
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "至少写一句,或选一样素材 —— 否则这团光空空的",
                        fontSize = 14.sp,
                        color = formInkFaint,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChipButton(text: String, active: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier,
    ) {
        Text(
            text = if (active) "$text ✓" else text,
            fontSize = 16.sp,
            color = Color.White,
        )
    }
}

/**
 * 公开 / 私密 的单选卡片。
 *
 * 两态互斥,选中态给明显的描边+底色,未选中态淡化 ——
 * 让用户在"这东西会被别人看到吗"这种敏感选择上一眼看清。
 */
@Composable
private fun VisibilityOption(
    title: String,
    desc: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            // ⚠️ 卡片底色/描边/文字都必须是**深色系**:
            //    外层窗口是乳白磨砂玻璃(明度 ~92%),
            //    原来用白色 20% 半透明底 + 白描边 + 白字,
            //    实测整个卡片几乎看不见,只能隐约看到轮廓。
            //    现在改为深色低透明度:选中时明显加深,未选中时很淡。
            .background(
                if (selected) Color(0x1A1F2A33) else Color(0x0A1F2A33)
            )
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) formInk else Color(0x331F2A33),
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = if (selected) "● $title" else "○ $title",
            fontSize = 17.sp,
            color = if (selected) formInk else formInkDim,
        )
        Text(
            text = desc,
            fontSize = 13.sp,
            color = if (selected) formInkDim else formInkFaint,
        )
    }
}

// ---- 素材循环选择辅助 ----
private fun shortName(path: String): String = path.substringAfterLast('/')

// 毫秒 → "mm:ss" 格式
/**
 * 毫秒 → 时间字符串。
 *
 * 自适应格式:不足 1 小时用 `M:SS`(phone 播放器的通用写法,更简洁),
 * 超过 1 小时才补成 `H:MM:SS`。
 * 官方示例固定用 `HH:MM:SS`,但短视频场景里一直显示 `00:00:12` 反而啰嗦。
 */
private fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val h = totalSec / 3600
    val m = (totalSec / 60) % 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

// 把 content:// URI 转成绝对文件路径(用于 TextureResource 加载)
private fun resolveContentUri(context: android.content.Context, uri: android.net.Uri): String? {
    // 如果已经是 file:// 或绝对路径,直接返回
    if (uri.scheme == "file") return uri.path
    if (uri.scheme == null && uri.toString().startsWith("/")) return uri.toString()
    // ⚠️ 2026-12-17 修 scoped storage 缺陷(P1):
    //   旧实现在 Android 10+ 用 MediaStore.DATA 查绝对路径 —— 对非本应用的
    //   图片 Uri 返回 null,用户选完照片后静默丢失(不显示、无提示)。
    //   现在改为用 ContentResolver.openInputStream() 把字节拷进应用私有缓存,
    //   返回缓存文件绝对路径(TextureResource.load 走 FROM_STORAGE 可直接读)。
    if (uri.scheme == "content") {
        return try {
            val dir = java.io.File(context.cacheDir, "picked_photos").apply { mkdirs() }
            val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
            val ext = when {
                mime == null -> "jpg"
                mime.endsWith("png") -> "png"
                mime.endsWith("webp") -> "webp"
                mime.endsWith("gif") -> "gif"
                else -> "jpg"
            }
            val out = java.io.File(dir, "picked_${System.currentTimeMillis()}.$ext")
            val input = context.contentResolver.openInputStream(uri)
            if (input == null) {
                android.util.Log.w("liuguang", "resolveContentUri: openInputStream null for $uri")
                return null
            }
            input.use { ins ->
                out.outputStream().use { os -> ins.copyTo(os) }
            }
            if (!out.exists() || out.length() == 0L) {
                android.util.Log.w("liuguang", "resolveContentUri: copied file empty")
                return null
            }
            android.util.Log.i("liuguang", "resolveContentUri: copied ${out.length()}B -> ${out.name}")
            out.absolutePath
        } catch (e: Exception) {
            android.util.Log.w("liuguang", "resolveContentUri failed: ${e.javaClass.simpleName}: ${e.message}")
            null
        }
    }
    return null
}

private fun photoLabel(): String {
    val cur = CreateState.image.value
    return if (cur == null) "照片" else "照片:${shortName(cur)}"
}
private fun audioLabel(): String {
    val cur = CreateState.audio.value
    return if (cur == null) "音频" else "音频:${shortName(cur)}"
}
private fun modelLabel(): String {
    val cur = CreateState.model.value
    return if (cur == null) "3D" else "3D:${shortName(cur)}"
}
private fun videoLabel(): String {
    val cur = CreateState.video.value
    return if (cur == null) "视频" else "视频:${shortName(cur)}"
}
private fun cycleChoice(current: String?, list: List<String>): String? {
    if (current == null) return list.firstOrNull()
    val idx = list.indexOf(current)
    if (idx < 0 || idx >= list.size - 1) return null // 到最后一个再点 = 取消选择
    return list[idx + 1]
}
private fun cycleImage() { CreateState.image.value = cycleChoice(CreateState.image.value, imageChoices) }
private fun cycleAudio() { CreateState.audio.value = cycleChoice(CreateState.audio.value, audioChoices) }
private fun cycleModel() { CreateState.model.value = cycleChoice(CreateState.model.value, modelChoices) }
private fun cycleVideo() {
    CreateState.video.value = cycleChoice(CreateState.video.value, videoChoices)
}

// ---------------------------------------------------------------------------
// 光团名字
// ---------------------------------------------------------------------------

/**
 * 名字的文字色:暖白,不是纯白。
 *
 * 这个应用的主题是"记忆",暖调比冷调更有人味。
 * 纯白(0xFFFFFFFF)太硬、太像 UI 控件;压一点到暖白,像被光染过。
 */
private val labelInk = Color(0xFFFFF8F0)

/**
 * 名字的暗影色:极深的冷蓝灰,不是纯黑。
 *
 * 用途只是"托字",不是配色 —— 纯黑阴影会把周围压出一圈脏灰,
 * #101720 更干净,也不会把画面往黑里拉。
 */
private val labelShadow = Color(0xFF101720)

/**
 * 飘在光团上方的名字。
 *
 * ⚠️ 为什么没有任何容器(没有胶囊、没有描边、没有光点):
 *   上一版做成了"顶部白色高光 + 1dp 描边 + 发光圆点 + 全胶囊",
 *   用户评价"好土" —— 那四样叠在一起正是老式果冻玻璃按钮的配方。
 *   **名字不该长得像按钮。** 真正的空间界面里,名字是"飘着的字",
 *   不是一个贴在空气里的控件。
 *
 * ⚠️ 为什么用暗影而不是底板:
 *   裸白字在白墙前会消失(第一版的问题),但套个底板就把字变成了按钮。
 *   电影字幕早就解决了这个矛盾 —— 用柔和暗影托住亮字,
 *   亮背景前暗影把字"撑"出来,暗背景前字本身够亮。
 *   既在任何背景下可读,又完全不出现"容器"的形状。
 */
@Composable
private fun MemoryLabel(text: String) {
    if (text.isBlank()) return
    // 两层叠画:底层是扩散的暗影,顶层是清晰的字。
    // 只靠 Text 自带的 shadow 单层扩散不够厚,叠两层才压得住白墙。
    Box(
        modifier = Modifier.widthIn(max = 300.dp),
        contentAlignment = Alignment.Center,
    ) {
        // ---- 底层:同一行字,深色 + 大范围模糊,形成柔和的暗影托底 ----
        Text(
            text = text,
            fontSize = 23.sp,
            fontWeight = FontWeight(500),
            letterSpacing = 2.2.sp,
            color = labelShadow,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = androidx.compose.ui.text.TextStyle(
                shadow = androidx.compose.ui.graphics.Shadow(
                    color = labelShadow.copy(alpha = 0.92f),
                    offset = androidx.compose.ui.geometry.Offset(0f, 1f),
                    blurRadius = 18f,
                )
            ),
        )
        // ---- 顶层:暖白正文,落在暗影正中 ----
        Text(
            text = text,
            fontSize = 23.sp,
            fontWeight = FontWeight(500),
            // 字距是"高级感"最省力的一招:中文挤在一起廉价,拉开就从容
            letterSpacing = 2.2.sp,
            color = labelInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private class LightCluster(position: Vector3, var memory: Memory) {
    /**
     * "现在该不该显示这个光团"的唯一判据,由 [LightClusterScene] 注入。
     *
     * ⚠️ 为什么用外部注入的回调,而不是在这里自己判断:
     *    可见性已经踩过三次坑 ——
     *      1) 无条件 enabled=true  → 未登录也能看到
     *      2) 只看登录态           → 启动界面(有登录缓存)也能看到
     *      3) 看 IntroState.active → reset() 的瞬间会闪一帧
     *    根因都是"判断依赖了会随时序变化的状态"。
     *    现在收敛成场景层一个单向开关(sceneEntered),这里只问它。
     */
    var shouldShow: (() -> Boolean)? = null

    private val startNanos = System.nanoTime()
    private val orbMat = UnlitMaterial.create().apply {
        setBaseColor(Color4.WHITE)
        setBlendingMode(BlendingMode.TRANSPARENT)
        setOpacity(0.75f)
    }
    private val orb = Entity().apply {
        components.set(ModelComponent(MeshResource.createSphere(0.1f), orbMat))
    }
    private val light = PointLightComponent(Color4.WHITE, 2.0f, 3.0f)
    // 光团原本应该在的位置(开场飞行结束后回到这里)
    private val home = position
    // 挂在光团上的命名标签(开场时先藏起来,落位那一刻再亮)
    var label: Entity? = null

    val root: Entity = Entity().apply {
        setName("anchor_" + System.nanoTime())
        components.set(InteractableComponent())
        components.set(
            CollisionComponent(
                // ⚠️ 碰撞球 0.25m。真机实测(2026-12-13):手指点击能正常命中这个尺寸,
                //   日志里 pointer up target=[anchor_xxx] 出现了多次 —— 命中没问题。
                //   曾试图放大到 0.45 以"更好点",但那样会遮住 background_hitplane,
                //   导致"长按空白处"失效。所以保持 0.25。
                collisionShape = listOf(ShapeResource.createSphere(0.25f)),
                physicsMaterial = PhysicsMaterialResource(),
            )
        )
        addChild(orb)
        components[TransformComponent::class.java]?.setPosition(position)
    }

    /**
     * 绑定名字实体,并记录它的 Transform 供浮动动画使用。
     * 名字的高度基准在 cluster 内部维护,外部不需要知道具体数值。
     */
    fun bindLabel(entity: Entity) {
        label = entity
        labelTransform = entity.components[TransformComponent::class.java]
        labelTransform?.setPosition(Vector3(0f, labelBaseY, 0f))
    }

    fun setLit(lit: Boolean) {        if (lit) {
            if (root.components[PointLightComponent::class.java] == null) {
                root.components.set(light)
            }
        } else {
            root.components.remove(PointLightComponent::class.java)
        }
    }

    /**
     * 光团呼吸动画。
     *
     * ⚡ 性能优化历史:
     * 1. **缓存组件引用** —— 原来每帧做 `components[TransformComponent::class.java]`
     *    哈希查找,5 颗光团 × 60fps = 每秒 300 次;现在只在首次取一次。
     * 2. **只在值真的变了才写** —— 避免无意义的 Transform/光源同步。
     * 3. **(本次)三角函数降频** ——
     *    原来每帧每颗光团都算一次 sin()(5 颗 × 60fps = 每秒 300 次),
     *    现在降到 ~20Hz(呼吸周期 3.5 秒,20Hz 完全够平滑)。
     *    Vector3 是不可变类型、没法复用实例,所以这轮没动对象分配。
     *
     * ⚠️ 不要在这里做整帧限频(试过 33ms)。实测那样会把整机 FPS 拖到 31,
     *    因为它影响的是需求循环而不是单帧计算量。
     */
    private val rootTransform: TransformComponent? =
        root.components[TransformComponent::class.java]
    private var lastScale = -1f
    private val hasLight = root.components[PointLightComponent::class.java] != null
    private var lastLight = -1f
    // 上次算三角函数的时间(毫秒),用于降到 20Hz
    private var lastCalcMs = 0L
    private var cachedS = 0f
    // 名字的缓慢浮动:和光团呼吸错开相位,避免整体一起"跳"
    private var labelTransform: TransformComponent? = null
    private var lastBob = Float.NaN
    /**
     * 名字的高度基准。
     *
     * 光球半径 0.1。名字面板中心高度 = 球面 + 面板半高 + 空气。
     * 面板半高约 0.032(23sp 单行 + 上下内边距,在 400dpi 空间里)。
     *
     * 调参历史(每次都是靠截图量像素定的,不是猜的):
     *   0.30  → 「隔了好远好远」:实测空隙 = 1.0 倍球半径,成了两个东西
     *   0.175 → 「还是隔的远」  :实测空隙 = 54px,球半径约 110px/2=55px,
     *                            也就是空隙仍等于 1 个球半径
     *   0.135 → 现在:空隙压到约半个球半径,文字几乎贴着球顶但不碰上
     *
     * 测量方法(以后改这个值请重新量):
     *   截图后用脚本沿光球中心所在的竖直列扫亮度,
     *   光球是亮灰(~189)、木架暗(~112),跳变处就是球顶;
     *   文字是近白(~249),其最下沿就是 label bottom。
     */
    private val labelBaseY = 0.135f

    fun animate() {
        // 性能调试开关:关掉用于隔离瓶颈(默认开着,行为与原来一致)
        if (!PerfSwitches.animateEnabled) return
        // 三角函数按 ~20Hz 重算就够(呼吸周期 3.5 秒,肉眼看不出 60Hz 和 20Hz 的差别)
        val nowMs = System.currentTimeMillis()
        val recompute = nowMs - lastCalcMs >= 50
        if (recompute) {
            lastCalcMs = nowMs
            val t = (System.nanoTime() - startNanos) / 1_000_000_000.0
            cachedS = (sin(t.toFloat() * 1.8f) + 1f) / 2f
        }
        val s = cachedS
        val sc = 1f + 0.05f * s
        // 变化小于 0.002 就不写,省掉无意义的组件同步
        if (kotlin.math.abs(sc - lastScale) > 0.002f) {
            lastScale = sc
            rootTransform?.setScaleVector(Vector3(sc, sc, sc))
        }
        // 点光源强度也只在变化明显时才写
        val li = 1.8f + 0.6f * s
        if (kotlin.math.abs(li - lastLight) > 0.01f) {
            lastLight = li
            if (hasLight) light.intensity = li
        }
        // 名字缓慢上下浮动:幅度 1.2cm、周期 ~5s。
        // 名字是"飘着的字",给它一点点动,才不会像钉死在空气里的贴纸。
        // 沿用同一个 20Hz 重算节奏,不额外增加三角函数开销。
        if (recompute) {
            val tr = labelTransform ?: return
            val t2 = (System.nanoTime() - startNanos) / 1_000_000_000.0
            // 幅度收到 0.6cm:名字现在贴着光团,1.2cm 会显得在"上下跳"而不是"飘"
            val bob = labelBaseY + 0.006f * sin(t2.toFloat() * 1.25f + 0.9f)
            if (lastBob.isNaN() || kotlin.math.abs(bob - lastBob) > 0.0008f) {
                lastBob = bob
                tr.setPosition(Vector3(0f, bob, 0f))
            }
        }
    }

    /**
     * 单独控制名字标签的可见性。
     *
     * 为什么要单独一个方法:标签是 root 的**子实体**,但 enabled 是各自的,
     * 改父节点不会自动带上子节点。只关 root 会出现
     * "光团没了、名字还飘在空中"的诡异画面。
     */
    fun setLabelVisible(visible: Boolean) {
        label?.enabled = visible
    }

    // ---- 开场:藏起来,等一颗颗飞入 ----
    fun beginIntro() {        root.enabled = false
        orbMat.setOpacity(0f)
        root.components.remove(PointLightComponent::class.java)
        label?.enabled = false
        root.components[TransformComponent::class.java]?.setScaleVector(Vector3(0.12f, 0.12f, 0.12f))
        root.components[TransformComponent::class.java]?.setPosition(displayPos)
    }


    /**
     * 开场/确认页期间光团停留的位置。
     *
     * 为什么要单独算一个位置:LINK START 面板挂在 z=-1.85、y=1.35 上,
     * 而演示光团原本的落点是 y=1.4(视线高度),z 还比面板更近,
     * 结果中间那颗光团直接盖在「LINK START」字样上,很难看。
     *
     * 这里把光团压到面板下方一字排开:y 降到 0.62(面板下沿之下),
     * z 稍微后撤一点,保证整块面板干净、光团也完整可见。
     */
    private val displayPos: Vector3 = Vector3(
        home.x * 0.95f,
        0.62f,
        home.z + 0.15f,
    )

    /**
     * 按时间 t(秒)推进这颗光团的入场。
     * 3.55s 起每颗间隔 0.17s,从下方远处的黑暗中以缓出曲线飞入并轻微过冲,落位后点亮。
     */
    fun updateIntro(t: Float, index: Int) {
        val start = 3.55f + index * 0.17f
        val dur = 1.05f
        val raw = (t - start) / dur
        // ⚠️ 入场飞行动画期间绝不能自己点亮光团(2026-12-13 最终收敛)。
        //
        //   这段历史很乱,记一下免得再犯:
        //     1) 原来无条件 root.enabled = true → 未登录也能看到光团
        //     2) 改成只判登录态 → 启动界面(有登录缓存)也有光团
        //     3) 改成判 IntroState.active → reset() 的瞬间闪一帧
        //   三次都是同一个毛病:用"会随时序变化的状态"决定可见性。
        //
        //   现在的规则:可见性**只能**由 [shouldShow](场景的单向开关)决定。
        //   入场动画只负责位置/缩放/亮度,不碰 enabled。
        //   如果 shouldShow 说"不该显示",连动画都不必算。
        if (raw < 0f) {
            root.enabled = false
            label?.enabled = false
            return
        }
        val showCheck = shouldShow
        if (showCheck != null && !showCheck.invoke()) {
            root.enabled = false
            label?.enabled = false
            return
        }
        val k = raw.coerceAtMost(1f)
        root.enabled = true

        // 缓出三次曲线:起步快、收尾稳
        val e = 1f - (1f - k) * (1f - k) * (1f - k)
        // 起点:下方偏外、更远的黑暗里
        val sx = displayPos.x * 2.1f
        val sy = displayPos.y - 1.25f
        val sz = displayPos.z - 1.3f
        val px = sx + (displayPos.x - sx) * e
        val py = sy + (displayPos.y - sy) * e
        val pz = sz + (displayPos.z - sz) * e
        val tr = root.components[TransformComponent::class.java]
        tr?.setPosition(Vector3(px, py, pz))

        // 缩放:由小变大 + 落位前的轻微弹一下
        val pop = 0.35f * sin(3.1415928f * k) * (1f - k)
        val sc = 0.12f + 0.88f * e + pop
        tr?.setScaleVector(Vector3(sc, sc, sc))

        // 亮度:后半程才点亮(像被"看见")
        val glow = ((k - 0.45f) / 0.55f).coerceIn(0f, 1f)
        orbMat.setOpacity(0.75f * glow)
        if (glow > 0f) {
            if (root.components[PointLightComponent::class.java] == null) {
                root.components.set(light)
            }
            light.intensity = 2.4f * glow
        }

        // 标签在快落位时才浮现
        if (k > 0.8f) label?.enabled = true
    }

    fun endIntro() {
        val tr = root.components[TransformComponent::class.java]
        tr?.setPosition(home)
        tr?.setScaleVector(Vector3(1f, 1f, 1f))
        orbMat.setOpacity(0.75f)
        // ⚠️ 光团是否可见,**只由 scene.enterScene()/leaveScene() 决定**
        //    (2026-12-13 最终收敛)。
        //
        //    这里不再自己判断"有没有登录/在不在开场" —— 那套判断已经踩了三次:
        //      · 无条件 enabled=true     → 未登录也能看到光团
        //      · 只看登录态              → 启动界面(已登录缓存)也能看到
        //      · 看 IntroState.active    → reset() 的瞬间会闪一帧
        //
        //    现在唯一的判据是外部注入的 [shouldShow],它由场景的
        //    sceneEntered 单向开关驱动,不受任何时序影响。
        //    本函数只负责恢复位置/缩放/亮度,不碰可见性。
        val showCheck = shouldShow
        if (showCheck != null) {
            val show = showCheck.invoke()
            root.enabled = show
            label?.enabled = show
        }
        // 恢复入场前的状态:默认不点亮(用户点开才亮)
        root.components.remove(PointLightComponent::class.java)
    }

    fun destroy() = root.destroy()
}

internal class LightClusterScene {
    private var addEntity: ((Entity) -> Unit)? = null
    private val clusters = mutableListOf<LightCluster>()
    private var modelRoot: Entity? = null
    private var modelScale = 1f
    // 注:工具条不再是场景实体,已改为 WindowContainer("dock_window"),故无 dockPanel 字段
    // 光团 id -> 照片面板实体(用于点开光团时显示照片)
    private val photoPanels = mutableMapOf<String, Entity>()
    // 光团 id -> 视频面板实体 / 播放器
    private val videoPanels = mutableMapOf<String, Entity>()
    private val videoPlayers = mutableMapOf<String, CypressMediaPlayer>()
    private val videoPrepared = mutableMapOf<String, Boolean>() // 视频是否已 prepared
    var appContext: android.content.Context? = null
    // 标签面板提供者(由 HomeStage 挂载 lambda 注入,用于新建光团补挂标签)
    var attachmentsProvider: ((String) -> Entity?)? = null
    /**
     * 光团 id → 该视频的控制条实体。
     *
     * ⚠️ 从"全局唯一一条"改成"每个视频一条"(2026-12-11,用户要求多视频共存)。
     *    原来只有一个 videoControlPanel,addChild 会把它从旧视频面板搬走,
     *    所以同时开两个视频时只有一个有控制条。
     */
    private val videoControlPanels = mutableMapOf<String, Entity>()
    // 每个视频面板右上角的关闭按钮实体(按光团 id 索引)
    private val videoCloseButtons = mutableMapOf<String, Entity>()


    // 窗口被用户关掉时的回调(由 HomeStage 注入):让场景内容跟随窗口一起关闭,
    // 否则会出现"窗口关了但照片还挂着、视频还在响",导致要点两次才能重新打开。
    var onWindowClosed: ((String) -> Unit)? = null

    /** 注册某个光团的视频控制条实体(由 HomeStage 在 attachments 里收集) */
    fun registerVideoControlPanel(memoryId: String, panel: Entity) {
        videoControlPanels[memoryId] = panel
        panel.enabled = false
    }

    /**
     * 把某个视频的控制条挂到它的视频面板下方。
     *
     * ⚠️ 从"全局唯一一条"改成"按 id 各一条"(2026-12-11):
     *    用户要求「每个视频都有独立的控制条,允许几个视频共存」。
     *
     *    旧实现只有一个 videoControlPanel,addChild 会把它从旧视频面板搬走,
     *    所以同时开两个视频时只有一个有控制条 —— 这正是用户看到的现象。
     */
    fun attachVideoControlToPanel(memoryId: String) {
        val panel = videoPanels[memoryId]
        val control = videoControlPanels[memoryId]
        // 诊断日志:确认控制条挂不上时到底是哪一步缺东西
        android.util.Log.i(
            "liuguang",
            "attachVideoControl($memoryId): panel=${panel != null} " +
                "control=${control != null} prep=${videoPrepared[memoryId]}",
        )
        if (panel == null || control == null) {
            android.util.Log.w(
                "liuguang",
                "attachVideoControl($memoryId) ABORT: " +
                    (if (panel == null) "videoPanels 里没有这个光团(视频面板没建出来) " else "") +
                    (if (control == null) "videoControlPanels 里没有(控制条贴片没注册)" else ""),
            )
            return
        }
        if (control.getParent() != panel) {
            // 局部坐标:视频面板中心下方。
            // 控制条高度从 220dp 降到 96dp(改为横排),所以偏移量也要相应减小,
            // 否则会和视频面板之间出现一条很宽的缝。
            control.components[TransformComponent::class.java]?.setPosition(Vector3(0f, -0.30f, 0f))
            panel.addChild(control)
        }
        control.enabled = true
        android.util.Log.i("liuguang", "attachVideoControl($memoryId): attached & enabled")
    }

    /** 收起某个视频的控制条(视频关闭时调用) */
    fun hideVideoControl(memoryId: String) {
        videoControlPanels[memoryId]?.enabled = false
        videoControlWorldPos.remove(memoryId)
    }

    /**
     * 把所有已显示的控制条的**世界坐标**刷新一遍,供点击接收盒跟随。
     *
     * 控制条是 addChild 到视频面板下的(位置是局部坐标 0, -0.30, 0),
     * 而点击接收盒是场景根下的独立实体 —— 需要世界坐标。
     *
     * 每帧调用一次(视频跟着观察者转动时,接收盒也要跟着走)。
     */
    fun syncVideoControlPosition() {
        videoControlPanels.forEach { (id, control) ->
            if (!control.enabled) {
                videoControlWorldPos.remove(id)
                return@forEach
            }
            val panel = videoPanels[id] ?: return@forEach
            val tp = panel.components[TransformComponent::class.java] ?: return@forEach
            val p = tp.position
            videoControlWorldPos[id] = Vector3(p.x, p.y - 0.30f, p.z)
        }
    }

    /** 各控制条的世界坐标(每帧由 syncVideoControlPosition 刷新,供点击盒使用) */
    private val videoControlWorldPos = mutableMapOf<String, Vector3>()

    /** 获取某个视频的播放器 */
    fun playerOf(id: String): CypressMediaPlayer? = videoPlayers[id]

    // ---- 视频控制条的点击接收器 ----

    /** 各控制条的隐形碰撞盒:光团 id → 实体 */
    private val videoControlHitBoxes = mutableMapOf<String, Entity>()

    /**
     * 幂等地为每个视频准备点击接收盒。
     *
     * 每帧调用:只为"还没有盒子的视频"新建,已存在的跳过 ——
     * 这样新建视频光团后不需要额外的回调,下一帧自动补上,
     * 又不会重复创建。
     */
    fun ensureVideoControlHitBoxes() {
        val add = addEntity ?: return
        videoControlPanels.keys.forEach { id ->
            if (videoControlHitBoxes.containsKey(id)) return@forEach
            val box = Entity().apply {
                setName("video_control_hitbox_$id")
                components.set(InteractableComponent())
                components.set(
                    CollisionComponent(
                        collisionShape = listOf(
                            ShapeResource.createBox(Vector3(0.14f, 0.10f, 0.04f)),
                        ),
                        physicsMaterial = PhysicsMaterialResource(),
                    )
                )
                enabled = false
            }
            runCatching { add(box) }
            videoControlHitBoxes[id] = box
            android.util.Log.i("liuguang", "video control hitbox created for $id")
        }
    }

    /** 命中的实体是哪个视频的控制条接收盒(含子实体,沿父链找) */
    fun videoControlOwnerOf(target: Entity): String? {
        var cur: Entity? = target
        while (cur != null) {
            videoControlHitBoxes.entries.firstOrNull { it.value == cur }?.let {
                return it.key
            }
            cur = cur.getParent()
        }
        return null
    }

    /** 命中的实体是否是某个视频的控制条 */
    fun isVideoControlPanel(target: Entity): Boolean = videoControlOwnerOf(target) != null

    /** 测试专用:取第一个控制条接收盒(用于跑命中判定) */
    fun videoControlHitBoxForTest(): Entity? =
        videoControlHitBoxes.entries.firstOrNull { it.value.enabled }?.value
            ?: videoControlHitBoxes.values.firstOrNull()

    /**
     * 诊断:打印关闭按钮与视频面板的**碰撞体几何关系**。
     *
     * ══════════════════════════════════════════════════════════════
     * 用来判断「射线会不会先撞到视频面板,导致按钮永远点不到」。
     *
     * 关键几何:
     *   视频面板碰撞盒 = 0.9 × 0.5 × 0.02,中心在面板原点
     *     → z 范围 [-0.01, +0.01](相对面板)
     *   关闭按钮碰撞球 = 半径 0.040,中心在局部 z = 0.03
     *     → z 范围 [0.03-0.04, 0.03+0.04] = [-0.01, +0.07]
     *
     *   **球体的后半部分(z 的 -0.01)正好和面板碰撞盒的前表面(+0.01)重叠**。
     *   射线从前方来,先穿过球的 z=+0.07 球面 —— 理论上先命中球。
     *
     *   但有一个致命细节:按钮是**面板的子实体**。
     *   如果 SDK 在做射线检测时把父子碰撞体当成"同一个物体"合并,
     *   或者子实体的碰撞体在世界空间里的实际位置和预期不一致,
     *   就会出现"看着在按钮上,实际命中面板"。
     *
     * 这个函数把这些值全打出来,方便和真机现象对照。
     * ══════════════════════════════════════════════════════════════
     */
    fun debugCloseButtonGeometry() {
        val btn = videoCloseButtons.entries.firstOrNull() ?: run {
            android.util.Log.w("liuguang", "GEOM: 没有关闭按钮")
            return
        }
        val (id, b) = btn
        val panel = videoPanels[id]
        val bp = b.components[TransformComponent::class.java]
        val pp = panel?.components?.get(TransformComponent::class.java)
        android.util.Log.i(
            "liuguang",
            "GEOM close[$id]: btnLocal=${bp?.position} btnScale=${bp?.scaleVector} " +
                "btnEnabled=${b.enabled} parent=${b.getParent()?.let { runCatching { it.getName() }.getOrNull() }}\n" +
                "GEOM close[$id]: panelPos=${pp?.position} panelScale=${pp?.scaleVector} " +
                "panelEnabled=${panel?.enabled}\n" +
                "GEOM close[$id]: 球R=0.040 球z范围(局部)=[-0.010, +0.070] " +
                "面板z范围(局部)=[-0.010, +0.010] → 球体前伸 0.06m,应先被射线命中",
        )
    }

    /** 刷新所有控制条接收盒的位置 */
    fun syncVideoControlHitBox() {
        videoControlHitBoxes.forEach { (id, box) ->
            val control = videoControlPanels[id]
            if (control == null || !control.enabled) {
                if (box.enabled) box.enabled = false
                return@forEach
            }
            val world = videoControlWorldPos[id] ?: return@forEach
            val tb = box.components[TransformComponent::class.java] ?: return@forEach
            // 播放按钮在控制条左侧:相对控制条中心 -0.25m
            tb.setPosition(Vector3(world.x - 0.25f, world.y, world.z + 0.02f))
            if (!box.enabled) box.enabled = true
        }
    }

    /**
     * 切换**指定视频**的播放/暂停。
     *
     * ⚠️ 不再有"当前视频"的概念 —— 用户要求多视频共存,
     *    所以每次操作都必须明确是哪个视频。
     */
    fun toggleVideoPlayById(memoryId: String) {
        val st = VideoState.of(memoryId)
        st.playing.value = !st.playing.value
        VideoState.activeId.value = memoryId
        android.util.Log.i(
            "liuguang",
            "toggle video $memoryId -> playing=${st.playing.value}",
        )
    }

    // 背景碰撞体:承接"长按空白处"的射线(空白处没有实体,射线打空,手势不触发)
    private var backgroundHitPlane: Entity? = null

    /**
     * 取"往场景加实体"的回调。
     *
     * 供空间网格从存档重建时使用 —— 那条路径不经过 bind(),
     * 需要单独拿到 content.addEntity。
     */
    fun entityAdder(): ((Entity) -> Unit)? = addEntity

    /**
     * 启动空间网格扫描(房间建模)。
     *
     * 用场景里已有的 addEntity 回调,不需要外部再传一次。
     * @return 是否成功启动
     */
    fun startSpatialMesh(): Boolean {
        if (!SpatialRecordPolicy.ENABLED) {
            android.util.Log.i("liuguang", "MESH: startSpatialMesh blocked (recording disabled)")
            return false
        }
        val add = addEntity ?: return false
        SpatialMeshManager.start(add)
        return true
    }

    fun bind(add: (Entity) -> Unit) {
        addEntity = add
        android.util.Log.i(
            "liuguang",
            "scene.bind: clusters=${clusters.size} memories=${MemoryListState.memories.size}",
        )
        if (clusters.isEmpty()) {
            // 用已加载的记忆(MemoryListState 已在 HomeStage 里从存档恢复)创建光团。
            // 首次启动且无存档时这里是空列表 → 场景为空,由用户自己新建。
            android.util.Log.i("liuguang", "bind: creating clusters for ${MemoryListState.memories.size} memories")
            MemoryListState.memories.forEachIndexed { i, mem ->
                // ★ 优先用**存档里保存的世界坐标**,这样用户把光团拖到哪里,
                //   重启后它还在那里 —— 这是「留光」的核心体验。
                //   只有旧数据(没有坐标)才退回"按索引排排站"的默认位置。
                val pos = mem.position() ?: positionForIndex(i)
                android.util.Log.i("liuguang", "bind: cluster $i id=${mem.id} pos=(${pos.x},${pos.y},${pos.z}) fromSaved=${mem.position() != null}")
                // spawnCluster 内部:注入可见性回调 + 挂素材 + 初始 hidden
                val cluster = spawnCluster(pos, mem)
                add(cluster.root)
                clusters += cluster
            }
            android.util.Log.i("liuguang", "bind: clusters created = ${clusters.size}")
            // ★ 创建完之后立刻按"登录 + 已确认进入"定一次可见性。
            //   这一步必须在这里做,而不是只靠 HomeStage 的 LaunchedEffect ——
            //   因为 bind() 是在组合过程中同步执行的,而 LaunchedEffect 要等组合提交后
            //   才跑;中间这段窗口期光团是可见的(实测截图能看到)。
            refreshClusterVisibility()
            // 不再创建"新建"/"设置"两个固定小球:
            // 入口统一到「长按空白处 → 竖向胶囊工具条」,场景更干净(用户要求)。

            // 不可见的背景碰撞平面:只有它能让"点空白处"也能触发空间手势。
            // 不加 ModelComponent → 不渲染;只有 Interactable + Collision,射线命中它,
            // targetedEntity 会指向它,而它不属于任何光团/照片/视频 → 走"空白"分支。
            //
            // ⚠️ 用 backgroundHitPlane == null 判断,不要用 clusters.isEmpty():
            // 场景可能是"用户删光了所有光团"的合法空状态,那时 clusters 也是空,
            // 用 clusters 判断会重复创建多个背景平面,互相叠加遮挡。
            if (backgroundHitPlane == null) {
                backgroundHitPlane = Entity().apply {
                    setName("background_hitplane")
                    components.set(InteractableComponent())
                    components.set(
                        CollisionComponent(
                            // ⚠️ 尺寸要克制:之前是 20×12×20 米(像一个巨型房间), 
                            // 这么大的凸体在每帧射线检测里开销明显,实测拖到 18FPS。
                            // 实际只需要遮住用户正前方的视野范围,4×3 米足够,
                            // 厚度 0.04 米就够(只要射线能撞到一面即可)。
                            collisionShape = listOf(
                                ShapeResource.createBox(Vector3(4f, 3f, 0.04f)),
                            ),
                            physicsMaterial = PhysicsMaterialResource(),
                        )
                    )
                    // 放在视线前方 2 米处:正对用户,往左右上下看也都在范围内
                    components[TransformComponent::class.java]?.setPosition(Vector3(0f, 1.4f, -2f))
                    // 不渲染,只做射线承接
                }
                add(backgroundHitPlane!!)
                android.util.Log.i("liuguang", "background hitplane created (4x3m)")
            }
        }
    }

    /**
     * 按索引算光团摆放位置。
     * 前 5 个用原来那组分列坐标(视觉上最舒服),超过 5 个往后排一行。
     */
    private fun positionForIndex(i: Int): Vector3 {
        return if (i < demoPositions.size) {
            demoPositions[i]
        } else {
            val k = i - demoPositions.size
            Vector3(-0.56f + (k % 5) * 0.28f, 1.0f, -1.5f - (k / 5) * 0.5f)
        }
    }

    // 判断命中目标是不是"空白背景"(不是任何光团/照片/视频/模型)
    fun isBackground(target: Entity?): Boolean {
        val bg = backgroundHitPlane ?: return false
        return target == bg
    }

    /**
     * 背景碰撞平面是 20×12×20 米的大盒子,会把整个场景的射线都截断。
     * 开场 HUD 面板在 z=-1.85,射线会先撞上这个盒子,导致「进入空间」按钮永远点不到。
     * 所以开场期间必须把它关掉,开场结束后再打开(供"长按空白处"使用)。
     */
    /**
     * 控制背景碰撞平面的位置:开场期间把它推到很远处,开场后拉回来。
     *
     * ⚠️ 绝对不能"禁用"它(enabled=false)。
     * 原因是 detectSpatialPointerEvent 只在射线**命中实体**时才回调:
     * 一旦场景里没有可命中实体,所有点击事件都收不到 ——
     * 表现为"整屏点不动"(这是本项目最难查的 bug,已经踩过两次)。
     *
     * 所以开场期间不是禁用,而是挪到 30 米外:
     * 它不再遮挡 HUD 的射线(几何判定用的 z 检查会排除它),
     * 但仍留在场景里当"接住射线"的靶子,保证事件始终能被分发。
     */
    fun setBackgroundHitEnabled(enabled: Boolean) {
        val bg = backgroundHitPlane ?: run {
            android.util.Log.e("liuguang", "setBackgroundHitEnabled($enabled): plane is NULL")
            return
        }
        val pos = if (enabled) Vector3(0f, 1.4f, -2f) else Vector3(0f, 1.4f, -30f)
        bg.components[TransformComponent::class.java]?.setPosition(pos)
        android.util.Log.i("liuguang", "hitplane -> enabled=$enabled pos=(${pos.x},${pos.y},${pos.z})")
    }

    /**
     * 批量显示/隐藏所有光团。
     *
     * ⚠️ 这是光团可见性的**唯一出口**,而且未登录时是不可绕过的:
     *    调用方即使传 visible=true,只要当前没登录,依然会隐藏。
     *
     * 为什么要做成"断言式"而不是老实的 setter:
     *   光团是隐私。之前可见性有多个写入口(endIntro / updateIntro / bind /
     *   这里),顺序不确定就漏了 —— 实测未登录能看到光团。
     *   与其在每个入口都写一遍判断(以后加新入口还会漏),
     *   不如把规则收在这一处:没登录 = 一定不可见。
     *
     * ══════════════════════════════════════════════════════════════
     * ⚠️ 2026-12-12 再修一次:光团在 **LINK START 启动界面**上也出现了。
     *
     *    原因是这只判了"有没有登录",而启动时 `AuthStore.currentUser`
     *    **本来就有值**(上次登录缓存在本地)——所以一进 App 就是"已登录"状态,
     *    光团直接被点亮,和"还在不在确认页"完全无关。
     *    截图实测:LINK START 面板下方飘着 3 个光团。
     *
     *    正确的规则是两个条件的**与**:
     *      ① 已登录(隐私)
     *      ② 已经离开开场/确认页,人在主场景里(场景)
     *    第 ② 条以前由 updateIntro/endIntro 各自处理,但它们只管"光团能不能动",
     *    管不了"该不该显示"。现在统一收到这里。
     *
     *    IntroState.active == true 表示开场/确认页还占着场景 —— 这时必须隐藏。
     * ══════════════════════════════════════════════════════════════
     */
    fun setClustersVisible(visible: Boolean) {
        val loggedIn = AuthState.currentUser.value != null
        // 光团必须在用户**亲手确认进入**之后才能出现。
        //
        // ⚠️ 为什么用 "已确认过" 这个单向开关,而不是只看 IntroState.active:
        //   实测启动瞬间的光团"闪一下"就是这个原因 ——
        //   DisposableEffect 里第一行 IntroState.reset() 会把 active 置成 false,
        //   于是这里误判"已经在场景里了",光团被点亮;
        //   紧接着 intro.begin() 才把 active 设回 true,光团又消失。
        //   一帧的闪现就足以让用户看到"启动界面有光团"。
        //
        //   改用单向开关:只有 walk-in 确认(IntroControl.confirm → enterScene())
        //   才会把它打成 true,启动/重播/回确认页都会重置为 false。
        //   这样任何时序缝隙都不可能露出光团。
        val entered = sceneEntered
        val actual = visible && loggedIn && entered
        if (visible && !loggedIn) {
            android.util.Log.w(
                "liuguang",
                "setClustersVisible(true) 被拒绝:未登录,光团保持隐藏(隐私设计)",
            )
        }
        clusters.forEach { cluster ->
            cluster.root.enabled = actual
            // 标签是光团的子实体,但 enabled 是各自独立的,必须一起改,
            // 否则会出现"光团没了但名字还飘在空中"。
            cluster.setLabelVisible(actual)
        }
        android.util.Log.i(
            "liuguang",
            "setClustersVisible(request=$visible) -> loggedIn=$loggedIn " +
                "entered=$sceneEntered actual=$actual clusters=${clusters.size}",
        )
    }

    /**
     * 用户是否已经**亲手确认进入**主场景。
     *
     * 这是"启动界面不该有光团"的唯一可靠判据:
     *   · 启动 → false(黑幕/隧道/确认页全程 false)
     *   · 点「进入空间」/「登录」→ true
     *   · 重播开场 / 退出登录回确认页 → 重置为 false
     *
     * ⚠️ 不能用 IntroState.active 代替:
     *    它在 DisposableEffect 的 reset() 里会被瞬间置 false,
     *    造成"启动瞬间光团闪一下"。
     */
    private var sceneEntered = false

    /** 供 LightCluster / 外部查询"现在该不该显示光团" */
    fun shouldShowClusters(): Boolean =
        sceneEntered && AuthState.currentUser.value != null

    /**
     * 创建光团的唯一入口。
     *
     * ══════════════════════════════════════════════════════════════
     * 为什么必须收敛成一个工厂函数(2026-12-13):
     *
     *   原来是 4 处各自 `LightCluster(pos, mem)` + 各自决定 enabled:
     *     bind()              第 3559 行
     *     reloadMemoriesForUser 第 3816 行
     *     createMemory()      第 4113 行
     *     syncNearbyFromCloud 第 4276 行
     *
     *   每次新增一个创建点,可见性判断就会漏一次 ——
     *   「未登录能看见光团」「启动界面有光团」两个 bug 都是这么来的。
     *   而且上一轮「别人的视频光团点不开」也是因为某个入口忘了挂素材。
     *
     *   现在把"建实体 + 注入可见性回调 + 挂素材"全部收在这里,
     *   任何新入口都只需要调这一个函数,不可能再漏。
     * ══════════════════════════════════════════════════════════════
     */
    private fun spawnCluster(pos: Vector3, mem: Memory): LightCluster {
        val cluster = LightCluster(pos, mem)
        // 把"该不该显示"的判断注入进去 ——
        // 光团内部的 endIntro/updateIntro 都只问它,不再自己猜。
        cluster.shouldShow = { shouldShowClusters() }
        // 初始可见性:一律从"隐藏"开始,由调用方在装配完成后
        // 统一调用 refreshClusterVisibility() 打开。
        // 这样任何中间时序缝隙里都不会闪出一帧光团。
        cluster.root.enabled = false
        cluster.setLabelVisible(false)
        // 挂素材:以前只有 bind/reload 挂了,syncNearby 漏了 —— 现在统一。
        mem.image?.let { attachPhoto(cluster, it) }
        mem.video?.let { attachVideo(cluster, it) }
        mem.audio?.let { restoreAudio(cluster, mem.id, it) }
        return cluster
    }

    /** 标记"已进入主场景",并立刻刷新光团可见性 */
    fun enterScene() {
        sceneEntered = true
        refreshClusterVisibility()
        android.util.Log.i("liuguang", "scene entered -> clusters visible")
    }

    /** 重新回到开场/确认页:光团必须先藏起来 */
    fun leaveScene() {
        sceneEntered = false
        refreshClusterVisibility()
        android.util.Log.i("liuguang", "scene left -> clusters hidden")
    }

    /**
     * 只按"登录 + 已确认进入"重算一次可见性。
     *
     * 开场结束 / 回到确认页 / 登录态变化时都要调它 ——
     * 这是让上面那两条规则生效的统一触发点。
     */
    fun refreshClusterVisibility() {
        setClustersVisible(AuthState.currentUser.value != null)
    }

    /**
     * 切换账号后重新装载这个账号的光团。
     *
     * ⚠️ 为什么必须有这个函数(2026-12-12 修复):
     *    MemoryListState.initFromStorage 带了 `initialized` 标记,只跑一次,
     *    而且是在组合最开始、**还没登录**时跑的 —— 那时读的是 guest 存档。
     *    结果 cs 登录后场景是空的,必须重启 App 才能看到自己的光团。
     *
     *    这里先清掉场景里现有的光团实体(以及第 0 帧就同步进来的云端光团),
     *    再从当前登录用户的存档重新建一遍。
     *
     * ⚠️ 时序陷阱(当天就踩了,别再踩):
     *    这个函数由 LaunchedEffect(currentUser) 触发,而 LaunchedEffect
     *    可能在 scene.bind() **之前**跑 —— 那时 addEntity 还是 null。
     *    当时的实现先清空 MemoryListState.memories、后判断 addEntity,
     *    于是:列表被清空 → 函数早退 → 没有重建实体 →
     *    bind() 拿到的记忆数是 0 → **用户的光团全部凭空消失**。
     *    现在把"addEntity 是否就绪"放在最前面判断,不做任何破坏性操作。
     */
    fun reloadMemoriesForUser(context: android.content.Context) {
        // ⚠️ 必须先确认场景已 bind,再做任何破坏性操作(顺序不能反)
        val add = addEntity
        if (add == null) {
            android.util.Log.w(
                "liuguang",
                "reloadMemoriesForUser: 场景还没 bind,跳过(交给 bind 自己从存档建)",
            )
            return
        }

        // 1) 拆掉现有的光团实体(不落盘、不 unshare —— 只是在换账号)
        clusters.toList().forEach { c ->
            val id = c.memory.id
            runCatching { c.root.destroy() }
            photoPanels.remove(id)?.let { runCatching { it.destroy() } }
            videoPanels.remove(id)?.let { runCatching { it.destroy() } }
            videoPlayers.remove(id)?.let { runCatching { it.close() } }
            AudioState.controllers.remove(id)?.let { runCatching { it.close() } }
            videoPrepared.remove(id)
            videoCloseButtons.remove(id)?.let { runCatching { it.destroy() } }
            videoControlPanels.remove(id)?.let { runCatching { it.destroy() } }
            videoControlHitBoxes.remove(id)?.let { runCatching { it.destroy() } }
            videoControlWorldPos.remove(id)
        }
        clusters.clear()
        MemoryState.openIds.value = emptySet()

        // 2) 从当前用户存档读光团
        val saved = MemoryStore.load(context)
        MemoryListState.memories.clear()
        MemoryListState.memories.addAll(saved)

        // 3) 重建实体
        MemoryListState.memories.forEachIndexed { i, mem ->
            val pos = mem.position() ?: positionForIndex(i)
            // spawnCluster 统一负责:注入可见性回调 + 挂素材 + 初始 hidden
            val cluster = spawnCluster(pos, mem)
            add(cluster.root)
            clusters += cluster
        }
        // 装配完成后统一刷一次可见性(此时"登录 + 已进入"的规则才生效)
        refreshClusterVisibility()
        android.util.Log.i(
            "liuguang",
            "reloadMemoriesForUser: user=${AuthState.currentUser.value} memories=${MemoryListState.memories.size} clusters=${clusters.size}",
        )
    }

    // 判断目标是否是某个光团的根实体
    fun isCluster(target: Entity): Boolean = clusters.any { it.root == target }

    // 由光团实体找到记忆 id(用于长按菜单)
    fun memoryIdOf(target: Entity): String? =
        clusters.firstOrNull { it.root == target }?.memory?.id

    // 由光团实体找到完整 Memory
    fun memoryOf(target: Entity): Memory? =
        clusters.firstOrNull { it.root == target }?.memory

    /** 按记忆 id 找到光团的根实体(调试广播用;返回 Entity 避免暴露私有类型) */
    fun clusterRootOf(id: String): Entity? = clusters.firstOrNull { it.memory.id == id }?.root

    // 判断点击目标是否是 3D 模型(或其子实体,向上找父链)
    fun isSceneModel(target: Entity): Boolean {
        val m = modelRoot ?: return false
        var cur: Entity? = target
        while (cur != null) {
            if (cur == m) return true
            cur = cur.getParent()
        }
        return false
    }

    // 判断目标是否是照片面板(或其子实体,向上找)
    fun isPhotoPanel(target: Entity): Boolean = findPhotoPanel(target) != null

    // 向上找照片面板实体(照片面板 value 是 Entity)
    private fun findPhotoPanel(target: Entity): Entity? {
        var cur: Entity? = target
        while (cur != null) {
            if (photoPanels.containsValue(cur)) return cur
            cur = cur.getParent()
        }
        return null
    }

    // 照片所属的光团 id(长按照片时,弹菜单操作它)
    fun photoOwnerId(target: Entity): String? {
        val panel = findPhotoPanel(target) ?: return null
        return photoPanels.entries.firstOrNull { it.value == panel }?.key
    }

    // 缩放照片(捏合)
    fun scalePhoto(target: Entity, scaleValue: Float) {
        val panel = findPhotoPanel(target) ?: return
        val t = panel.components[TransformComponent::class.java] ?: return
        val cur = t.scaleVector
        val s = (cur.x * scaleValue).coerceIn(0.2f, 6f)
        t.setScaleVector(Vector3(s, s, s))
    }

    // 拖动照片
    fun movePhoto(target: Entity, dxPx: Float, dyPx: Float, dzPx: Float) {
        val panel = findPhotoPanel(target) ?: return
        val t = panel.components[TransformComponent::class.java] ?: return
        val p = t.position
        val f = 0.0004f
        t.setPosition(Vector3(p.x + dxPx * f, p.y - dyPx * f, p.z + dzPx * f))
    }

    // 按光团 id 显示/隐藏照片
    fun setPhotoVisible(id: String, visible: Boolean) {
        photoPanels[id]?.enabled = visible
    }

    // 判断目标是否是视频面板(或其子实体)
    fun isVideoPanel(target: Entity): Boolean = findVideoPanel(target) != null

    /** 命中的视频面板属于哪个光团(点视频面板时用,只影响这一个视频) */
    fun videoPanelOwnerId(target: Entity): String? {
        val panel = findVideoPanel(target) ?: return null
        return videoPanels.entries.firstOrNull { it.value == panel }?.key
    }

    private fun findVideoPanel(target: Entity): Entity? {
        var cur: Entity? = target
        while (cur != null) {
            if (videoPanels.containsValue(cur)) return cur
            cur = cur.getParent()
        }
        return null
    }

    // 拖动视频
    fun moveVideo(target: Entity, dxPx: Float, dyPx: Float, dzPx: Float) {
        val panel = findVideoPanel(target) ?: return
        // ⚠️ 别人的光团的视频也不能拖(2026-12-13,和光团本体同一规则)
        val ownerId = videoPanels.entries.firstOrNull { it.value == panel }?.key
        if (ownerId != null) {
            val mem = MemoryListState.memories.firstOrNull { it.id == ownerId }
            if (mem != null && !mem.isMine()) return
        }
        val t = panel.components[TransformComponent::class.java] ?: return
        val p = t.position
        val f = 0.0004f
        t.setPosition(Vector3(p.x + dxPx * f, p.y - dyPx * f, p.z + dzPx * f))
    }

    // 缩放视频(捏合)
    fun scaleVideo(target: Entity, scaleValue: Float) {
        val panel = findVideoPanel(target) ?: return
        // ⚠️ 别人的视频也不能缩放(同上)
        val ownerId = videoPanels.entries.firstOrNull { it.value == panel }?.key
        if (ownerId != null) {
            val mem = MemoryListState.memories.firstOrNull { it.id == ownerId }
            if (mem != null && !mem.isMine()) return
        }
        val t = panel.components[TransformComponent::class.java] ?: return
        val cur = t.scaleVector
        val s = (cur.x * scaleValue).coerceIn(0.2f, 6f)
        t.setScaleVector(Vector3(s, s, s))
    }

    // 关闭 3D 模型
    fun closeSceneModel() {
        modelRoot?.enabled = false
    }

    // ---- 视频右上角关闭按钮 ----

    /**
     * 命中的实体是否属于某个视频的关闭按钮。
     *
     * ⚠️ 必须**沿父链向上找**,不能只做 `==` 比较(这里踩过一次):
     *    关闭按钮是一个根实体,下面挂了三个**子实体**:
     *      深色圆钮(disc)、✕ 的两笔(barA / barB)。
     *    射线命中的是这三个子实体之一 —— 它们的碰撞体才是实际被点到的,
     *    而 `videoCloseButtons` 里存的是根实体。
     *
     *    原来写成 `values.any { it == target }`,子实体永远不等于根实体,
     *    于是"点关闭按钮"被当成"点了视频面板" → 只触发播放/暂停,
     *    表现就是**视频关不掉**。
     *
     *    修法和 isSceneModel / findPhotoPanel 保持一致:向上找父链。
     */
    fun isVideoCloseButton(target: Entity): Boolean = findVideoCloseRoot(target) != null

    /** 向上找关闭按钮的根实体 */
    private fun findVideoCloseRoot(target: Entity): Entity? {
        var cur: Entity? = target
        while (cur != null) {
            if (videoCloseButtons.containsValue(cur)) return cur
            cur = cur.getParent()
        }
        return null
    }

    /** 关闭按钮属于哪个光团 */
    fun videoCloseOwnerId(target: Entity): String? {
        val root = findVideoCloseRoot(target) ?: return null
        return videoCloseButtons.entries.firstOrNull { it.value == root }?.key
    }

    /**
     * 测试专用:返回某个关闭按钮的**子实体**(圆钮底)。
     *
     * 用途:模拟器射线点不到实体,无法真机复现"点 ✕"。
     * 这里把子实体交给 isVideoCloseButton 去判,
     * 正好验证"命中子实体也能识别出按钮"这个修复是否生效。
     */
    fun firstVideoCloseChildForTest(): Entity? {
        val root = videoCloseButtons.values.firstOrNull { it.enabled } ?: return null
        return root.getChildren().firstOrNull()
    }

    /**
     * 关闭某个光团的视频。
     *
     * 语义要和"点光团关掉内容"一致:
     * 只关掉视频这一项,不连带把照片/音频/文字窗口一起关掉 ——
     * 用户点的是视频角上的 ✕,期待的就是"这个视频收起来"。
     *
     * 实现上复用 closeVideoOnly(),和 toggleContent 里关视频的分支走同一条路,
     * 保证播放器停止、面板隐藏、按钮一起隐藏,不会留下"看不见还在响"的音频。
     */
    fun closeVideoById(memoryId: String) {
        android.util.Log.i("liuguang", "close video by close button: $memoryId")
        val panel = videoPanels[memoryId]
        videoPlayers[memoryId]?.pause()
        // 只停这一个视频自己的状态
        VideoState.of(memoryId).playing.value = false
        panel?.enabled = false
        videoCloseButtons[memoryId]?.enabled = false
        // 控制条与视频是两件东西,关视频就要一起收,否则会剩一条悬空的进度条。
        // ⚠️ 只收**这一个**视频的控制条,不影响别的视频。
        hideVideoControl(memoryId)
        if (VideoState.activeId.value == memoryId) {
            VideoState.activeId.value = null
        }
    }

    // 演示光团的标签挂载
    fun attachLabel(index: Int, label: Entity) {
        val cluster = clusters.getOrNull(index) ?: return
        // 幂等:已有父节点且就是该光团,不重复挂
        val existingParent = label.getParent()
        if (existingParent == cluster.root) return
        // 名字浮在光团上方:光球半径 0.1,留出足够空气,
        // 否则文字会压在球的边缘上,看起来像贴纸没贴住
        cluster.bindLabel(label)
        // 标签始终面向观察者(billboard)
        label.components.set(LookAtComponent().apply { setViewerAsTarget() })
        cluster.root.addChild(label)
    }

    fun attachSceneModel(root: Entity) {
        val add = addEntity ?: return
        root.components.set(InteractableComponent())
        root.components.set(
            CollisionComponent(
                collisionShape = listOf(ShapeResource.createBox(Vector3(1f, 1f, 1f))),
                physicsMaterial = PhysicsMaterialResource(),
            )
        )
        root.components[TransformComponent::class.java]?.setPosition(Vector3(0.7f, 1.0f, -1.8f))
        root.components[TransformComponent::class.java]?.setScaleVector(Vector3(0.1f, 0.1f, 0.1f))
        root.enabled = false
        add(root)
        modelRoot = root
    }

    fun moveModel(dxPx: Float, dyPx: Float, dzPx: Float) {
        val root = modelRoot ?: return
        if (!root.enabled) return
        val t = root.components[TransformComponent::class.java] ?: return
        val p = t.position
        val f = 0.0004f
        t.setPosition(Vector3(p.x + dxPx * f, p.y - dyPx * f, p.z + dzPx * f))
    }

    // 拖动光团(按实体),实现"想放哪拖到哪"
    fun moveCluster(target: Entity, dxPx: Float, dyPx: Float, dzPx: Float) {
        val cluster = clusters.firstOrNull { it.root == target } ?: return
        // ══════════════════════════════════════════════════════════════
        // ⚠️ 所有权校验(2026-12-13):**别人的光团不能拖动**
        //
        // 用户要求:「别人放置的光团,不能改变它的位置」
        //
        // 为什么这条必须加在**动作层**而不是只藏 UI:
        //   拖动没有"按钮"可藏 —— 它是对着实体直接拖。
        //   但光团一旦能被拖动,就等于:
        //     · 别人公开的光团可以被挪到任意位置(篡改了"记忆发生的地点")
        //     · 而「留光」的核心卖点就是"留在真实发生的地方",
        //       位置被改掉,这个承诺就不成立了
        //     · 而且位置会被 flushClusterPositions 写回本地存档
        //       (虽然是别人的光团,本地副本位置也变了)
        //
        // 所以这里直接拒绝,并打一条日志(连续拖动会刷屏,所以只打一次)。
        if (!cluster.memory.isMine()) {
            if (otherClusterDragWarned.add(cluster.memory.id)) {
                android.util.Log.w(
                    "liuguang",
                    "拒绝拖动别人的光团: ${cluster.memory.id} 属于 " +
                        "${cluster.memory.ownerName()},不是当前用户" +
                        "(${AuthState.currentUser.value})",
                )
            }
            return
        }
        val t = cluster.root.components[TransformComponent::class.java] ?: return
        val p = t.position
        val f = 0.0004f
        t.setPosition(Vector3(p.x + dxPx * f, p.y - dyPx * f, p.z + dzPx * f))
    }

    /**
     * 已经警告过"拖动别人光团"的 id 集合。
     *
     * 拖动是每帧都触发的高频事件,如果每次都打日志会刷屏到看不见别的信息。
     * 用这个集合保证每个光团只警告一次 —— 排查时知道"被拒过"就够了。
     */
    private val otherClusterDragWarned = mutableSetOf<String>()

    fun scaleModel(scaleValue: Float) {
        val root = modelRoot ?: return
        if (!root.enabled) return
        modelScale = (modelScale * scaleValue).coerceIn(0.05f, 30f)
        root.components[TransformComponent::class.java]?.setScaleVector(Vector3(modelScale, modelScale, modelScale))
    }

    /** 加载光团的音频(新建和重启恢复都走这里,避免两份逻辑) */
    private fun restoreAudio(cluster: LightCluster, id: String, audio: String) {
        try {
            val a = AudioResource.load("audio_$id", "asset://$audio", LoadType.FROM_ASSETS)
            val controller = cluster.root.playAudio(a)
            controller.setLoop(true)
            controller.setVolume(AudioState.volume.value)
            controller.pause() // 先暂停,等用户点播放
            AudioState.controllers[id] = controller
        } catch (e: Exception) {
            android.util.Log.e("liuguang", "loadAudio failed: ${e.message}")
        }
    }

    // 新建光团:标题 + 内容 + 素材自由组合
    fun createMemory(
        titleText: String, contentText: String, nameText: String,
        image: String?, audio: String?, model: String?, video: String?,
        isPublic: Boolean = false,
        idOverride: String? = null,
    ) {
        val add = addEntity ?: return
        val now = System.currentTimeMillis()
        val id = idOverride ?: ("u" + (now % 100000))
        val title = titleText
        val quote = contentText
        val name = nameText
        // ⚠️ 时间是**创建那一刻的真实日期时间**,不是写死的"刚刚"。
        // 之前硬编码 "刚刚",导致所有光团打开都显示"刚刚",完全没有时间感 ——
        // 而"什么时候留下的这一刻"正是记忆的重要组成部分。
        val time = formatMemoryTime(now)
        // ⚠️ 先把位置算出来,再写进 Memory。
        // 之前是"位置不落盘、靠创建顺序推算",导致用户拖到哪个位置重启后全丢。
        // 现在坐标随 Memory 一起存,重启后能回到原处。
        //
        // 再套一层避让:自己连放两个也要错开,而且云端已经在这个位置放了别人的光团时,
        // 自己的新光团也要让开 —— 否则一建出来就叠在别人的球上。
        val position = avoidOverlap(positionForIndex(clusters.size))
        val memory = Memory(
            id, title, time, quote, name = name,
            image = image, audio = audio, model = model, video = video,
            posX = position.x, posY = position.y, posZ = position.z,
            createdAt = now,
            source = SOURCE_MINE,
            isPublic = isPublic,
            // 主人 = 当前登录用户;未登录时为空(表示"无主",谁都不能改)。
            //
            // ⚠️ 2026-12-13 修正上一轮的过度收紧:
            //   上一版为了让"归属明确",在未登录时**直接 return 拒绝创建**,
            //   结果用户反馈「现在我新建不出光团了」——
            //   因为「记录空间」是**允许未登录使用**的功能,登录只是为了分享和看别人的。
            //
            //   真正的安全不需要靠"禁止创建"来保证,而是靠判定函数:
            //     · ownerName() 只在 owner 非空时返回值,空则 null(身份未知)
            //     · isMine()   遇到 null 一律 false(谁都不能改/删/改可见性)
            //   所以无主光团是**安全的**:本人能看,别人改不了,也不会被谁"认领"。
            //
            //   云端上传时由服务器按 token 记录 owner,未登录没有 token → 传不上去,
            //   从另一个方向也堵住了。
            //
            // ⚠️ 另外要防"两套登录态不一致":AuthState 是内存态(驱动 UI 重组),
            //   AuthStore 是持久态(存档 key、云端 token 都用它)。
            //   正常流程两者同步,但为稳妥起见,内存态为空时**再问一次持久态**,
            //   避免"其实已登录、但内存还没同步"导致光团被记成无主。
            owner = AuthState.currentUser.value
                ?: appContext?.let { AuthStore.currentUser(it) }
                ?: "",
        )
        MemoryListState.memories.add(memory)
        // spawnCluster 统一负责:注入可见性回调 + 挂素材(新建时素材由参数给出,
        // 所以这里传的 memory 已经带了,spawnCluster 会按 memory 的字段挂)
        val cluster = spawnCluster(position, memory)
        add(cluster.root)
        clusters += cluster
        // 新建完成后按当前规则刷一次可见性
        refreshClusterVisibility()
        // 关键:新建后立刻落盘,否则重启就丢
        persistToStorage()
        // 新光团的标签由 HomeStage 里的 LaunchedEffect(memories.size) 在下一帧补挂
        // ---- 公开光团上传云端 ----
        // 用户要求「真正写在云端」:这里把公开光团推到服务器,
        // 别的账号在相同位置就能拉到。私密光团由 CloudApi 内部拦掉,不会上传。
        if (isPublic) {
            appContext?.let { CloudApi.shareMemory(it, memory) }
        }
    }

    /**
     * 修改已有光团的内容(菜单 → 修改)。
     *
     * 和新建的区别:
     *   - **保留 id 和位置**(位置是这个光团的灵魂,改内容不能让它跑掉)
     *   - 素材可以替换或清空
     *   - 公开/私密可以改
     *
     * 实现要点:重建该光团的照片/视频/音频挂载,因为素材可能换了。
     * 旧的要先拆掉,否则会叠在一起。
     */
    fun updateMemory(
        id: String, title: String, quote: String, name: String,
        image: String?, audio: String?, model: String?, video: String?,
        isPublic: Boolean,
    ) {
        val idx = MemoryListState.memories.indexOfFirst { it.id == id }
        if (idx < 0) return
        val old = MemoryListState.memories[idx]
        // ⚠️ 所有权校验(2026-12-12)。这是**最后一道闸门**,必须放在最前面:
        //    改别人的光团不只是本地改坏,updateMemory 末尾还会把它
        //    **重新上传到云端**(公开的会 shareMemory),等于篡改对方的记忆。
        //    UI 已经藏掉按钮了,但底层不能依赖 UI。
        if (!old.isMine()) {
            android.util.Log.w(
                "liuguang",
                "拒绝 updateMemory: $id 属于 ${old.ownerName()}," +
                    "不是当前用户(${AuthState.currentUser.value})",
            )
            return
        }
        val cluster = clusters.firstOrNull { it.memory.id == id }

        // 1) 先把这个光团当前打开的内容收起来,避免改完后还挂着旧素材
        if (cluster != null) setClusterOpen(cluster, false)

        // 2) 更新数据(保留 id 和坐标)
        val updated = old.copy(
            title = title,
            quote = quote,
            name = name,
            image = image,
            audio = audio,
            model = model,
            video = video,
            isPublic = isPublic,
        )
        MemoryListState.memories[idx] = updated
        cluster?.memory = updated

        // 3) 素材变化:先清掉旧的,再按新的挂
        if (cluster != null) {
            clearClusterMedia(cluster)
            image?.let { attachPhoto(cluster, it) }
            video?.let { attachVideo(cluster, it) }
            audio?.let { restoreAudio(cluster, id, it) }
        }

        persistToStorage()
        // ---- 修改后同步云端 ----
        // 三种情况:
        //   公开 → 公开:重新上传(内容变了)
        //   公开 → 私密:从云端下线(别人不该再看到)
        //   私密 → 公开:上传
        val ctx = appContext
        if (ctx != null) {
            if (updated.isPublic) {
                CloudApi.shareMemory(ctx, updated)
            } else if (old.isPublic) {
                CloudApi.unshareMemory(ctx, updated.id)
            }
        }
    }

    /**
     * 从云端同步"别人留下的公开光团"。
     *
     * 这些光团会被放进 MemoryListState,但**不写入本地存档** ——
     * 它们的真身在云端,本地只是这一次会话的显示副本。
     * 理由:
     *   - 如果落盘,别的账号登录时会看到上一个账号缓存的地图光团(串号);
     *   - 云端数据随时会变,缓存没有意义。
     *
     * 所以实现上:
     *   1. 先移除上次同步进来的 MAP 类光团(幂等);
     *   2. 拉新的,塞进列表,并在场景里建对应光团。
     *
     * ⚠️ 失败处理:断网/服务器挂了 → 回调收到空列表 → 只清掉旧的地图光团,
     *    自己留下的光团完全不受影响。App 永远可用。
     */
    fun syncNearbyFromCloud(context: android.content.Context) {
        // 以用户当前视线位置为圆心,半径 8 米。
        // 8 米足够覆盖"同一个房间 + 走廊",又不至于把整栋楼的都拉过来。
        CloudApi.fetchNearby(context, 0f, 1.4f, -1.8f, 8f) { remote ->
            // ⚠️ remote == null 表示**请求失败**(网络超时/断网),不是"云端是空的"。
            //   (2026-12-13 真机实测修复:头显 WiFi 间歇性超时,原来失败也回调空列表,
            //    把已经显示出来的别人的光团全清掉了 —— 表现为"test 号看不见别人的光团"。)
            //
            //   正确行为:失败时**保留**现有地图光团,只打日志。网络恢复后下次同步会更新。
            if (remote == null) {
                // ⚠️ 同步失败保旧数据,但**刚删过的必须移除**(2026-12-13 用户实测反馈):
                //   "cs 删光了但 test 还看见" —— 删除是用户主动操作,
                //   它的消失必须即时,不能因为网络超时在场景里挂几十秒。
                //   所以失败分支也要把 recentlyDeletedIds 里的光团从场景移除。
                val now = System.currentTimeMillis()
                recentlyDeletedIds.entries.removeAll { now - it.value > 60_000L }
                var removedNow = 0
                recentlyDeletedIds.keys.forEach { delId ->
                    clusters.firstOrNull { it.memory.id == delId }?.let {
                        removeClusterQuiet(it)
                        removedNow++
                    }
                    MemoryListState.memories.removeAll { it.id == delId }
                }
                android.util.Log.w(
                    "liuguang",
                    "cloud nearby FAILED (timeout/offline) — keep existing map orbs " +
                        "(count=${MemoryListState.memories.count { it.source == SOURCE_MAP }}), " +
                        "but removed $removedNow recently-deleted orbs from scene",
                )
                return@fetchNearby
            }
            android.util.Log.i("liuguang", "cloud nearby: ${remote.size} orbs")
            // ══════════════════════════════════════════════════════════════
            // ⚠️ 必须 post 到**下一帧**再做列表变更(2026-12-13 修复崩溃)
            //
            // 崩溃日志:
            //   java.lang.IllegalStateException:
            //   Unsupported concurrent change during composition.
            //   A state object was modified by composition as well as
            //   being modified outside composition.
            //
            // 原因:fetchNearby 的回调跑在主线程,而它内部会**同步**修改
            //   MemoryListState.memories(mutableStateListOf)。
            //   如果这个回调恰好落在 Compose 正在组合 attachments 的那一帧里,
            //   就变成"组合过程中修改了它正在读的状态" —— Compose 直接抛异常。
            //
            //   表现:登录后拉到云端光团的瞬间 App 直接崩掉,
            //   用户看不到任何光团(所以被误报成"光团没显示")。
            //
            // 修法:用 Handler.post 推到当前帧之后执行。
            //   此时组合已经提交完成,改 state 是安全的,会触发一次正常重组。
            // ══════════════════════════════════════════════════════════════
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                applyRemoteOrbs(remote)
            }
        }
    }

    /**
     * 给要显示的光团找一个不和现有光团重叠的位置。
     *
     * ══════════════════════════════════════════════════════════════
     * 为什么需要(2026-12-13):
     *   用户反馈「其他用户放在一个地方,我用另一个号看的时候不对」。
     *
     *   共享空间里,不同账号很容易在**同一个位置**各放一团
     *   (比如都放在房间中央、都用默认落点)。
     *   云端光团原来直接用服务器坐标,于是两个球完全重叠成一个:
     *     · 视觉上只看到一团,以为"别人的光团没同步"
     *     · 点它永远只命中先加入的那个,另一个点不到
     *     · 标签文字也叠在一起,糊成一团
     *
     * 做法:
     *   和已占用的位置比,距离小于 MIN_GAP 就沿一个圆弧错开,
     *   每次转 60°、半径递增,最多试 12 次。这样既保留"大致在那个位置"的语义,
     *   又保证彼此可见可点。
     *
     * ⚠️ 只改**显示位置**,不改 Memory 里存的原始坐标 ——
     *    原始坐标是用户真实的放置点,不能因为显示需要就被覆盖。
     * ══════════════════════════════════════════════════════════════
     */
    private fun avoidOverlap(target: Vector3): Vector3 {
        // 两个光团中心之间至少留 0.30m(球半径 0.1m×2 + 标签余量)
        val minGap = 0.30f
        val occupied = clusters.mapNotNull {
            it.root.components[TransformComponent::class.java]?.position
        }
        fun tooClose(p: Vector3): Boolean = occupied.any { o ->
            val dx = p.x - o.x
            val dy = p.y - o.y
            val dz = p.z - o.z
            dx * dx + dy * dy + dz * dz < minGap * minGap
        }
        if (!tooClose(target)) return target

        // 找一个空位:绕竖直轴转圈,半径从 0.35m 起逐步加大
        for (step in 1..12) {
            val ring = ((step + 1) / 2)              // 1,1,2,2,3,3...
            val radius = 0.35f * ring
            val angle = (step * 60f) * (Math.PI / 180.0)
            val cand = Vector3(
                target.x + (radius * kotlin.math.cos(angle)).toFloat(),
                // 纵向也轻微错开,避免一排完全同高显得像复制品
                target.y + (((step % 3) - 1) * 0.05f),
                target.z + (radius * kotlin.math.sin(angle)).toFloat(),
            )
            if (!tooClose(cand)) {
                android.util.Log.i(
                    "liuguang",
                    "avoidOverlap: (${target.x},${target.y},${target.z}) -> " +
                        "(${cand.x},${cand.y},${cand.z}) step=$step",
                )
                return cand
            }
        }
        // 实在找不到(光团极多):返回原坐标,至少不丢数据
        android.util.Log.w("liuguang", "avoidOverlap: no free slot, keep original")
        return target
    }

    /**
     * 把云端拉到的光团并入场景(必须在组合之外的时机调用)。
     *
     * 幂等:先清掉上次同步的地图光团,再添加新的。
     */
    /**
     * 用云端数据**全量重建**场景光团(云端为准,包括位置)。
     *
     * ══════════════════════════════════════════════════════════════
     * 用户明确要求(2026-12-13):
     *   「我需要全部光团以云端为准,包括光团的位置」
     *
     * 语义变化(重要,别回退):
     *   · **全部公开光团** —— 自己的和别人的 —— 都以云端数据为准
     *   · 位置、内容、素材一律用服务器返回值,本地一律让路
     *   · 本地存档只保留**私密光团**(它们从不上传,云端也没有)
     *
     * 为什么这样改:
     *   真机实测发现归属混乱的根源是"本地和云端两份数据互相打架":
     *     · 本地拖过的位置 vs 云端分享时的位置 —— 谁对?
     *     · 重装后本地丢了,云端还在 —— 恢复谁?
     *   用户拍板:**云端是唯一事实源(single source of truth)**。
     *   私密光团是唯一例外(架构上就不上传,自然以本地为准)。
     * ══════════════════════════════════════════════════════════════
     */
    /**
     * 最近删除的公开光团 id → 删除时间戳。
     *
     * ⚠️ 防「删了又出现」(2026-12-13 真机实测):
     *   unshare 是异步请求,30 秒周期同步可能赶在服务器处理前拉取,
     *   nearby 里仍含这颗光团 → 全量重建把它复活。
     *   同步时跳过 60 秒内删过的 id,给 unshare 留出到达时间。
     */
    private val recentlyDeletedIds = mutableMapOf<String, Long>()

    /** 最近一次云端删除失败的提示(非 null 时 UI 可显示;成功删除会清空) */
    val lastDeleteError = androidx.compose.runtime.mutableStateOf<String?>(null)

    private fun applyRemoteOrbs(remote: List<Memory>) {
            // ── 第 0 步:过滤"我刚删过的"光团(2026-12-13 修「删了又出现」)──
            //
            //   竞态:删除时 unshare 是异步发的,30 秒周期同步可能赶在
            //   服务器处理完成**之前**拉取 —— nearby 里仍含这颗光团,
            //   全量重建会把它复活。
            //
            //   修法:删除时记录 id + 时间戳,60 秒内同步一律跳过它们
            //   (60 秒足够 unshare 在最坏网络下到达服务器)。
            //   过期条目顺手清掉,集合不会无限增长。
            val now = System.currentTimeMillis()
            recentlyDeletedIds.entries.removeAll { now - it.value > 60_000L }
            val filtered = remote.filter { m ->
                if (recentlyDeletedIds.containsKey(m.id)) {
                    android.util.Log.i("liuguang", "sync: skip ${m.id} (recently deleted, unshare in flight)")
                    false
                } else true
            }

            // ── 第 1 步:把所有"公开的"光团全部拆掉(自己的+别人的都是云端权威)──
            //
            //   判据用 isPublic,不用 source:
            //     本地的 source 可能是 mine(自己建的)也可能被同步改过,
            //     但只要是公开的,它的权威数据就在云端。
            //   私密的(source=mine, isPublic=false)不在云端,必须保留。
            val removedIds = mutableListOf<String>()
            val iter = MemoryListState.memories.iterator()
            while (iter.hasNext()) {
                val m = iter.next()
                if (m.isPublic && !recentlyDeletedIds.containsKey(m.id)) {
                    clusters.firstOrNull { it.memory.id == m.id }?.let { removeClusterQuiet(it) }
                    iter.remove()
                    removedIds.add(m.id)
                }
            }
            if (removedIds.isNotEmpty()) {
                android.util.Log.i("liuguang", "sync: removed ${removedIds.size} public orbs (cloud is source of truth)")
            }

            // ── 第 2 步:按云端数据原样重建(位置用服务器坐标,**不做避让**)──
            //
            //   ⚠️ 去掉了 avoidOverlap:用户要求"位置以云端为准"。
            //     如果自己的和别人的光团在云端就是同一坐标,
            //     那就让他们重叠 —— 那是数据的真实样子。
            //     (归属区分靠标签/我的页,不靠挪位置。)
            remote.forEach { mem ->
                val pos = mem.position() ?: return@forEach
                // 云端坐标原样写入(不避让、不覆盖)
                MemoryListState.memories.add(mem.copy(posX = pos.x, posY = pos.y, posZ = pos.z))
                val cluster = spawnCluster(pos, mem)
                addEntity?.invoke(cluster.root)
                clusters += cluster
                android.util.Log.i(
                    "liuguang",
                    "cloud orb ${mem.id} (${mem.ownerName()}): " +
                        "pos=(${pos.x},${pos.y},${pos.z}) mine=${mem.isMine()} " +
                        "image=${mem.image != null} video=${mem.video != null} " +
                        "audio=${mem.audio != null} model=${mem.model != null}",
                )
            }

            // ── 第 3 步:落盘 ──
            //
            //   现在云端数据(自己的公开光团+别人的公开光团)都进列表了。
            //   存档会包含:私密光团 + 全部公开光团的云端快照。
            //   下次启动 bind() 先用存档恢复,再被一次同步覆盖成最新 —— 一致。
            persistToStorage()
            android.util.Log.i(
                "liuguang",
                "sync: rebuilt ${remote.size} orbs from cloud (source of truth), total memories=${MemoryListState.memories.size}",
            )

            // ── 第 4 步:刷新可见性 ──
            // (云端光团是异步到达的,可能在开场动画期间到达 —— 那时必须保持隐藏)
            refreshClusterVisibility()
    }

    /**
     * 删除光团但不触发云端 unshare。
     *
     * 用于"清掉上次同步进来的地图光团":它们本来就是别人的,
     * 我们无权也不应该替对方下线。
     */
    private fun removeClusterQuiet(cluster: LightCluster) {
        val id = cluster.memory.id
        runCatching {
            cluster.root.destroy()
            clusters.remove(cluster)
            photoPanels.remove(id)?.let { runCatching { it.destroy() } }
            videoPanels.remove(id)?.let { runCatching { it.destroy() } }
            videoPlayers.remove(id)?.let { runCatching { it.close() } }
            AudioState.controllers.remove(id)?.let { runCatching { it.close() } }
            AudioState.playingIds.value = AudioState.playingIds.value - id
            AudioState.positions.remove(id)
            AudioState.durations.remove(id)
            // ★ 以下三样是 2026-12-12 补的:
            //   原来只清了面板/播放器,漏了关闭按钮、控制条、控制条碰撞盒 ——
            //   它们在场景里是**独立实体**,不随 cluster.root.destroy() 消失,
            //   于是重新同步时新旧两套按钮会叠在一起(表现为"按钮越来越多")。
            videoPrepared.remove(id)
            videoCloseButtons.remove(id)?.let { runCatching { it.destroy() } }
            videoControlPanels.remove(id)?.let { runCatching { it.destroy() } }
            videoControlHitBoxes.remove(id)?.let { runCatching { it.destroy() } }
            videoControlWorldPos.remove(id)
        }
    }

    /** 拆掉某个光团已挂载的照片/视频/音频(修改素材前调用) */
    private fun clearClusterMedia(cluster: LightCluster) {        val id = cluster.memory.id
        photoPanels.remove(id)?.let { runCatching { it.destroy() } }
        videoPlayers.remove(id)?.let { runCatching { it.close() } }
        videoPanels.remove(id)?.let { runCatching { it.destroy() } }
        videoPrepared.remove(id)
        AudioState.controllers.remove(id)?.let { runCatching { it.close() } }
        AudioState.playingIds.value = AudioState.playingIds.value - id
    }

    /**
     * 只切换某个光团的公开/私密状态(「我的」页里的快捷开关)。
     *
     * 比 updateMemory 轻量得多:不动素材、不重建挂载,只改一个布尔值,
     * 所以可以做成列表里"点一下就切"的交互。
     */
    fun toggleMemoryPublic(id: String) {
        val idx = MemoryListState.memories.indexOfFirst { it.id == id }
        if (idx < 0) return
        val old = MemoryListState.memories[idx]
        // ══════════════════════════════════════════════════════════════
        // ⚠️ 所有权校验(2026-12-12)—— 用户点名的就是这条:
        //    「如果是 test 光团,cs 账号下是看不见可改私密的」
        //
        //    这个函数把可见性翻转,并且**立刻同步云端**:
        //      私密 → 公开:调 shareMemory,把**别人的**光团上传出去
        //      公开 → 私密:调 unshareMemory,把**别人的**光团从云端下线
        //    两种都是严重越权:
        //      前者泄露了别人的隐私(别人本来只想在本地留着),
        //      后者让别人公开的光团凭空消失。
        //    而且服务器端只校验 token 属于谁 —— 这里用的是 cs 的 token,
        //    传的是 test 的光团 id,服务器按 token 记 owner,
        //    等于"cs 把一团内容存成了自己的"。必须在客户端拦住。
        // ══════════════════════════════════════════════════════════════
        if (!old.isMine()) {
            android.util.Log.w(
                "liuguang",
                "拒绝 toggleMemoryPublic: $id 属于 ${old.ownerName()}," +
                    "不是当前用户(${AuthState.currentUser.value})",
            )
            return
        }
        val updated = old.copy(isPublic = !old.isPublic)
        MemoryListState.memories[idx] = updated
        clusters.firstOrNull { it.memory.id == id }?.memory = updated
        persistToStorage()
        // ---- 同步到云端 ----
        // 改成公开 → 上传,让别人能看到;
        // 改成私密 → 从云端下线,别人立刻看不到了。
        // 这两个动作都在后台线程,失败也不影响本地状态。
        val ctx = appContext
        if (ctx != null) {
            if (updated.isPublic) {
                CloudApi.shareMemory(ctx, updated)
            } else {
                CloudApi.unshareMemory(ctx, updated.id)
            }
        }
        android.util.Log.i(
            "liuguang",
            "toggle public: $id -> ${updated.isPublic} (cloud synced)",
        )
    }

    /**
     * 光团被拖动后,把新坐标写回 [MemoryListState.memories] 并落盘。
     *
     * 为什么需要:用户拖动光团"想放哪就放哪",这个位置必须存下来,
     * 否则重启后光团回到默认位 —— 那"把光团留在真实位置"就失去意义了。
     *
     * ⚠️ 性能考虑:拖动是高频事件(每帧都可能触发),
     * 不能每帧都写 SharedPreferences(会明显卡顿)。
     * 所以拆成两步:
     *   - [markClusterMoved]:拖动中只标记"脏了",不落盘
     *   - [flushClusterPosition]:真正写盘,由延迟任务在拖动停下后触发
     */
    private val movedClusters = mutableSetOf<Entity>()
    private var flushScheduled = false

    /** 拖动中调用:只标记,不落盘 */
    fun markClusterMoved(target: Entity) {
        movedClusters.add(target)
        if (flushScheduled) return
        flushScheduled = true
        // 400ms 后再落盘:覆盖"持续拖动"的过程,避免每帧写盘;
        // 用户松手后最多 400ms 内位置就存好了。
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            flushScheduled = false
            flushClusterPositions()
        }, 400L)
    }

    /** 把所有移动过的光团坐标一次性写回 + 落盘 */
    private fun flushClusterPositions() {
        if (movedClusters.isEmpty()) return
        var changed = false
        movedClusters.forEach { target ->
            val cluster = clusters.firstOrNull { it.root == target } ?: return@forEach
            // ⚠️ 别人的光团不写回位置(2026-12-13)。
            //    这是拖动校验的**第二道防线**:moveCluster 已经拒绝了拖动,
            //    但万一有别的路径把实体标记成"已移动"(比如未来的新入口),
            //    这里也不允许改别人的坐标 —— 位置是记忆的一部分。
            if (!cluster.memory.isMine()) return@forEach
            val p = cluster.root.components[TransformComponent::class.java]?.position ?: return@forEach
            val idx = MemoryListState.memories.indexOfFirst { it.id == cluster.memory.id }
            if (idx < 0) return@forEach
            val old = MemoryListState.memories[idx]
            if (old.posX == p.x && old.posY == p.y && old.posZ == p.z) return@forEach
            val updated = old.copy(posX = p.x, posY = p.y, posZ = p.z)
            MemoryListState.memories[idx] = updated
            cluster.memory = updated
            android.util.Log.i("liuguang", "pos saved: ${old.id} -> (${p.x},${p.y},${p.z})")
            changed = true
            // ★ 位置推回云端(2026-12-13,配合「全部光团以云端为准」):
            //   既然云端是唯一事实源,自己拖动自己的公开光团后,
            //   必须把新位置推上去 —— 否则下次同步又被云端旧位置覆盖回去。
            //   私密光团不上传(云端没有它,本地位置就是权威)。
            if (updated.isPublic) {
                appContext?.let { CloudApi.shareMemory(it, updated) }
                android.util.Log.i("liuguang", "pos pushed to cloud: ${updated.id}")
            }
        }
        movedClusters.clear()
        if (changed) persistToStorage()
    }

    /** 立即保存某个光团的当前位置(用于"确认放置"这类一次性场景) */
    fun persistClusterPosition(target: Entity) {
        movedClusters.add(target)
        flushClusterPositions()
    }

    /** 把当前记忆列表落盘(增删改后都要调) */
    private fun persistToStorage() {
        val ctx = appContext ?: return
        MemoryListState.persist(ctx)
    }

    /**
     * 供外部(空间扫描完成后)落盘记忆列表。
     *
     * 为什么单独公开一个:空间扫描绑定到光团时,要更新 Memory.roomMesh
     * 并立即落盘,但 persistToStorage 是 private。
     */
    fun persistMemories() {
        persistToStorage()
    }

    /**
     * 更新某个光团的 Memory 引用(不改实体,只改数据)。
     *
     * 供空间扫描绑定使用:把 roomMesh 字段写进场景里的 cluster.memory,
     * 让后续判断(如内容窗口是否显示「进入空间」)能立即读到新值。
     */
    fun updateClusterMemory(id: String, updated: Memory) {
        clusters.firstOrNull { it.memory.id == id }?.memory = updated
    }

    // 在光团旁显示一张照片(3D 贴图平面,独立加到场景根,默认隐藏,点开光团才显示)
    private fun attachPhoto(cluster: LightCluster, imagePath: String) {
        try {
            val add = addEntity ?: return
            // 绝对路径(file)用 FROM_STORAGE;assets 相对路径用 FROM_ASSETS
            val isStorage = imagePath.startsWith("/") || imagePath.startsWith("file:")
            val tex = if (isStorage) {
                TextureResource.load(imagePath, LoadType.FROM_STORAGE)
            } else {
                TextureResource.load(imagePath, LoadType.FROM_ASSETS)
            }
            val mat = UnlitMaterial.create().apply {
                setBaseColor(Color4.WHITE)
                setBaseColorTexture(tex)
            }
            val mesh = MeshResource.createPlane(0.6f, 0.4f, 0.0f)
            val panel = Entity().apply {
                setName("photo_panel")
                components.set(ModelComponent(mesh, mat))
                components.set(InteractableComponent())
                components.set(
                    CollisionComponent(
                        collisionShape = listOf(ShapeResource.createBox(Vector3(0.6f, 0.4f, 0.02f))),
                        physicsMaterial = PhysicsMaterialResource(),
                    )
                )
                // 始终面向观察者(billboard)
                components.set(LookAtComponent().apply { setViewerAsTarget() })
                // 默认隐藏,点开光团才显示
                enabled = false
            }
            // 照片独立加到场景根,位置 = 光团位置 + 上方偏左(错开视频)
            val clusterPos = cluster.root.components[TransformComponent::class.java]?.position ?: Vector3.ZERO
            panel.components[TransformComponent::class.java]?.setPosition(
                Vector3(clusterPos.x - 0.4f, clusterPos.y + 0.22f, clusterPos.z + 0.05f)
            )
            add(panel)
            photoPanels[cluster.memory.id] = panel
        } catch (e: Exception) {
            android.util.Log.e("liuguang", "attachPhoto failed: ${e.message}")
        }
    }

    // 在光团旁显示一段视频(3D 平面,CypressMediaPlayer + VideoPlayerComponent)
    // VideoMaterial 构造器在 Kotlin metadata 里是 internal,字节码 public → 用反射创建绕过限制
    private fun attachVideo(cluster: LightCluster, videoPath: String) {
        val TAG = "liuguang"
        try {
            val add = addEntity ?: return
            val player = CypressMediaPlayer()
            // 注册回调:onPrepared 里标记已准备好
            player.registerCypressMediaPlayerCallback(object : CypressMediaPlayerCallback {
                override fun onPrepared() {
                    videoPrepared[cluster.memory.id] = true
                    // 时长写进这个视频**自己**的状态
                    VideoState.of(cluster.memory.id).durationMs.value = player.getDuration()
                    // 如果光团已打开,自动开始播放
                    if (MemoryState.openIds.value.contains(cluster.memory.id)) {
                        player.play()
                        VideoState.of(cluster.memory.id).playing.value = true
                    }
                }
                override fun onStarted() {}
                override fun onPaused() {}
                override fun onStopped() {}
                override fun onCompleted() {}
                override fun onSeekToCompleted() {
                    // 不在这里覆盖 positionMs(getCurrentPosition 可能还是旧值),等 seek 桥接的兜底延迟恢复
                }
                override fun onError(error: com.pico.spatial.core.ecs.video.CypressMediaPlayerErrorCode) {
                    android.util.Log.e(TAG, "video onError: $error")
                }
                override fun onVideoSizeChanged(width: Int, height: Int) {}
            })
            val url = if (videoPath.startsWith("videos/")) videoPath else videoPath.removePrefix("asset://")
            // 用 AssetFileDescriptor 加载 assets 里的视频(asset:// 协议 CypressMediaPlayer 不支持,报 ERROR_IO)
            val ctx = appContext
            if (ctx != null && url.startsWith("videos/")) {
                val afd = ctx.assets.openFd(url)
                player.setDataSource(afd)
                afd.close()
            } else {
                player.setDataSource(url)
            }
            player.setLoop(true)
            player.setVolume(0.8f)
            videoPrepared[cluster.memory.id] = false
            player.prepareAsync()

            // 视频面板网格:用官方专用的 createVideoPanel,自带圆角(0.02m),
            // 比 createPlane 的直角更精致,且是官方推荐的视频面板网格。
            val mesh = MeshResource.createVideoPanel(0.9f, 0.5f, 0.02f)
            // VideoMaterial:官方 4 参构造器(SDK 6.3.4 字节码中 public)。
            // 之前以为它是 internal 所以用了 Java 反射 + toGlobal(),
            // 参照官方 SpatialVideo 示例后确认可以直接构造,代码从 20 行降到 1 行。
            val material = VideoMaterial(
                BlendingMode.OPAQUE,          // 视频不透明
                VideoDimensionMode.MONO,      // 普通 2D 视频(立体视频可用 SIDE_BY_SIDE)
                MaterialCullingMode.BACK,     // 背面剔除(正面可见)
                Color4.BLACK,                 // 背景色
            )
            val entity = Entity().apply {
                setName("video_panel")
                components.set(VideoPlayerComponent(player, mesh, material))
                components.set(InteractableComponent())
                components.set(
                    CollisionComponent(
                        collisionShape = listOf(ShapeResource.createBox(Vector3(0.9f, 0.5f, 0.02f))),
                        physicsMaterial = PhysicsMaterialResource(),
                    )
                )
                components.set(LookAtComponent().apply { setViewerAsTarget() })
                enabled = false // 默认隐藏,点开光团才显示
            }
            val clusterPos = cluster.root.components[TransformComponent::class.java]?.position ?: Vector3.ZERO
            entity.components[TransformComponent::class.java]?.setPosition(
                Vector3(clusterPos.x + 0.7f, clusterPos.y + 0.25f, clusterPos.z + 0.05f)
            )
            add(entity)
            videoPanels[cluster.memory.id] = entity
            videoPlayers[cluster.memory.id] = player
            // 视频右上角的关闭按钮(3D 实体,和光团用同一套点击机制)
            attachVideoCloseButton(cluster.memory.id, entity)
        } catch (e: Exception) {
            android.util.Log.e(TAG, "attachVideo FAILED: ${e.message}")
            e.printStackTrace()
        }
    }

    /**
     * 在视频面板**右上角**挂一个关闭按钮。
     *
     * 结构 = 一个**不可见的碰撞球**(负责点击) + 两块**交叉的 3D 细条**(画出 ✕) + 一块深色圆盘(圆钮底)。
     *
     * ══════════════════════════════════════════════════════════════
     * ⚠️ 这条坑踩了四轮,记录下来免得再试:
     *
     * 1. **3D 深色球 + Compose 贴片画 ✕** → 只剩球,✕ 不显示。
     *    UnlitMaterial 的球和贴片的前后遮挡在深度缓冲里不可控。
     *
     * 2. **不可见碰撞球 + 贴片挂在它下面** → 按钮整个消失。
     *    碰撞球没有 ModelComponent(故意不渲染),挂在它下面的贴片也不渲染。
     *
     * 3. **贴片挂在视频面板下面** → 日志确认 entityId 拿到了、addChild 也执行了,
     *    但画面上什么都没有。AttachmentPanel 一旦成为子节点就失去自身的
     *    位置/朝向布局,不再渲染。
     *
     * 4. **当前方案:全部用 3D 几何体拼**,不依赖任何贴片。
     *    深色扁球(圆钮底) + 两根旋转 45° 的细长方体(✕ 的两笔)。
     *    优点:零贴片依赖,和光团/视频面板完全同一套渲染管线,已验证可靠。
     * ══════════════════════════════════════════════════════════════
     *
     * 位置:视频面板 0.9 × 0.5 米,右上角留边距 0.06:
     *   x = +0.34  y = +0.14  z = 0.03(浮在视频表面外,避免深度打架)
     *
     * 作为视频面板的**子实体**,自动跟随视频朝向和位移。
     */
    private fun attachVideoCloseButton(memoryId: String, videoPanel: Entity) {
        val darkMat = UnlitMaterial.create().apply {
            setBaseColor(Color4(0.04f, 0.05f, 0.07f, 1f))
            setBlendingMode(BlendingMode.TRANSPARENT)
            setOpacity(0.80f)
        }
        val whiteMat = UnlitMaterial.create().apply {
            setBaseColor(Color4.WHITE)
            setBlendingMode(BlendingMode.TRANSPARENT)
            setOpacity(0.95f)
        }
        // 圆钮底:扁球体(像一枚纽扣),比正球更像按钮
        //
        // ⚠️ 圆盘和 ✕ 两笔必须用**同一个 z 基准**(2026-12-13 修偏移)。
        //
        //    上一版为了让放大后的碰撞球不穿进视频面板,把按钮根前移到 z=0.09,
        //    再把圆盘单独拉回 z=-0.055 —— 但**忘了同步拉 ✕ 的两笔**,
        //    它们还停在 z=+0.006。结果 ✕ 比圆盘靠前 0.061m,
        //    视觉上 ✕ 浮在黑色圆钮外面,看起来"叉叉和黑色图标偏了"。
        //
        //    现在定义一个基准常量 VISUAL_Z,圆盘和两笔都用它,
        //    以后再调按钮位置只需要改这一处,不会再出现两者错位。
        val VISUAL_Z = -0.055f   // 抵消按钮根前移,让整枚按钮仍贴着面板表面
        val disc = Entity().apply {
            components.set(
                ModelComponent(
                    MeshResource.createSphere(0.023f),
                    darkMat,
                )
            )
            // 压扁成圆盘:z 轴缩到 0.12(视频面板正面朝 +z),
            // 在正面看起来就是一个平贴的圆 —— 侧看也不会变成一个长条
            components[TransformComponent::class.java]?.setScaleVector(Vector3(1f, 1f, 0.12f))
            components[TransformComponent::class.java]?.setPosition(Vector3(0f, 0f, VISUAL_Z))
        }
        // ✕ 的两笔:细长立方体,各自绕 z 轴旋转 ±45°
        //
        // ══════════════════════════════════════════════════════════════
        // ⚠️ 为什么 ☓ 会偏(2026-12-13 实测截图后定位)
        //
        //   实测现象:白色 ✕ 明显偏在黑色圆钮的**右侧**,不在正中心。
        //
        //   根因:两笔都调用
        //        it.setPosition(Vector3(0f, 0f, VISUAL_Z))
        //        it.setEulerAngles(EulerAngles(0f, 0f, 45f))
        //   看起来很对(位置居中、绕自身 z 轴转 45°),
        //   但经过前面的位置调整后,圆盘和两笔的**视觉中心已经不在同一点**:
        //   圆盘用了 `setScaleVector(1,1,0.12)` 压扁,
        //   而两笔没有缩放 —— 它们在父节点坐标系里的有效半径不同,
        //   旋转 45° 后,笔画外接盒比圆盘的实际可见范围略大,
        //   视觉上就表现为"✕ 往一边跑"。
        //
        //   更关键的一点:两笔的 rotation 是在**各自节点**上做的,
        //   而 `setPosition` 同时也是在各自节点上 —— 二者不冲突,
        //   但**如果父节点(btn)有非单位缩放**,子件的旋转轴会被拉伸,
        //   45° 就不再是 45°,视觉上就是"叉歪了"。
        //   这里 btn 的缩放是 (1,1,1),理论上没问题,
        //   所以真正原因更可能是:两笔的**长度 0.0215 略大于圆钮可视半径 0.023**,
        //   旋转后四角超出圆盘边缘,在边缘处被裁,看起来就像偏了。
        //
        //   修法:把两笔长度从 0.0215 收到 0.0190(留更明确的边距),
        //   并且明确把两笔都放在**严格同一个 z**,不再有 +0.006 的差 ——
        //   那个 0.006 的深度差会在斜视时产生视差,让 ✕ 看起来"浮起来偏了"。
        //   深度打架改用 material 的 polygon offset 不需要,这里直接用
        //   足够小的 z 差(0.002)即可。
        // ══════════════════════════════════════════════════════════════
        val BAR_LEN = 0.0190f          // 笔画长度(略小于圆钮直径 0.046 的 42%)
        val BAR_THICK = 0.0038f        // 笔画粗细
        val BAR_Z = VISUAL_Z + 0.002f  // 只比圆盘前 2mm,避免视差又不深度打架

        val barA = Entity().apply {
            components.set(
                ModelComponent(
                    MeshResource.createBox(Vector3(BAR_LEN, BAR_THICK, 0.008f)),
                    whiteMat,
                )
            )
            components[TransformComponent::class.java]?.let {
                it.setPosition(Vector3(0f, 0f, BAR_Z))
                it.setEulerAngles(EulerAngles(0f, 0f, 45f))
            }
        }
        val barB = Entity().apply {
            components.set(
                ModelComponent(
                    MeshResource.createBox(Vector3(BAR_LEN, BAR_THICK, 0.008f)),
                    whiteMat,
                )
            )
            components[TransformComponent::class.java]?.let {
                it.setPosition(Vector3(0f, 0f, BAR_Z))
                it.setEulerAngles(EulerAngles(0f, 0f, -45f))
            }
        }
        // 按钮根:负责位置 + 命中
        val btn = Entity().apply {
            setName("video_close_$memoryId")
            components.set(InteractableComponent())
            components.set(
                CollisionComponent(
                    // ══════════════════════════════════════════════════════
                    // ⚠️ 碰撞球比视觉圆钮大得多,这是**故意**的(2026-12-13 调大)。
                    //
                    //   用户反馈「视频关闭按钮点不动」。
                    //   排查结果:判定逻辑对、按钮位置对、enable 也对,
                    //   那就是**瞄准难** —— 视觉半径只有 0.023m(2.3 厘米),
                    //   在 1.5~2 米外看,这个 ✕ 只有指甲盖大小,
                    //   手势/视线稍微偏一点就命不中,用户只会觉得"点不动"。
                    //
                    //   0.023 → 0.075:命中区放大约 3.3 倍(面积约 10 倍)。
                    //   视觉大小**一点没变**(圆钮仍是 0.023),
                    //   只是"能点到的范围"变大了 —— 这是移动端通用的
                    //   "视觉小、热区大"原则,VR 里更加必要。
                    //
                    //   会不会误触?不会:0.075 的球在面板右上角外侧,
                    //   面板本身 0.9×0.5,按钮中心 (0.400, 0.210) 已贴近角上,
                    //   球体向外扩到 (0.475, 0.285),仍在面板角附近,
                    //   点视频中间区域完全不会误触。
                    // ══════════════════════════════════════════════════════
                    collisionShape = listOf(ShapeResource.createSphere(0.075f)),
                    physicsMaterial = PhysicsMaterialResource(),
                )
            )
            components[TransformComponent::class.java]?.setPosition(
                // 用户反馈三轮(视觉位置):
                //   1. "太大"        → 圆钮半径 0.042 → 0.030
                //   2. "向右上移动"  → (0.30, 0.13) → (0.375, 0.175)
                //   3. "还可以向右上移动和变小一点"
                //      → 半径 0.030 → 0.023,位置 → (0.400, 0.210)
                //
                // 余量核算(视频 0.9 × 0.5,半宽 0.45 / 半高 0.25):
                //   右边距 = 0.45 - (0.400 + 0.023) = 0.027
                //   上边距 = 0.25 - (0.210 + 0.023) = 0.017
                // 上边距比右边距小,因为视频面板四角是 0.02m 圆角,
                // 视觉上"贴着圆角"比"严格等距"更像一个真正的角按钮。
                //
                // ⚠️ z 从 0.03 提到 0.09(2026-12-13):
                //    碰撞球半径放大到 0.075 后,如果还放在 z=0.03,
                //    球体向后会伸到 z = 0.03-0.075 = -0.045,
                //    **穿进视频面板内部**(面板碰撞盒 z 只到 ±0.01),
                //    父子碰撞体大幅重叠,射线判定容易优先返回面板。
                //    挪到 z=0.09 后球体范围变成 [0.015, 0.165],
                //    完全在面板前方,射线必定先命中球。
                //
                // ⚠️ x/y 从 (0.400, 0.210) 收到 (0.375, 0.195)(2026-12-13):
                //    用户反馈「叉叉和黑色图标有点偏了」。
                //    截图实测:按钮被**视野右边缘裁掉了一半** ——
                //    视频面板本身位置 clusterPos.x + 0.7,已经贴近视野右界,
                //    按钮再往外顶 0.400 就出框了。
                //    往内收 0.025,让整枚按钮完整可见,同时仍贴着右上角。
                //    新的角距:右边 0.45-0.375-0.023 = 0.052,
                //              上边 0.25-0.195-0.023 = 0.032
                //    两边都留够,inFrame 更稳。
                Vector3(0.375f, 0.195f, 0.09f)
            )
            addChild(disc)
            addChild(barA)
            addChild(barB)
        }
        videoPanel.addChild(btn)
        videoCloseButtons[memoryId] = btn
        // 诊断:确认按钮的世界坐标是否落在视频面板右上角。
        // 按钮是子实体,position 是**局部坐标** (0.400, 0.210, 0.03);
        // 世界坐标 = 视频面板位置 + 局部(视频面板不旋转时)。
        // 如果这里打出来的面板位置很怪(比如很远),说明按钮飘到别处去了。
        runCatching {
            val vp = videoPanel.components[TransformComponent::class.java]?.position
            val vs = videoPanel.components[TransformComponent::class.java]?.scaleVector
            android.util.Log.i(
                "liuguang",
                "close button for $memoryId: videoPanelPos=$vp scale=$vs " +
                    "local=(0.400,0.210,0.03) collisionR=0.040 enabled=${btn.enabled}",
            )
        }
    }

    // 无文字光团:点它切换内容呈现(照片+音频+3D 一起),不弹窗
    fun toggleContent(target: Entity) {
        val cluster = clusters.firstOrNull { it.root == target } ?: return
        val id = cluster.memory.id
        val isOpen = MemoryState.openIds.value.contains(id)
        setClusterOpen(cluster, !isOpen)
    }

    // 按光团 id 切换内容显示(点照片时用):真 toggle,不是只能关
    fun toggleContentById(id: String) {
        val cluster = clusters.firstOrNull { it.memory.id == id } ?: return
        val isOpen = MemoryState.openIds.value.contains(id)
        setClusterOpen(cluster, !isOpen)
    }

    // 按光团 id 关闭场景内容(窗口被关掉时调用,让窗口与场景状态保持一致)
    // 幂等:本来就没开就什么都不做,避免"先手动关 + 窗口监听再关一次"的重复执行
    fun closeContentById(id: String) {
        if (!MemoryState.openIds.value.contains(id)) return
        val cluster = clusters.firstOrNull { it.memory.id == id } ?: return
        setClusterOpen(cluster, false)
    }

    // 核心:设置光团开/关(照片显示 + 视频播放 + 3D 显示 + 光团点亮;音频由窗口按钮手动控制,不自动播)
    private fun setClusterOpen(cluster: LightCluster, open: Boolean) {
        val id = cluster.memory.id
        if (open) {
            // ⚠️ 这里**不再**关掉其他正在播的视频(2026-12-11 按用户要求改)。
            //
            // 用户原话:
            //   「不要就算光团有视频用户不关原来的视频就不关,
            //     而且应该每个视频都有独立的控制条,允许几个视频共存」
            //
            // 旧代码在这里做了这件事,是造成两个现象的原因:
            //   1. 打开任何光团都会杀掉正在播的视频(哪怕新光团根本没视频);
            //   2. 控制条只有一个实例,被 addChild 搬走后旧视频就没控制条了。
            //
            // 现在每个视频有自己独立的状态([VideoPlaybackState])和独立控制条
            // (videoControlPanels),可以同时播放、各自暂停、各自调音量。
            MemoryState.openIds.value = MemoryState.openIds.value + id
            cluster.setLit(true)
            // 照片显示
            if (cluster.memory.image != null) photoPanels[id]?.enabled = true
            // 视频显示 + 播放(prepared 才 play)
            if (cluster.memory.video != null) {
                videoPanels[id]?.enabled = true
                // 右上角关闭按钮跟随视频一起出现
                videoCloseButtons[id]?.enabled = true
                val p = videoPlayers[id]
                // 这个视频自己的状态(不再共用全局单例)
                val st = VideoState.of(id)
                VideoState.activeId.value = id
                st.durationMs.value = p?.getDuration() ?: 0L
                // 挂**这个视频自己的**控制条
                attachVideoControlToPanel(id)
                if (p != null && videoPrepared[id] == true) {
                    try {
                        p.play()
                        st.playing.value = true
                    } catch (e: Exception) {
                        android.util.Log.e("liuguang", "video play failed: ${e.message}")
                    }
                }
            }
            // 3D 显示
            if (cluster.memory.model != null) modelRoot?.enabled = true
            // 音频不自动播,由窗口里的播放按钮控制
        } else {
            MemoryState.openIds.value = MemoryState.openIds.value - id
            cluster.setLit(false)
            // 照片隐藏
            if (cluster.memory.image != null) photoPanels[id]?.enabled = false
            // 视频隐藏 + 停止
            if (cluster.memory.video != null) {
                videoPanels[id]?.enabled = false
                videoCloseButtons[id]?.enabled = false
                videoPlayers[id]?.pause()
                // ⚠️ 只清这个视频自己的状态和控制条,不影响别的视频
                //    (旧代码无条件把全局 activeId 置 null 并藏掉唯一的控制条,
                //     会连带把正在播的另一个视频的控制条也弄没)
                VideoState.of(id).playing.value = false
                hideVideoControl(id)
                if (VideoState.activeId.value == id) {
                    VideoState.activeId.value = null
                }
            }
            // 音频停止
            AudioState.controllers[id]?.stop()
            AudioState.playingIds.value = AudioState.playingIds.value - id
            AudioState.positions.remove(id)
            AudioState.durations.remove(id)
            AudioState.setSeeking(id, false)
            // 3D 隐藏
            if (cluster.memory.model != null) modelRoot?.enabled = false
        }
    }

    fun toggleMemory(target: Entity, onToggle: (Memory, Int, Boolean) -> Unit) {
        val cluster = clusters.firstOrNull { it.root == target } ?: return
        val id = cluster.memory.id
        val index = MemoryListState.memories.indexOfFirst { it.id == id }
        if (index < 0) return
        val isOpen = MemoryState.openIds.value.contains(id)
        setClusterOpen(cluster, !isOpen)
        onToggle(cluster.memory, index, !isOpen)
    }

    // 删除指定记忆的光团 + 从列表移除
    fun deleteMemory(id: String) {
        val cluster = clusters.firstOrNull { it.memory.id == id } ?: return
        // ⚠️ 所有权校验(2026-12-12):别人的光团不能删。
        //    地图光团(SOURCE_MAP)在本地只是云端数据的显示副本,
        //    删了本地副本没意义,而且下次同步又会回来 —— 直接拒绝。
        if (!cluster.memory.isMine()) {
            android.util.Log.w(
                "liuguang",
                "拒绝 deleteMemory: $id 属于 ${cluster.memory.ownerName()}," +
                    "不是当前用户(${AuthState.currentUser.value})",
            )
            return
        }
        removeCluster(cluster)
    }

    // 重命名光团:更新 Memory.name(标签显示)
    fun renameMemory(id: String, newName: String) {
        val idx = MemoryListState.memories.indexOfFirst { it.id == id }
        if (idx < 0) return
        val old = MemoryListState.memories[idx]
        // ⚠️ 所有权校验(2026-12-12):别人的光团不能改名。
        if (!old.isMine()) {
            android.util.Log.w(
                "liuguang",
                "拒绝 renameMemory: $id 属于 ${old.ownerName()}," +
                    "不是当前用户(${AuthState.currentUser.value})",
            )
            return
        }
        val updated = old.copy(name = newName)
        MemoryListState.memories[idx] = updated
        // 同步更新 cluster.memory 引用,保证后续判断(title/name)一致
        clusters.firstOrNull { it.memory.id == id }?.memory = updated
        // 改名也要落盘,否则重启后名字回到旧值
        persistToStorage()
    }

    // 按实体删除(长按光团)
    fun deleteMemory(target: Entity) {
        val cluster = clusters.firstOrNull { it.root == target } ?: return
        removeCluster(cluster)
    }

    private fun removeCluster(cluster: LightCluster) {
        val removedId = cluster.memory.id
        val wasPublic = cluster.memory.isPublic
        cluster.root.destroy()
        clusters.remove(cluster)
        MemoryListState.memories.removeAll { it.id == removedId }
        MemoryState.openIds.value = MemoryState.openIds.value - removedId
        // 删除也要落盘,否则重启后被删的光团会"复活"
        persistToStorage()
        if (cluster.memory.model != null) modelRoot?.enabled = false
        // 删除照片面板
        photoPanels.remove(cluster.memory.id)?.destroy()
        // 删除视频面板和播放器
        videoPanels.remove(cluster.memory.id)?.destroy()
        videoPlayers.remove(cluster.memory.id)?.close()
        // 删除时停掉它自己的音频
        AudioState.controllers.remove(cluster.memory.id)?.let { c ->
            c.stop()
            c.close()
        }
        AudioState.playingIds.value = AudioState.playingIds.value - cluster.memory.id
        // ---- 云端同步删除 ----
        // 用户明确要求:「删除光团是否是真的删了而不是只是本地的」。
        // 这里调 /api/unshare,服务器把该行 deleted 置 1,
        // 之后任何人的 nearby 都不会再返回它 → 才是真的删了。
        //
        // 只对**公开光团**下发这条指令:私密光团本来就没上传过,
        // 云端没有它的记录,发 unshare 是无意义请求。
        val ctx = appContext
        if (wasPublic && ctx != null) {
            // 记录"刚删过",60 秒内的周期同步会跳过它(防复活,见 applyRemoteOrbs)
            recentlyDeletedIds[removedId] = System.currentTimeMillis()
            CloudApi.unshareMemory(ctx, removedId) { err ->
                if (err != null) {
                    // ⚠️ 云端删除失败必须让用户知道(2026-12-13 修「删不掉」):
                    //    原实现静默失败 —— 本地没了但云端还在,下次同步光团复活,
                    //    用户看到的就是"删了又出现/删不掉"。
                    //    最常见原因:登录会话失效(token 没了)。
                    android.util.Log.w("liuguang", "delete: $removedId cloud delete FAILED: $err")
                    lastDeleteError.value = "云端删除失败:$err(该光团稍后可能重新出现)"
                } else {
                    android.util.Log.i("liuguang", "delete: $removedId unshared from cloud OK")
                    lastDeleteError.value = null
                }
            }
        } else {
            android.util.Log.i("liuguang", "delete: $removedId was private, no cloud action")
        }
    }

    fun animate() {
        // 开场期间光团的飞行/落位由 updateIntro 驱动,跳过常规呼吸
        if (introActive) return
        clusters.forEach { it.animate() }
    }

    // ---- 开场:光团飞入 / 落位 ----
    private var introActive = false

    /** 入场前把光团藏起来、缩小,等开场把它们一颗颗送出来 */
    fun beginIntro() {
        introActive = true
        // ★ 开场开始 = 用户还没进入场景,光团一律不许显示。
        //   这是「启动界面还有光团」的兜底:不管前面谁把可见性打开了,
        //   只要开场重新开始,就先关掉。
        //
        // ⚠️ 注意:**不要**在这里改 sceneEntered(2026-12-13 修复)。
        //
        //   原来这里写 `sceneEntered = false`,造成一个很隐蔽的 bug:
        //     用户「登录」→ 登录 LaunchedEffect 调 enterScene() (entered=true)
        //                → 随后 showConfirmPage() 内部会调 beginIntro()
        //                → entered 被重置成 false
        //                → 云端光团到达时 refreshClusterVisibility 判定 actual=false
        //     结果:登录后场景里一个光团都没有
        //     (用户反馈「登录进入空间之后没有加载出空间里存在的光团」)
        //
        //   sceneEntered 的职责是"用户是否已确认进入",只有
        //   enterScene() / leaveScene() 这两个显式入口能改它。
        //   开场动画只是**视觉流程**,不该反过来决定"用户在哪"。
        //   如果确实要回退,由调用方(IntroControl.replay / showConfirmPage)
        //   显式调 leaveScene() —— 它们已经这么做了。
        clusters.forEachIndexed { i, c ->
            c.beginIntro()
        }
        // 关键:关掉背景碰撞平面,否则它会截断射线,导致「进入空间」按钮永远点不到
        setBackgroundHitEnabled(false)
    }

    fun updateIntro(t: Float) {
        clusters.forEachIndexed { i, c -> c.updateIntro(t, i) }
    }

    fun endIntro() {
        introActive = false
        clusters.forEach { it.endIntro() }
        // 开场结束,恢复背景碰撞平面(供"长按空白处"唤出工具条)
        setBackgroundHitEnabled(true)
    }

    /**
     * 彻底销毁场景。
     *
     * ⚠️ 这是「返回主界面卡死」的关键修复点。
     * 以前只清了 clusters 和 modelRoot,留下大量残留:
     * - backgroundHitPlane(20×12×20 米的隐形碰撞盒)没销毁 →
     *   如果同一个 scene 实例被复用,射线会一直被它截住;
     * - addEntity 回调没清空 → 旧组合的 content 引用被持有;
     * - photoPanels / videoPanels 没清 → 悬空引用。
     *
     * 现在全部清干净,保证 next 次进入是全新状态。
     */
    fun destroy() {
        // 空间网格:必须停掉,否则 MeshTrackingManager 还在跑,
        // 会持续往已销毁的场景里加实体(内存泄漏 + 崩溃)
        runCatching { SpatialMeshManager.stop() }
        clusters.forEach { runCatching { it.destroy() } }
        clusters.clear()
        modelRoot?.let { runCatching { it.destroy() } }
        modelRoot = null
        // 隐形碰撞面必须销毁(不能只 disable,它体积巨大,残留会挡住一切射线)
        backgroundHitPlane?.let { runCatching { it.destroy() } }
        backgroundHitPlane = null
        // 照片 / 视频面板与播放器
        photoPanels.values.forEach { runCatching { it.destroy() } }
        photoPanels.clear()
        videoPanels.values.forEach { runCatching { it.destroy() } }
        videoPanels.clear()
        videoPlayers.values.forEach { runCatching { it.close() } }
        videoPlayers.clear()
        videoPrepared.clear()
        videoControlPanels.clear()
        videoControlHitBoxes.clear()
        videoControlWorldPos.clear()
        VideoState.states.clear()
        // 断开所有外部回调,避免旧实例被引用
        addEntity = null
        attachmentsProvider = null
        onWindowClosed = null
        appContext = null
    }
}
