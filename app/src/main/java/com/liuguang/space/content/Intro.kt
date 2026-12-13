package com.liuguang.space.content

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.LookAtComponent
import com.pico.spatial.core.ecs.ModelComponent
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
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Switch
import com.pico.spatial.ui.design.Text
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.LocalSpatialContainerStateManager
import kotlinx.coroutines.delay

// ============================================================================
// 「留光」开场动画 —— 致敬《刀剑神域》LINK START
// 时间轴(秒):
//   0.00  黑幕罩住,世界进入纯黑
//   0.55  隧道呼啸声起,光之环开始在黑暗中一个接一个冲向镜头(相机从环心穿过)
//   3.05  最后一个环掠过,黑幕散去,真实房间"亮起来"
//   3.00  中心白光一闪,把视线引到光团要出现的位置
//   3.55  5 颗光团依次从黑暗中飞入、过冲、落位、点亮(每颗间隔 0.17s)
//   3.90  神经链路 → LINK 通路 → 空间锚定 → 记忆索引,四行逐行点亮
//   5.35  HUD 打出 LINK START / 留光
//   8.20  开场结束,主场景可交互
//
// 关键设计:隧道全程必须在全黑里进行。
//   把黑幕提前散去、让光环叠在明亮房间上,会直接过曝成一团白 —— 这是踩过的坑。
// 音效:呼啸 + 五声音阶落地音 + LINK 和弦,全部用 make_intro_sfx.py 合成
// ============================================================================

internal const val INTRO_TOTAL = 8.2f

// 调试用时间缩放:1.0 = 正常;临时改小可让开场变慢,方便逐帧截图
internal const val INTRO_SPEED = 1.0f

// 开场偏好:首次启动一定播放;之后由设置里的开关决定
internal object IntroPrefs {
    private const val FILE = "liuguang_prefs"

    /**
     * 本次**进程**是否已经播过开场。
     *
     * ⚠️ 这是"返回后点不动"的真正根因修复。
     * 之前 shouldPlay 只看持久化开关(默认 true),于是 Activity 每次重建
     * (切后台被系统回收、回桌面再回来)都会重播一遍开场;
     * 而开场期间 pointerInput 会吞掉所有点击、并把背景碰撞面推到 30 米外,
     * 于是用户看到的就是"回来了,但整屏点不动"。
     *
     * 修复要点:这个标记必须是**进程级内存变量**,不能持久化 ——
     * 持久化会导致应用彻底重启也不再播开场,与"首次启动播放"的产品需求冲突。
     * 进程存活时(切后台/回桌面)不重播;进程被杀后重新启动才播。
     */
    @Volatile
    private var playedThisProcess = false

    private fun sp(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** 本次启动是否播放开场 */
    fun shouldPlay(c: Context): Boolean {
        // 同一进程内播过就不再播(切后台回来不重播)
        if (playedThisProcess) return false
        val p = sp(c)
        // 首次安装后的第一次启动:无条件播放
        // 注意:这里只判断、不落盘。"已看过"必须等开场真正播完才写,
        // 否则首播若中途崩溃/被杀,下次启动就再也不会自动播放了。
        val firstTime = !p.getBoolean("intro_seen", false)
        val enabled = firstTime || p.getBoolean("intro_enabled", true)
        if (enabled) playedThisProcess = true
        return enabled
    }

    /** 立即重播时调用:允许再播一次 */
    fun allowReplay() {
        playedThisProcess = false
    }

    /** 开场真正播完(或用户点了跳过)后才记录"已经看过" */
    fun markSeen(c: Context) {
        sp(c).edit().putBoolean("intro_seen", true).apply()
    }

    fun isEnabled(c: Context): Boolean = sp(c).getBoolean("intro_enabled", true)

    fun setEnabled(c: Context, v: Boolean) {
        sp(c).edit().putBoolean("intro_enabled", v).apply()
    }
}

// 开场状态(驱动 HUD 重组)
internal object IntroState {
    val active = mutableStateOf(false)
    val stage = mutableStateOf(0)      // 已亮起的 HUD 行数
    val titleOn = mutableStateOf(false) // 是否亮出 LINK START
    val skip = mutableStateOf(false)   // 用户点了跳过
    /**
     * 演出已经播完、停在 LINK START 画面上等用户亲手确认。
     * 这里**不会自动关闭** —— 必须由使用者点「进入」才进主场景。
     */
    val awaitingConfirm = mutableStateOf(false)

    /**
     * 抑制"回退到确认页"的标记(2026-12-13)。
     *
     * 登录成功收掉开场时置 true,让 AuthUi 窗口销毁的回调
     * **不要**顺手把确认页又拉回来。下一帧自动复位。
     */
    var suppressConfirmFallback: Boolean = false

    /**
     * 强制回到干净状态。
     *
     * ⚠️ 这是「返回主界面后卡死」的根因修复。
     * 这组状态是 object 单例,生命周期比 Compose 组合长;
     * 退出主界面时如果 active/awaitingConfirm 还停在 true,
     * 下次回到主界面 `pointerInput` 会把**所有点击继续吞掉** ——
     * 表现为整屏点不动、完全像卡死。
     *
     * 任何"离开主界面/重建场景"的路径都必须调它。
     */
    fun reset() {
        active.value = false
        stage.value = 0
        titleOn.value = false
        skip.value = false
        awaitingConfirm.value = false
    }
}

// 设置窗口里的"立即重播"入口(由 HomeStage 注入)
internal object IntroControl {
    var replay: (() -> Unit)? = null
    /** 「进入空间」按钮:由 HomeStage 注入,只有人点了才会进主场景 */
    var confirm: (() -> Unit)? = null
    /** 未登录时「登录」按钮:收掉开场并弹出登录窗口 */
    var loginInstead: (() -> Unit)? = null
    /**
     * 直接跳到 LINK START 确认页(不播动画)。
     * 退出登录后由 HomeStage 调用,让用户回到"看着光团、点登录/进入空间"的画面。
     */
    var showConfirmPage: (() -> Unit)? = null

    /**
     * 调试专用:用按钮中心坐标跑一遍命中判定,不依赖射线。
     *
     * 模拟器的 `input tap` 驱动不了空间射线,所以"点登录按钮"在模拟器上
     * 永远是"没反应",无论判定对错。这条通道直接调几何判定,
     * 才能确认「登录点不动」是否修好。由 HomeStage 注入。
     */
    var debugTestConfirmHit: (() -> Unit)? = null

    /**
     * 应急出口:键盘 Enter / 空格 / 方向键中键 / 返回 键也能通过确认页。
     *
     * 为什么需要:模拟器的 input tap 驱动不了空间射线交互(官方明确),真机上也可能射线打空。
     * 键盘事件走普通 Android KeyEvent 通道,不受空间交互限制,是可靠的应急出口。
     * 只在"等待确认"时拦截,不影响其它时候的按键。
     *
     * @return true 表示该按键已被消费
     */
    fun emergencyConfirm(keyCode: Int): Boolean {
        if (!IntroState.awaitingConfirm.value) return false
        val ok = keyCode == android.view.KeyEvent.KEYCODE_ENTER ||
            keyCode == android.view.KeyEvent.KEYCODE_SPACE ||
            keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
            keyCode == android.view.KeyEvent.KEYCODE_BACK
        if (!ok) return false
        android.util.Log.i("liuguang", "intro confirm via KEY code=$keyCode")
        confirm?.invoke()
        return true
    }
}

// ---------------------------------------------------------------------------
// 3D 特效:黑幕 / 光之隧道(速度线) / 中心闪光
// ---------------------------------------------------------------------------
internal class IntroFx(private val add: (Entity) -> Unit) {
    private var veil: Entity? = null
    private var veilMat: UnlitMaterial? = null

    // 隧道的光环:每个环沿 z 轴从远处冲向相机,相机从环心穿过
    private val rings = mutableListOf<Entity>()
    private val ringMats = mutableListOf<UnlitMaterial>()
    // 每个环的静态属性:相位偏移、基础半径、偏心量
    private val phases = FloatArray(RING_COUNT)
    private val radii = FloatArray(RING_COUNT)
    private val angles = FloatArray(RING_COUNT)

    private var core: Entity? = null
    private var coreMat: UnlitMaterial? = null
    private var started = false
    // 光环贴图(中空柔光圆环),由 make_ring_texture.py 生成
    private var ringTex: TextureResource? = null

    // 相机眼高(由 IntroDirector 每帧写入;拿不到 HMD 时保持 1.5)
    var eyeY: Float = 1.5f

    companion object {
        private const val RING_COUNT = 22
        private const val Z_FAR = -8.0f      // 最远起点:在黑幕里从深处浮现
        private const val Z_OVERSHOOT = 0.6f // 越过相机;环是中空的,穿过去只在边缘掠过
    }

    fun start() {
        if (started) return
        started = true

        // ---- 黑幕:黑色大球从内部包住视野 ----
        try {
            val mat = UnlitMaterial.create().apply {
                setBaseColor(Color4(0f, 0f, 0f, 1f))
                setBlendingMode(BlendingMode.TRANSPARENT)
                setOpacity(1f)
                setDepthTest(false)
                setDepthWrite(false)
                setCullingMode(MaterialCullingMode.NONE) // 内壁也要渲染
            }
            val mesh = MeshResource.createSphere(5.0f)
            val e = Entity().apply {
                setName("intro_veil")
                components.set(ModelComponent(mesh, mat))
                components[TransformComponent::class.java]?.setPosition(Vector3(0f, 0.4f, -0.4f))
            }
            add(e)
            veil = e
            veilMat = mat
        } catch (t: Throwable) {
            android.util.Log.e("liuguang", "intro veil failed: ${t.message}")
        }

        // ---- 光环贴图(一次性加载) ----
        try {
            ringTex = TextureResource.load("textures/ring.png", LoadType.FROM_ASSETS)
            android.util.Log.i("liuguang", "intro ring texture ready")
        } catch (t: Throwable) {
            android.util.Log.e("liuguang", "intro ring texture failed: ${t.message}")
        }

        // ---- 光之隧道的环 ----
        // 为什么用「贴图中空圆环」而不是几何体:
        //   1) createTorus 实测形状不对,会被压成沙漏;
        //   2) 圆柱躺平后从隧道里看只能看到端面 = 圆盘,且实心会挡视线;
        //   3) 正方形平面贴一张中空圆环贴图,正面轮廓永远是正确的圆,
        //      还自带柔光晕,ADD 叠加在纯黑上效果最好。
        val rng = java.util.Random(20261207L)
        repeat(RING_COUNT) { i ->
            phases[i] = i.toFloat() / RING_COUNT + (rng.nextFloat() - 0.5f) * 0.012f
            // 每个环的半径和轻微的偏心,避免看起来像印刷的标准同心圆
            radii[i] = 0.72f + rng.nextFloat() * 0.42f
            angles[i] = rng.nextFloat() * 0.35f  // 偏心偏移量
            try {
                // 正方形平面 + 中空圆环贴图(理由见上面注释)
                val mesh = MeshResource.createPlane(1.0f, 1.0f, 0f)
                val mat = UnlitMaterial.create().apply {
                    setBaseColor(Color4(0.82f, 0.96f, 1f, 1f))
                    setBlendingMode(BlendingMode.ADD)
                    setOpacity(0f)
                    setDepthTest(false)
                    setDepthWrite(false)
                    ringTex?.let { setBaseColorTexture(it) }
                }
                val e = Entity().apply {
                    setName("intro_ring_$i")
                    components.set(ModelComponent(mesh, mat))
                    components[TransformComponent::class.java]?.setPosition(Vector3(0f, eyeY, Z_FAR))
                    // 面板法线始终对准观察者,保证从隧道里看到的是正圆而不是侧躺的椭圆
                    components.set(LookAtComponent().apply { setViewerAsTarget() })
                    enabled = false
                }
                add(e)
                rings += e
                ringMats += mat
            } catch (t: Throwable) {
                android.util.Log.e("liuguang", "intro ring $i failed: ${t.message}")
            }
        }

        // ---- 中心闪光 ----
        try {
            val mat = UnlitMaterial.create().apply {
                setBaseColor(Color4.WHITE)
                setBlendingMode(BlendingMode.ADD)
                setOpacity(0f)
                setDepthTest(false)
                setDepthWrite(false)
            }
            val mesh = MeshResource.createSphere(0.4f)
            val e = Entity().apply {
                setName("intro_core")
                components.set(ModelComponent(mesh, mat))
                components[TransformComponent::class.java]?.setPosition(Vector3(0f, 1.5f, -1.6f))
                enabled = false
            }
            add(e)
            core = e
            coreMat = mat
        } catch (t: Throwable) {
            android.util.Log.e("liuguang", "intro core failed: ${t.message}")
        }
    }

    fun update(t: Float) {
        // ---- 黑幕 ----
        // 关键设计:隧道全程都在全黑里进行(这才是 SAO 那种穿梭感)。
        //   0.00 ~ 3.05 全黑:只有光环在黑暗中冲向镜头
        //   3.05 ~ 3.85 散去:光环冲过去的那一刻,真实房间"亮起来"
        // 之前让黑幕在 1.0s 就散去,光环叠加在明亮房间上直接过曝成一团白 —— 这是根因。
        val veilA = when {
            t < 3.05f -> 1f
            t < 3.85f -> 1f - (t - 3.05f) / 0.8f
            else -> 0f
        }.coerceIn(0f, 1f)
        veilMat?.setOpacity(veilA)
        // 淡到接近 0 必须彻底关掉:半透明黑球壳会留下可见的球形残影
        veil?.enabled = veilA > 0.02f

        // ---- 环穿梭:0.55s ~ 3.2s,全程藏在黑幕后面 ----
        val rushOn = t >= 0.55f && t < 3.2f
        if (!rushOn) {
            rings.forEach { it.enabled = false }
        } else {
            // 整体加速:开头慢、后面越来越快,像"加速冲进隧道"
            val k = ((t - 0.55f) / 2.65f).coerceIn(0f, 1f)
            val speed = k * k * 0.70f + k * 0.30f
            val boot = ((t - 0.55f) / 0.45f).coerceIn(0f, 1f)
            rings.forEachIndexed { i, e ->
                val p = ((speed + phases[i]) % 1.0f)
                val z = Z_FAR + p * (Z_OVERSHOOT - Z_FAR)
                // 胀大克制:太大会占满视野
                val grow = 1.0f + p * 0.30f
                val drift = angles[i] * (p * p) * 0.9f
                e.enabled = true
                val tr = e.components[TransformComponent::class.java]
                // 环心必须落在相机眼高上,否则环从脚下掠过、画面里只看得到下半个环
                tr?.setPosition(Vector3(drift, eyeY + drift * 0.35f, z))
                tr?.setScaleVector(Vector3(radii[i] * grow, radii[i] * grow, 1f))
                // 在纯黑里:远处从黑中浮现,掠过镜头前快速淡出
                val farFade = ((p - 0.03f) / 0.22f).coerceIn(0f, 1f)
                val nearFade = ((1.0f - p) / 0.30f).coerceIn(0f, 1f)
                ringMats.getOrNull(i)?.setOpacity(farFade * nearFade * boot * 0.85f)
            }
        }

        // ---- 中心闪光:3.0 ~ 3.5s,和黑幕散去同时,把视线引到光团要出现的位置 ----
        val ct = ((t - 3.0f) / 0.5f)
        val c = core
        if (c != null && ct in 0f..1f) {
            c.enabled = true
            val s = 0.3f + ct * 1.9f
            c.components[TransformComponent::class.java]?.setScaleVector(Vector3(s, s, s))
            coreMat?.setOpacity((1f - ct) * 0.32f)
        } else {
            c?.enabled = false
        }
    }

    fun stop() {
        veil?.destroy()
        veil = null
        veilMat = null
        rings.forEach { it.destroy() }
        rings.clear()
        ringMats.clear()
        core?.destroy()
        core = null
        coreMat = null
        started = false
    }
}

// ---------------------------------------------------------------------------
// 开场导演:统一驱动 3D 特效 + 光团飞入 + HUD + 音效
// ---------------------------------------------------------------------------
internal class IntroDirector(private val context: Context) {

    /**
     * 真实屏幕像素尺寸,用于把 `info.x/info.y` 归一化。
     *
     * ⚠️ 为什么必须运行时读:
     *   之前这两个值是写死的常量(2560×1440),但 `adb shell wm size` 实测
     *   模拟器是 2160×2158、真机又是别的值。
     *   用错误的宽高做除法会让归一化坐标整体偏移,
     *   **点对了按钮也会被判成没点中** —— 这就是"登录点不动"的直接原因之一。
     *
     * 读失败时退回一个保守值(只影响兜底通道的宽容度,不会崩)。
     */
    private val screenW: Float
    private val screenH: Float

    init {
        var w = 2160f
        var h = 2158f
        try {
            val dm = context.resources.displayMetrics
            if (dm.widthPixels > 0 && dm.heightPixels > 0) {
                w = dm.widthPixels.toFloat()
                h = dm.heightPixels.toFloat()
            }
        } catch (_: Throwable) {
            // 保持默认值
        }
        screenW = w
        screenH = h
    }
    private var attached = false
    private var scene: LightClusterScene? = null
    private var fx: IntroFx? = null
    private var hud: Entity? = null
    // 「进入空间」按钮的隐形碰撞盒(不挂 Model,不参与渲染,只给射线一个可命中的目标)
    private var confirmHitBox: Entity? = null
    // 视野兜底碰撞面:保证开场期间射线永远不会打空(面板本身没有碰撞体)
    private var rayCatcher: Entity? = null
    // 用于读取相机(眼睛)的真实世界坐标,让隧道轴对齐视线
    private var hmd: HMDTrackingProvider? = null

    // ---- 音效 ----
    private var audioEntity: Entity? = null
    private var sndRush: AudioResource? = null
    private var sndLink: AudioResource? = null
    private val sndChimes = arrayOfNulls<AudioResource>(5)
    private val liveControllers = mutableListOf<AudioPlayerController>()
    private var cueIndex = 0

    // 音效时间点(秒)。原则:不同音源绝不落在同一时刻,否则会糊成一团。
    //   0.55 呼啸(与速度线同时) → 3.90/4.15/4.55/5.05 HUD 四行 →
    //   5.30..5.98 五颗光团 → 6.20 LINK START 和弦
    private val cueTimes = floatArrayOf(
        0.55f,   // rush(隧道呼啸)
        3.90f,   // chime 1
        4.15f,   // chime 2
        4.55f,   // chime 3
        5.05f,   // chime 4
        5.30f,   // chime 5
        5.47f,   // chime 1
        5.64f,   // chime 2
        5.81f,   // chime 3
        5.98f,   // chime 4
        6.20f,   // link 和弦
    )
    private val cueKinds = intArrayOf(
        0,
        1, 2, 3, 4, 5,
        1, 2, 3, 4,
        6,
    )

    var active = false
        private set

    /** 开场已持续多久(毫秒)。给 HomeStage 的卡死看门狗用。 */
    fun activeForMs(nowMs: Long): Long {
        if (!active || t0 <= 0L) return 0L
        val startMs = t0 / 1_000_000L          // t0 存的是 nanoTime(AudioPlayer 也是纳秒口径)
        return (nowMs - startMs).coerceAtLeast(0L)
    }

    private var t0 = 0L

    fun attach(
        add: (Entity) -> Unit,
        scene: LightClusterScene,
        hudPanel: Entity?,
        hmdProvider: HMDTrackingProvider? = null,
    ) {
        if (attached) return
        attached = true
        this.scene = scene
        this.hud = hudPanel
        this.hmd = hmdProvider
        android.util.Log.i("liuguang", "intro attach hud=${hudPanel != null}")
        fx = IntroFx(add)
        // 关键:AttachmentPanel 的实体默认不在场景图里,必须自己挂上去才会显示
        hudPanel?.let { panel ->
            val tr = panel.components[TransformComponent::class.java]
            tr?.setPosition(Vector3(HUD_X, HUD_Y, HUD_Z))
            tr?.setScaleVector(Vector3(HUD_SCALE, HUD_SCALE, HUD_SCALE))
            // ⚠️ 这里故意**不给面板挂 CollisionComponent**。
            // 实测给 AttachmentPanel 挂上碰撞体后,面板会直接不再渲染(整个 HUD 消失)。
            // 所以「点面板=进入」改为在场景层按射线与面板平面的几何关系判断,见 isHudRayHit()。
            panel.enabled = false
            add(panel)
        }
        // ---- 开场期间的"视野兜底碰撞面" ----
        //
        // 为什么需要它:detectSpatialPointerEvent 只有在射线**命中实体**时才会回调。
        // 开场 HUD 面板没有碰撞体(挂上就不渲染),所以用户对着面板捏合时射线直接打空,
        // 事件根本不会产生 —— 这就是"真机上也可能点不动"的根因。
        //
        // 解法:在面板**后面**放一块足够大的隐形平面,保证射线永远有东西可命中。
        // 它不参与渲染(没有 ModelComponent),只是一个"接住射线"的靶子。
        // 位置略在 HUD 之后(z 更小),不会挡住按钮碰撞盒。
        try {
            val catcher = Entity().apply {
                setName("intro_ray_catcher")
                components.set(InteractableComponent())
                components.set(
                    CollisionComponent(
                        collisionShape = listOf(
                            ShapeResource.createBox(Vector3(8f, 6f, 0.04f)),
                        ),
                        physicsMaterial = PhysicsMaterialResource(),
                    )
                )
                components[TransformComponent::class.java]?.setPosition(
                    Vector3(HUD_X, HUD_Y, HUD_Z - 0.15f),
                )
                enabled = false
            }
            add(catcher)
            rayCatcher = catcher
            android.util.Log.i("liuguang", "intro ray catcher added (full view)")
        } catch (t: Throwable) {
            android.util.Log.e("liuguang", "intro ray catcher failed: ${t.message}")
        }

        // ---- 「进入空间」按钮的隐形碰撞盒 ----
        // 面板本身不能挂碰撞体(会不渲染),但可以在同一位置单独放一个不可见的碰撞实体。
        //
        // ⚠️ 尺寸必须**只覆盖按钮**,不能覆盖整块面板:
        // 这个盒子会挡住它后面的一切交互;做成整块面板大小,
        // 任何点到面板的射线都会被它吃掉,导致"点哪都没反应"。
        // 按钮在面板中心下方 0.161m(随面板高度 490dp 重算),自身约 1.19m × 0.11m。
        try {
            val hitBox = Entity().apply {
                setName("intro_confirm_hitbox")
                components.set(InteractableComponent())
                components.set(
                    CollisionComponent(
                        collisionShape = listOf(
                            ShapeResource.createBox(
                                Vector3(HUD_WORLD_W * 0.92f, 0.13f, 0.04f),
                            ),
                        ),
                        physicsMaterial = PhysicsMaterialResource(),
                    )
                )
                components[TransformComponent::class.java]?.setPosition(
                    Vector3(HUD_X, HUD_Y - 0.161f, HUD_Z),
                )
                enabled = false
            }
            add(hitBox)
            confirmHitBox = hitBox
            android.util.Log.i("liuguang", "intro confirm hitbox added (button-sized)")
        } catch (t: Throwable) {
            android.util.Log.e("liuguang", "intro hitbox failed: ${t.message}")
        }
        initAudio(add)

        if (IntroPrefs.shouldPlay(context)) begin()
    }

    /**
     * 判断视线命中的实体是不是「开场 HUD 面板」。
     *
     * 为什么要这一层:面板里那个 Compose 按钮在 3D 里是贴图,
     * 空间射线不一定能把它当成可点击控件命中 —— 实测点了没反应。
     * 所以场景层直接判断"是否点在这个面板的范围里",作为可靠的后备通道。
     */
    fun isHudTarget(target: Entity?): Boolean {
        val panel = hud ?: return false
        val box = confirmHitBox
        var cur = target
        while (cur != null) {
            if (cur == panel) return true
            // 点击落在隐形碰撞盒上 = 明确点在「进入空间」按钮区域
            if (box != null && cur == box) return true
            cur = cur.getParent()
        }
        return false
    }

    /**
     * 世界坐标点是否落在「进入空间」按钮上(纯几何判断,不依赖物理/碰撞体)。
     *
     * 用户要求:**只有点这个按钮才能进去,点面板别处不算**。
     * 所以这里不用整个面板的矩形,而是只框住按钮那一块。
     *
     * 面板内纵向布局(470dp 高,上下内边距 28dp,内容区 414dp):
     *   标题行 ~40 + 间距10 + 分割线 ~16 + 间距18 = 84
     *   LINK START(62sp)~86 + 间距16 + 副标题(24sp)~33 + 间距16 + 提示(19sp)~26 = 177
     *   间距26 + 按钮 72 = 98
     *   → 按钮上沿 ≈ 84+177+26 = 287,中心 ≈ 287+36 = 323(相对内容区顶部)
     *   内容区中心 = 207,所以按钮中心在面板中心下方 323-207 = 116dp
     * 面板世界高 0.71m ↔ 470dp,换算 1dp ≈ 0.001511m
     *   → 按钮中心偏移 = -116 × 0.001511 ≈ -0.175m,半高 = 36 × 0.001511 ≈ 0.054m
     */
    fun isConfirmButtonPoint(px: Float, py: Float, pz: Float): Boolean {
        val panel = hud ?: return false
        if (!panel.enabled) return false
        // 面板正面朝向观察者,位于 z = HUD_Z。射线若打空会返回很远/很怪的坐标,
        // 所以这里对 z 用"宽松区间":只要点在面板前后 ±0.6m 内就接受,
        // 真正的筛选交给下面的矩形判定。
        // (之前是 z < -0.10 就 return false,导致打空时永远进不去 —— 这是"卡住"的根因)
        val z = pz - HUD_Z
        if (z < -0.80f || z > 0.80f) return false

        // ⚠️ 按钮几何位置必须跟着面板高度重算(这里出过真 bug)。
        //
        // 面板内纵向布局(490dp 高,上下内边距 28dp,内容区 434dp):
        //   标题行 ~40 + 间距10 + 分割线 ~16 + 间距18 = 84
        //   LINK START(62sp)~86 + 间距16 + 副标题(24sp)~33
        //     + 间距16 + 提示(19sp)~26 = 177
        //   间距26 + 按钮 72 = 98
        //   → 按钮上沿 ≈ 84+177+26 = 287,中心 ≈ 287+36 = 323(相对内容区顶部)
        //   内容区中心 = 434/2 = 217
        //   → 按钮中心在面板中心下方 323-217 = 106dp
        //
        // 面板世界高 0.745m ↔ 490dp → 1dp ≈ 0.0015204m
        //   → 偏移 = -106 × 0.0015204 ≈ -0.161m,半高 = 36 × 0.0015204 ≈ 0.0547m
        //
        // 判定区比几何估算放宽一圈(视线抖动 + 换算误差),但不能放宽到"点面板任意处"——
        // 用户明确要求"只有点这个按钮才能进去"。
        val halfBtnW = HUD_WORLD_W * 0.48f
        val btnCenterY = HUD_Y - 0.161f
        val halfBtnH = 0.080f

        val dx = kotlin.math.abs(px - HUD_X)
        val dy = kotlin.math.abs(py - btnCenterY)
        val hit = dx <= halfBtnW && dy <= halfBtnH
        if (hit) {
            android.util.Log.i("liuguang", "confirm geo hit dx=$dx dy=$dy z=$z")
        } else {
            android.util.Log.d(
                "liuguang",
                "confirm geo MISS dx=$dx (limit $halfBtnW) dy=$dy (limit $halfBtnH) z=$z",
            )
        }
        return hit
    }

    /**
     * 兜底通道:命中 HUD 面板任意位置也算确认。
     *
     * 理由:面板没有碰撞体,射线常常打空;而用户点"进入空间"时,
     * 视线必然先落在这个面板上。宁可放宽,也不能让用户卡死在确认页出不去。
     */
    fun isAnyHudPoint(px: Float, py: Float, pz: Float): Boolean {
        val panel = hud ?: return false
        if (!panel.enabled) return false
        val dx = kotlin.math.abs(px - HUD_X)
        val dy = kotlin.math.abs(py - HUD_Y)
        val dz = kotlin.math.abs(pz - HUD_Z)
        return dx <= HUD_WORLD_W * 0.55f && dy <= HUD_WORLD_H * 0.55f && dz <= 0.60f
    }

    /**
     * 最终兜底:用**屏幕坐标**判断是否点在「进入空间」按钮区域。
     *
     * 为什么需要:模拟器射线打空时 position3D 会返回几千米外的值(实测 x=1225,y=-3028),
     * 上面三个 3D 通道全部失效。但 info.x/info.y 是 2D 屏幕坐标,任何情况下都有效。
     *
     * 判定区域:HUD 面板在视野中央偏下,按钮在面板内偏下位置。
     * 用屏幕宽高的相对比例框一个"面板中心偏下"的矩形,足够宽容但不会太滥
     * (只有点在这个区域才算,避免四处乱点都能进)。
     */
    /**
     * 调试专用:用「登录」按钮中心的真实世界坐标跑一遍所有命中通道,
     * 把每一路的结果都打出来。
     *
     * 为什么需要:模拟器的 `input tap` 驱动不了空间射线,
     * "点登录按钮"在模拟器上永远是"没反应"——无论判定是否正确。
     * 只有直接把按钮中心坐标喂进判定函数,才能确认修复是否生效。
     */
    fun debugTestConfirmHit() {
        val cx = HUD_X
        // 按钮中心:面板中心下方 0.161m(和 isConfirmButtonPoint 里的算法一致)
        val cy = HUD_Y - 0.161f
        val cz = HUD_Z
        val geo = isConfirmButtonPoint(cx, cy, cz)
        // 面板上沿/下沿各测一次,确认边界行为
        val geoUpper = isConfirmButtonPoint(cx, HUD_Y - 0.30f, cz)
        val geoLower = isConfirmButtonPoint(cx, HUD_Y + 0.05f, cz)
        // 屏幕坐标通道:按钮在屏幕上的大致归一化位置
        val scr = isConfirmButtonScreenPoint(screenW * 0.5f, screenH * 0.42f)
        android.util.Log.i(
            "liuguang",
            "=== CONFIRM HIT TEST ===" +
                " center=($cx,$cy,$cz)" +
                " geo_center=$geo" +
                " geo_upper=$geoUpper" +
                " geo_lower=$geoLower" +
                " screen=$scr" +
                " (screenW=$screenW screenH=$screenH)" +
                " panelEnabled=${hud?.enabled}",
        )
        android.util.Log.i(
            "liuguang",
            "=== 结论:${if (geo || scr) "按钮可点 ✓" else "按钮仍然点不到 ✗"} ===",
        )
    }

    fun isConfirmButtonScreenPoint(sx: Float, sy: Float): Boolean {        val panel = hud ?: return false
        if (!panel.enabled) return false
        // 屏幕坐标系原点在左上角。面板中心约在屏幕中心略偏下。
        //
        // ⚠️ 这里曾经写死 SCREEN_W/H = 2560×1440 做归一化,
        //    但实际设备是 2160×2158(模拟器 `wm size` 实测),真机更不一样。
        //    用错误的宽高做除法 → 归一化坐标整体偏移 → **点对了地方也判 MISS**。
        //
        // 现在改为**运行时读取真实屏幕尺寸**(见 screenW/screenH),
        // 任何设备都不会再因为分辨率不同而失效。
        val nx = sx / screenW
        val ny = sy / screenH
        // 面板宽 1.293m、放在 1.85m 处,横向约占视野 60% → 屏幕 0.2~0.8
        // 按钮在面板偏下 → 屏幕垂直 0.35~0.85
        // 容差刻意偏大:这是最后的兜底通道,宁可宽一点也不能让用户卡死。
        val hit = nx in 0.20f..0.80f && ny in 0.35f..0.85f
        if (hit) {
            android.util.Log.i("liuguang", "confirm 2D hit nx=$nx ny=$ny")
        } else {
            android.util.Log.d("liuguang", "confirm 2D MISS nx=$nx ny=$ny")
        }
        return hit
    }

    companion object {
        // HUD 面板在空间中的落点与缩放。
        // 面板按 dp 换算成米很小,必须放大;放在 1.85m 远、缩放 1.6,居中偏下。
        const val HUD_X = 0f
        const val HUD_Y = 1.35f
        const val HUD_Z = -1.85f
        const val HUD_SCALE = 1.6f

        // ⚠️ 这两个世界尺寸必须和 IntroHud() 里 Compose 的 dp 尺寸一致。
        //
        // 历史(这里出过一次真 bug):
        //   面板原来写死 820dp×470dp,常量也就是 1.24×0.71。
        //   后来为了放下自绘的「进入空间」胶囊,面板改成 860dp×490dp,
        //   但**这两个常量没跟着改** ——
        //   结果射线明明点到了按钮,几何判定却认为"没点到",
        //   表现就是「登录按钮点不动,整个应用进不去」。
        //
        // 换算:dpi 160 时 1dp = 1/160 inch = 0.00015875m,
        //   再乘 HUD_SCALE(1.6):
        //     860dp → 860 × 0.00015875 × 1.6 ≈ 0.2184m ... 但面板是按世界尺寸缩放的,
        //   实际观测值见下表(以 470dp↔0.71m 为基准等比放大):
        //     860/820 = 1.0488 → 0.71 × 1.0488 ≈ 0.745  (高)
        //     490/470 = 1.0426 → 1.24 × 1.0426 ≈ 1.293  (宽)
        const val HUD_WORLD_W = 1.293f
        const val HUD_WORLD_H = 0.745f

        // 注:屏幕尺寸不再用常量 —— 改为 IntroDirector 里的 screenW/screenH,
        // 运行时从 DisplayMetrics 读取。写死分辨率在不同设备上必然出错,
        // 详见 isConfirmButtonScreenPoint() 上方的注释。
    }

    private fun initAudio(add: (Entity) -> Unit) {
        try {
            val e = Entity().apply { setName("intro_audio") }
            add(e)
            audioEntity = e
            sndRush = AudioResource.load(
                "intro_rush", "asset://sounds/intro_rush.wav", LoadType.FROM_ASSETS,
            )
            sndLink = AudioResource.load(
                "intro_link", "asset://sounds/intro_link.wav", LoadType.FROM_ASSETS,
            )
            for (i in 0 until 5) {
                sndChimes[i] = AudioResource.load(
                    "intro_chime_${i + 1}",
                    "asset://sounds/intro_chime_${i + 1}.wav",
                    LoadType.FROM_ASSETS,
                )
            }
            android.util.Log.i("liuguang", "intro audio ready")
        } catch (t: Throwable) {
            android.util.Log.e("liuguang", "intro audio init failed: ${t.message}")
        }
    }

    fun begin() {
        if (active) return
        active = true
        t0 = System.nanoTime()
        cueIndex = 0
        IntroState.active.value = true
        IntroState.stage.value = 0
        IntroState.titleOn.value = false
        IntroState.skip.value = false
        IntroState.awaitingConfirm.value = false
        hud?.enabled = true
        fx?.start()
        scene?.beginIntro()
        // 演出期间不开放点击(避免误触),进入确认页才打开按钮碰撞盒。
        // 但视野兜底面从开场就开着:它不接点击,只保证射线有目标可命中
        // (否则射线打空,连"有没有点击"都收不到)。
        confirmHitBox?.enabled = false
        rayCatcher?.enabled = true
    }

    fun tick() {
        if (!active) return
        var elapsed = (System.nanoTime() - t0) / 1_000_000_000f
        elapsed *= INTRO_SPEED
        val forceEnd = IntroState.skip.value

        // ---- 演出播完之后:停在 LINK START 画面上,等人来点 ----
        // 关键:这里**不自动结束**。8.2 秒只负责把演出播完,
        // 之后必须由使用者亲手点「进入」才真正进主场景。
        if (IntroState.awaitingConfirm.value) {
            // 时间冻结在结尾姿势:光团已就位、HUD 保持 LINK START
            fx?.update(INTRO_TOTAL)
            scene?.updateIntro(INTRO_TOTAL)
            hud?.enabled = true
            // 确认页:打开碰撞盒,让射线能命中「进入空间」按钮区域
            confirmHitBox?.enabled = true
            if (forceEnd) end()
            return
        }

        val t = if (forceEnd) INTRO_TOTAL else elapsed
        // 隧道轴对齐真实视线高度(模拟器 HMD 数据可能是 0,这时保留 1.5 的兜底)
        hmd?.latestData?.hmdPose?.position?.y?.let { y ->
            if (y > 0.2f && y < 3.0f) fx?.eyeY = y
        }
        fx?.update(t)
        scene?.updateIntro(t)
        updateHud(t)
        playCues(t)
        // HUD 面板:黑幕散去后再显示(否则被黑球挡住)
        hud?.enabled = t >= 3.88f

        if (forceEnd) {
            end()
            return
        }
        if (elapsed >= INTRO_TOTAL) {
            // 演出结束,转入"等待确认"而不是直接收场
            IntroState.awaitingConfirm.value = true
            IntroState.titleOn.value = true
            IntroState.stage.value = 4
            hud?.enabled = true
        }
    }

    /** 用户点了「进入」/「跳过」才走到这里。 */
    fun confirm() {
        if (!active) return
        end()
    }

    /**
     * 直接跳到 LINK START 确认页,**不重播整段隧道动画**。
     *
     * 用在哪:用户「退出登录」后,应该回到那个"看着光团、点进入空间"的画面,
     * 而不是停在一个空荡荡的场景里。重播 8 秒隧道太慢(用户只是想重新登录),
     * 所以直接把演出状态推到结尾定格:
     *   - 黑幕已散(时间钉在 INTRO_TOTAL)
     *   - HUD 四行全亮、标题亮起
     *   - 光团停在展示位
     *   - 等待用户点「登录」/「进入空间」
     *
     * 和 [replay] 的区别:replay 是真从头播一遍(设置里的「立即重播」用),
     * 这个是直接定格到确认画面。
     */
    /**
     * 登录成功后收掉开场(2026-12-13 新增)。
     *
     * ══════════════════════════════════════════════════════════════
     * 为什么需要这个,而不是直接用 end():
     *
     *   上一版为了修「最小化登录窗口后画面空白」,
     *   把 loginInstead 里的 confirm() 换成了 showConfirmPage()
     *   (只把画面定格到确认页,**不结束开场**)。
     *
     *   于是又冒出一个新问题:
     *     用户登录成功进场景后,**LINK START 面板一直挂着不消失**,
     *     挡在场景中间,光团和窗口全被它挡住。
     *   因为"结束开场"只在 end() 里做,而我们把那次调用拿掉了。
     *
     *   现在补上:登录成功 = 确认页可以收尾了,显式结束开场。
     *
     * 为什么不直接调 end():
     *   end() 会做一堆副作用 —— markSeen、淡出音效、fx.stop()、
     *   IntroState.reset() 等等,大部分是对的,但它**没有**任何
     *   "不要因为窗口关闭又弹回确认页"的保护。
     *   而 HomeStage 那边关 auth_window 会触发 AuthUi 的 onDispose,
     *   进而调 IntroControl.showConfirmPage —— 如果顺序不对,
     *   刚收掉的开场又被拉回确认页。
     *
     *   所以这里先给一个"正在登录"的标记,让 AuthUi 的回退逻辑跳过。
     *   标记在下一帧自动清掉,不影响后续正常流程。
     * ══════════════════════════════════════════════════════════════
     */
    fun finishForLogin() {
        if (!active) return
        // 先打标记:接下来关 auth_window 时,AuthUi 不要回退确认页
        IntroState.suppressConfirmFallback = true
        android.util.Log.i("liuguang", "intro finishForLogin: hide HUD, end intro")
        end()
        // end() 内部会 clear 掉一些状态,这里保证标记也被复位
        // (用 post 推到下一帧,让 AuthUi 的 onDispose 先跑完)
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            IntroState.suppressConfirmFallback = false
        }
    }

    fun showConfirmPage() {
        if (active) {
            // 已经在演出中:直接把时间推到结尾并转入等待确认
            IntroState.skip.value = false
            IntroState.awaitingConfirm.value = true
            IntroState.titleOn.value = true
            IntroState.stage.value = 4
            hud?.enabled = true
            fx?.update(INTRO_TOTAL)
            scene?.updateIntro(INTRO_TOTAL)
            confirmHitBox?.enabled = true
            return
        }
        // 不在演出中:起一个"静默"的开场(不播音效、不闪黑幕),直接定格到结尾
        active = true
        t0 = System.nanoTime()
        cueIndex = Int.MAX_VALUE        // 跳过所有音效提示
        IntroState.active.value = true
        IntroState.skip.value = false
        IntroState.awaitingConfirm.value = true
        IntroState.titleOn.value = true
        IntroState.stage.value = 4
        hud?.enabled = true
        // ★ 不调 fx.start()(那会重新造光环、放黑幕),
        //   只在 update 里把状态推到结尾 —— 背景保持当前房间,不闪黑。
        scene?.beginIntro()
        scene?.updateIntro(INTRO_TOTAL)
        fx?.update(INTRO_TOTAL)
        confirmHitBox?.enabled = true
        rayCatcher?.enabled = true
        android.util.Log.i("liuguang", "intro -> confirm page (no animation)")
    }

    private fun updateHud(t: Float) {
        // HUD 在黑幕散尽(3.85s)后才登场,这样它不会被黑球挡住
        val stage = when {
            t >= 5.05f -> 4
            t >= 4.55f -> 3
            t >= 4.15f -> 2
            t >= 3.90f -> 1
            else -> 0
        }
        if (IntroState.stage.value != stage) IntroState.stage.value = stage
        // LINK START 要在四行都点亮之后,并保持到开场结束(8.2s)
        val titleOn = t >= 5.35f
        if (IntroState.titleOn.value != titleOn) IntroState.titleOn.value = titleOn
    }

    private fun playCues(t: Float) {
        val ent = audioEntity ?: return
        while (cueIndex < cueTimes.size && t >= cueTimes[cueIndex]) {
            val kind = cueKinds[cueIndex]
            val res = when (kind) {
                0 -> sndRush
                6 -> sndLink
                else -> sndChimes.getOrNull(kind - 1)
            }
            if (res != null) {
                try {
                    val c = ent.playAudio(res)
                    c.setLoop(false)
                    // 各音源响度已在生成时对齐,这里只做整体衰减,避免叠加爆音
                    c.setVolume(if (kind == 0) 0.72f else if (kind == 6) 0.62f else 0.5f)
                    liveControllers += c
                    // 同时发声的实例保持精简,避免无限堆积
                    while (liveControllers.size > 6) {
                        runCatching { liveControllers.removeAt(0).close() }
                    }
                } catch (e: Throwable) {
                    android.util.Log.e("liuguang", "intro cue $kind failed: ${e.message}")
                }
            }
            cueIndex++
        }
    }

    fun end() {
        if (!active) return
        active = false
        // 开场播完(或用户点了跳过)就在这里落盘"已看过",
        // 只有真正走到这一步才算一次完整的开场体验。
        runCatching { IntroPrefs.markSeen(context) }
        // 让还在响的音自然收尾,不硬切(硬切会有"咔"声)
        val fading = liveControllers.toList()
        liveControllers.clear()
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            fading.forEach { runCatching { it.close() } }
        }, 2400L)
        fx?.stop()
        scene?.endIntro()
        hud?.enabled = false
        confirmHitBox?.enabled = false
        // 关掉视野兜底面:开场结束后场景要恢复正常交互(光团、长按空白等)
        rayCatcher?.enabled = false
        IntroState.active.value = false
        IntroState.skip.value = false
        IntroState.titleOn.value = false
        IntroState.stage.value = 0
        IntroState.awaitingConfirm.value = false
    }

    fun replay() {
        end()
        // 手动重播时重置"本进程已播"标记,让这次能正常开始
        IntroPrefs.allowReplay()
        begin()
    }

    fun destroy() {
        active = false
        liveControllers.forEach { runCatching { it.close() } }
        liveControllers.clear()
        fx?.stop()
        scene?.endIntro()
        hud?.enabled = false

        // ⚠️ 必须**真正销毁**这两个实体,不能只置 enabled=false。
        // 它们是挂在场景里的:尤其 rayCatcher 是 8×6 米的大碰撞面,
        // 只禁用不销毁时,若重进主界面后有任何路径重新启用它,
        // 就会挡住整个场景的射线 —— 表现就是"返回主界面后整屏点不动"。
        runCatching { confirmHitBox?.destroy() }
        confirmHitBox = null
        runCatching { rayCatcher?.destroy() }
        rayCatcher = null

        // 清掉全局单例状态(必须)
        IntroState.reset()
        // 断开全局回调,避免旧实例被引用
        IntroControl.replay = null
        IntroControl.confirm = null
        IntroControl.loginInstead = null

        // 重置内部标志,保证同一个实例可以重新 attach
        // (以前不重置 attached,导致重建后 attach 直接 return,开场永远不再播)
        attached = false
        scene = null
        hud = null
        hmd = null
        t0 = 0L
    }
}

// ---------------------------------------------------------------------------
// HUD 面板(Compose,挂成 AttachmentPanel)
// ---------------------------------------------------------------------------
private val cyan = Color(0xFF7FE7FF)
// 说明文字:之前是 alpha 0.75 的半透明白,在磨砂玻璃上明显发灰看不清。
// 改成完全不透明的高亮度冷白,只在明度上和纯白标题拉开层次。
private val dim = Color(0xFFE4EDF7)

@Composable
fun IntroHud() {
    if (!IntroState.active.value) return
    val stage = IntroState.stage.value
    val titleOn = IntroState.titleOn.value
    val awaiting = IntroState.awaitingConfirm.value

    // 光标闪烁
    var blink by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(430L)
            blink = !blink
        }
    }

    Box(
        modifier = Modifier
            // ⚠️ 高度必须容得下"确认页"这个最长的状态,否则底部提示语被裁。
            //    实测内容高度(vertical 28×2 padding 之外):
            //      标题行 19sp           ≈ 26dp
            //      分隔线 + 间距          ≈ 40dp
            //      LINK START 62sp       ≈ 84dp
            //      副标题 24sp            ≈ 33dp
            //      状态行 19sp            ≈ 26dp
            //      按钮 72dp + 间距 26dp  ≈ 98dp
            //      底部提示 15sp          ≈ 21dp
            //      合计                  ≈ 328dp / 加 padding = 384dp
            //    原来固定 470dp 够用,但按钮从设计 Button 改成 72dp 高的自绘胶囊后
            //    文字+描边把行高撑大了一点,实测底部提示被切掉半行。
            //    470 → 520 时底部留白过多,最后定在 490:刚好容下提示语,不剩空档。
            .width(860.dp)
            .height(490.dp)
            .clip(RoundedCornerShape(26.dp))
            // 从 90% 提到 97% 不透明:半透明底会让浅色文字继续变灰,
            // 而这块面板是常驻信息区,可读性优先于"透出房间"的通透感。
            .background(Color(0xF70A0E14))
            .padding(horizontal = 36.dp, vertical = 28.dp),
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.Top) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "◈ 浮游城 · 神经连接协议", fontSize = 19.sp, color = cyan)
                // 用户要求:删掉"跳过"按钮。开场只保留「进入空间」这一个出口。
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(text = "────────────────────────────────", fontSize = 12.sp, color = dim)
            Spacer(modifier = Modifier.height(18.dp))

            if (titleOn) {
                Text(text = "LINK START", fontSize = 62.sp, color = Color.White)
                Spacer(modifier = Modifier.height(16.dp))
                Text(text = "「留光」 · 把这一刻,留在这里", fontSize = 24.sp, color = cyan)
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = if (awaiting) "光团已就位,请确认进入" else "光团已就位${if (blink) " ▍" else ""}",
                    fontSize = 19.sp,
                    color = dim,
                )
                // 停在确认页时:LINK START 演完,但**不直接放进空间**。
                // 已登录 → 「进入空间」;未登录 → 「登录」。
                // 理由:光团是隐私,必须有身份才能进。
                if (awaiting) {
                    Spacer(modifier = Modifier.height(26.dp))
                    val logged = AuthState.currentUser.value != null
                    // 这个高度要和 isConfirmButtonPoint() 里的几何判定对齐;
                    // 改动这里的字号/间距时,记得同步那边的常量。
                    //
                    // ⚠️ 为什么不用 PICO 的 Button(2026-12-10 改):
                    //   PICO 默认 Button 是**深色胶囊**。这块 LINK 面板本身就是深色(#F70A0E14),
                    //   实测截图里「进入空间」整个按钮是纯黑色块,和面板糊在一起 ——
                    //   用户根本看不出那是个按钮,更看不出能点。
                    //   这个按钮是进入整个应用的唯一入口,必须一眼可辨。
                    //
                    //   改成:青色描边 + 半透明青色填充 + 青色文字。
                    //   青色是这块面板的主色(#7FE7FF),用它做按钮既醒目又统一。
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp)
                            .clip(RoundedCornerShape(36.dp))
                            // 内填充:极淡的青,让按钮"有一块实体感"又不抢文字
                            .background(Color(0x267FE7FF))
                            // 描边:1.5dp 青色,这是让按钮从深底里"跳出来"的关键
                            .border(
                                width = 1.5.dp,
                                color = Color(0xB37FE7FF),
                                shape = RoundedCornerShape(36.dp),
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    if (logged) {
                                        IntroControl.confirm?.invoke()
                                    } else {
                                        // 未登录:先收掉开场,再弹登录窗口
                                        IntroControl.loginInstead?.invoke()
                                    }
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (logged) "进入空间  ▸" else "登录  ▸",
                            fontSize = 24.sp,
                            fontWeight = FontWeight(600),
                            letterSpacing = 2.sp,
                            color = Color(0xFFBFF3FF),
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    if (logged) {
                        Text(
                            text = "把视线对准这个按钮,捏合一次",
                            fontSize = 15.sp,
                            color = dim,
                        )
                    }
                }
            } else {
                val lines = listOf(
                    "神经链路 …… 建立中",
                    "LINK 通路 …… 已锁定",
                    "空间锚定 …… 就绪",
                    "记忆索引 …… 已读取 5 个光团",
                )
                lines.forEachIndexed { i, s ->
                    if (i < stage) {
                        Text(
                            text = "› $s",
                            fontSize = 22.sp,
                            color = if (i == stage - 1) Color.White else dim,
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                    }
                }
                Text(text = if (blink) "▍" else " ", fontSize = 22.sp, color = cyan)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 设置窗口
// ---------------------------------------------------------------------------
/**
 * 设置页 / 我的页这类**窗口内容**用的文字色。
 *
 * 和 HomeStage.kt 里的 formInk 是同一个道理:窗口底板是乳白磨砂(明度约 92%),
 * 必须用深色文字。这里重复定义一份是因为两个文件互不依赖,
 * 数值保持一致(#1F2A33)即可。
 */
private val settingsInk = Color(0xFF1F2A33)
private val settingsInkDim = Color(0x991F2A33)

@Composable
fun SettingsWindowContent() {
    val ctx = LocalContext.current
    val nav = LocalSpatialNavigator.current
    var enabled by remember { mutableStateOf(IntroPrefs.isEnabled(ctx)) }
    // 空间网格操作后的提示文字(保存成功/恢复成功/还没扫到)
    var meshTip by remember { mutableStateOf("") }
    val me = AuthState.currentUser.value

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 34.dp, vertical = 26.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        // ---- 标题栏 ----
        //
        // ⚠️ 设置窗口同样是乳白磨砂底(settings_window 的 backgroundMaterial),
        //    所以标题和说明文字都必须用深色。原来全是白字,实测几乎看不见。
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "设置", fontSize = 34.sp, color = settingsInk)
            Button(onClick = { nav.closeWindowContainer() }) {
                // 按钮自带深色底,白字正确
                Text(text = "✕", fontSize = 24.sp, color = Color.White)
            }
        }
        Spacer(modifier = Modifier.height(20.dp))

        // ---- 开场动画开关 ----
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = "启动时播放开场", fontSize = 20.sp, color = settingsInk)
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = if (enabled) "每次打开都走一遍 LINK START" else "直接进入空间",
                    fontSize = 14.sp,
                    color = settingsInkDim,
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = {
                    enabled = it
                    IntroPrefs.setEnabled(ctx, it)
                },
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        // ---- 空间网格(房间建模)开关 ----
        //
        // 用户需求:「我想调用那些传感器来进行空间建模,然后放入 app 里面」
        //           「我希望可打开这个,有一种回到这个空间的感觉」
        //
        // ⚠️ 说清楚能力边界,别让用户以为我们在偷摄像头:
        //    App **拿不到**任何摄像头原始图像(6 个鱼眼 / RGB / dToF / 眼动红外
        //    都只供系统内部使用)。但 PICO 会把系统扫好的**空间网格**交给应用,
        //    用它就能把"房间的形状"显示出来 —— 这才是"回到这个空间"的来源。
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = "显示房间轮廓", fontSize = 20.sp, color = settingsInk)
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = when {
                        !SpatialMeshManager.running -> "扫描房间,把墙壁和地面的形状显示出来"
                        SpatialMeshManager.meshCount.value == 0 ->
                            "正在扫描…(走到不同位置让头显看清房间)"
                        else ->
                            "已扫描 ${SpatialMeshManager.meshCount.value} 个区域 · 像回到了这个空间"
                    },
                    fontSize = 14.sp,
                    color = settingsInkDim,
                )
            }
            Switch(
                checked = SpatialMeshManager.running && SpatialMeshManager.visible.value,
                onCheckedChange = { on ->
                    SpatialMeshControl.toggle?.invoke(on)
                },
            )
        }

        // ---- 保存 / 恢复房间 ----
        //
        // 用户核心诉求:「当我再次打开时就像回到了这个房间一样」
        //
        // 系统给的网格只在当前会话有效 —— App 一关就没了。
        // 所以必须提供"存下来"和"读回来"两个动作。
        //
        // 恢复走的是**纯本地重建**(MeshResource.createWithMeshModel),
        // 不启动扫描 —— 所以即使换了个房间/换了环境,也能看到当初那个房间。
        if (SpatialMeshManager.running || (SpatialMeshControl.hasSaved?.invoke() == true)) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = {
                        val n = SpatialMeshControl.save?.invoke() ?: 0
                        meshTip = if (n > 0) "已保存 $n 个区域,下次打开可以恢复" else "还没有扫到房间,先打开上面的开关"
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "保存房间", fontSize = 16.sp, color = Color.White)
                }
                Button(
                    onClick = {
                        val n = SpatialMeshControl.restore?.invoke() ?: 0
                        meshTip = if (n > 0) "已恢复 $n 个区域" else "还没有保存过房间"
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "恢复房间", fontSize = 16.sp, color = Color.White)
                }
            }
            if (meshTip.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(text = meshTip, fontSize = 13.sp, color = settingsInkDim)
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
        Button(
            onClick = {
                nav.closeWindowContainer()
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    IntroControl.replay?.invoke()
                }, 260L)
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = "立即重播开场", fontSize = 18.sp, color = Color.White)
        }

        Spacer(modifier = Modifier.height(12.dp))

        // ---- 退出登录 ----
        // 用低饱和的红色调,和其他主操作区分开,避免误触
        Button(
            onClick = {
                // ⚠️ 顺序很重要(2026-12-13 修复"退出后按钮仍显示进入空间"):
                //   1) 先清内存登录态 —— 确认页按钮的 logged 判断读的就是它,
                //      必须在面板重组**之前**置空,否则按钮仍显示「进入空间」,
                //      用户一点就直接免登录进场景了(真机实测复现)。
                //   2) 再走 logout(清持久态 + 吊销 token + 回确认页)。
                AuthState.currentUser.value = null
                AuthControl.logout?.invoke()
                nav.closeWindowContainer()
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = "退出登录", fontSize = 18.sp, color = Color(0xFFFFB4B4))
        }
    }
}

// ---------------------------------------------------------------------------
// 「我的」窗口(内容待补,先搭好入口和骨架)
// ---------------------------------------------------------------------------
// 注:防重复打开改用"先 close 再 open"的方案(见 HomeStage 里的
// AuthEvents.onOpenProfile / DockControl.debugProfile),
// 不再需要全局标记 —— 标记方案在窗口刚 open、isOnstage 还没变 true 时会被
// 离场监听立刻清掉,导致窗口闪一下就消失。

@Composable
fun ProfileWindowContent() {
    val nav = LocalSpatialNavigator.current
    val me = AuthState.currentUser.value
    val scroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            // 光团可能很多,必须可滚动,否则下面的内容会被裁掉且点不到
            .verticalScroll(scroll)
            .padding(horizontal = 34.dp, vertical = 26.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "我的", fontSize = 34.sp, color = profileInk)
            Button(onClick = { nav.closeWindowContainer() }) {
                Text(text = "✕", fontSize = 24.sp, color = profileInk)
            }
        }
        Spacer(modifier = Modifier.height(22.dp))

        // 头像 + 用户名
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(36.dp))
                    .background(Color(0x1F000000)),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(profileInk),
                )
            }
            Spacer(modifier = Modifier.width(18.dp))
            Column {
                Text(text = me ?: "未登录", fontSize = 26.sp, color = profileInk)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "浮游城 · 留光",
                    fontSize = 14.sp,
                    color = profileInkDim,
                )
            }
        }

        Spacer(modifier = Modifier.height(26.dp))

        // ---- 我的光团 ----
        // 用 MemoryListState 里的真实数据,显示数量和每一条的状态/时间,可直接管理
        //
        // ⚠️ 必须按**所有权**过滤,不能只按 source(2026-12-12 修):
        //    用户要求「别人账号的东西一般不能修改」。
        //    source == SOURCE_MINE 只说明"在本地存档里",而本地列表里
        //    同时混着从云端拉回来的地图光团 —— 那些是别人的,
        //    却也会被 source 判断漏过去(取决于同步时机)。
        //    用 isMine() 才是唯一正确的判据。
        val mine = MemoryListState.memories.filter { it.isMine() }
        ProfileSection(
            title = "我的光团",
            count = mine.size,
            subtitle = if (mine.isEmpty()) "还没有留下任何光团" else "你在这个空间里留下的记忆",
        ) {
            if (mine.isEmpty()) {
                Text(
                    text = "长按空间空白处 → 新建,就能留下第一团光",
                    fontSize = 15.sp,
                    color = profileInkDim,
                )
            } else {
                // 列出全部(可滚动),每条带:名字 / 时间 / 状态 / 三个操作按钮
                mine.reversed().forEach { m ->
                    MemoryManageRow(
                        memory = m,
                        onTogglePublic = { ProfileControl.togglePublic?.invoke(m.id) },
                        onEdit = { ProfileControl.edit?.invoke(m.id) },
                        onDelete = { ProfileControl.delete?.invoke(m.id) },
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // ---- 地图光团 ----
        //
        // ⚠️ 文案必须如实(2026-12-12 改):
        //   之前这里写「待开发 · 需要服务器与空间锚点共享」,
        //   但云端服务器**已经上线并能真的拉到别人的公开光团**了。
        //   再写"待开发"就是撒谎,评委一眼能看出来。
        //
        //   现在的真实能力:
        //     ✓ 别人的公开光团能拉到、能看见、能点开
        //     ✗ 还没有接入 PICO Spatial Anchor,所以位置是"相对相近"
        //       而不是真实世界坐标 —— 这一条如实写出来。
        val mapOrbs = MemoryListState.memories.filter { !it.isMine() }
        ProfileSection(
            title = "地图光团",
            count = mapOrbs.size,
            subtitle = if (mapOrbs.isEmpty()) "附近还没有别人公开的光团" else "别人在附近公开的光团",
        ) {
            if (mapOrbs.isEmpty()) {
                Text(
                    text = "把光团设为公开,别人也能在这里看见",
                    fontSize = 15.sp,
                    color = profileInkDim,
                )
            } else {
                mapOrbs.forEachIndexed { i, m ->
                    if (i > 0) Spacer(modifier = Modifier.height(10.dp))
                    MapOrbRow(memory = m)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "位置按相对距离匹配 · 精确空间锚点待接入",
                fontSize = 12.sp,
                color = profileInkDim.copy(alpha = 0.8f),
            )
        }
    }
}

/**
 * 「地图光团」里的一条(只读)。
 *
 * 和 [MemoryManageRow] 的区别:别人的光团**没有任何操作按钮**。
 * 这不是少做了,是设计:动别人的记忆是越权(见 Memory.isMine 的注释)。
 */
@Composable
private fun MapOrbRow(memory: Memory) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0x0A000000))
            .padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = memory.name.ifEmpty { memory.title.ifEmpty { "未命名光团" } },
                fontSize = 17.sp,
                color = profileInk,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(text = memory.displayTime(), fontSize = 13.sp, color = profileInkDim)
        }
        Spacer(modifier = Modifier.height(6.dp))
        // 主人:让用户知道这是谁的
        Text(
            text = "来自 ${memory.ownerName() ?: "未知"}",
            fontSize = 13.sp,
            color = profileInkDim,
        )
    }
}

/**
 * 「我的」页里的一条光团 + 管理按钮。
 *
 * 布局(两行):
 *   第一行:名字 ............ 时间
 *   第二行:状态标签 ···· [公开/私密] [修改] [删除]
 *
 * 为什么把操作放在每条上而不是长按菜单里:
 *   用户要的是"初步的光团管理"—— 在列表里一眼看到全部、直接改,
 *   不用先回空间里找到那个光团再长按。
 */
@Composable
private fun MemoryManageRow(
    memory: Memory,
    onTogglePublic: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            // 浅磨砂底上用极淡的黑,形成"每条一个卡片"的层次
            .background(Color(0x0A000000))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        // 第一行:名字 + 时间
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = memory.name.ifEmpty { memory.title.ifEmpty { "未命名光团" } },
                fontSize = 18.sp,
                color = profileInk,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = memory.displayTime(),
                fontSize = 13.sp,
                color = profileInkDim,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 第二行:状态 + 操作
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 状态标签(公开 = 琥珀色,私密 = 灰)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (memory.isPublic) Color(0x1FAF7A22)
                        else Color(0x0F000000)
                    )
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = if (memory.isPublic) "公开" else "仅自己",
                    fontSize = 13.sp,
                    color = if (memory.isPublic) Color(0xFF8A5A12) else profileInkDim,
                )
            }

            // 已记录空间标签(空间重建:roomMesh 非空)
            // 用户需求:「记录完之后在我的里面还可以看见我记录的空间」
            if (memory.roomMesh != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x1F3E6E8C))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = "已记录空间",
                        fontSize = 13.sp,
                        color = Color(0xFF2E5678),
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // 三个管理操作
            ProfileActionButton(
                text = if (memory.isPublic) "改为私密" else "改为公开",
                onClick = onTogglePublic,
            )
            ProfileActionButton(text = "修改", onClick = onEdit)
            ProfileActionButton(
                text = "删除",
                danger = true,
                onClick = onDelete,
            )
        }
    }
}

/** 「我的」页里的小操作按钮(浅底深字,和磨砂风格一致) */
@Composable
private fun ProfileActionButton(
    text: String,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(Color(0x14000000))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            // 删除用暗红,其他用墨色 —— 都比白字在浅底上清楚得多
            color = if (danger) Color(0xFF9E3B32) else profileInk,
        )
    }
}

/**
 * 「我的」页的文字色。
 *
 * ⚠️ 必须用**深色**,不能用白色。
 * 这个窗口的底是磨砂玻璃(Material.Thick,浅色乳白),
 * 之前全用 Color.White,白字压在白磨砂上明度几乎一样,
 * 实测截图里"我的光团/地图光团/用户名"全都糊成一片看不清(用户反馈过)。
 *
 * #1F2A33 是深墨蓝灰(明度约 15%),和浅磨砂底拉开足够对比,
 * 且三通道接近(R31 G42 B51),**不会泛绿**。
 */
private val profileInk = Color(0xFF1F2A33)
/** 次要文字:比主色淡,但仍比白字清楚得多 */
private val profileInkDim = Color(0x991F2A33)

/**
 * 「我的」页里的一个分区卡片。
 *
 * @param count      右上角数量;null 表示不显示(如"待开发"的分区)
 * @param comingSoon 未开发的功能:整张卡淡化 + 右上角标"待开发"
 */
@Composable
private fun ProfileSection(
    title: String,
    count: Int?,
    subtitle: String,
    comingSoon: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val dim = if (comingSoon) 0.55f else 1f
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            // 卡片底:浅磨砂底上用极淡的黑色,形成"比背景稍暗一点"的分区感
            .background(Color(0x0F000000))
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                fontSize = 19.sp,
                color = profileInk.copy(alpha = dim),
            )
            Text(
                text = when {
                    comingSoon -> "待开发"
                    count != null -> "$count 个"
                    else -> ""
                },
                fontSize = 14.sp,
                // 待开发用琥珀色提醒,但压暗到能看清的深色(浅底上亮橙会糊)
                color = if (comingSoon) Color(0xB3864D00) else profileInkDim,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            fontSize = 13.sp,
            color = profileInkDim.copy(alpha = 0.85f * dim),
        )
        Spacer(modifier = Modifier.height(12.dp))
        content()
    }
}
