package com.liuguang.space.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity

class LaunchActivity : SpatialLaunchActivity() {

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            PhotoPicker.selectedUri = uri
            PhotoPicker.version++
        }
    }

    /**
     * SPATIAL_DATA 权限的运行时申请 launcher。
     *
     * ⚠️ 为什么不在 onCreate 就弹:SPATIAL_DATA 只在"记录空间"时用到,
     *    启动就弹框会像之前 HAND_TRACKING 一样盖住登录窗口。
     *    所以改成"用户点记录空间时才申请"。
     */
    private val spatialPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            android.util.Log.i("liuguang", "SPATIAL_DATA permission result: $granted")
            SpatialPermissionHelper.lastDenied = !granted
            pendingPermissionCallback?.invoke(granted)
            pendingPermissionCallback = null
        }

    /** 等待权限结果的回调(权限申请是异步的,一次只能挂一个) */
    private var pendingPermissionCallback: ((Boolean) -> Unit)? = null

    /**
     * 调试专用:通过 ADB 广播触发「进入空间」确认。
     *
     * 为什么需要:模拟器的 `input tap` 驱动不了空间射线交互(官方明确),
     * 导致确认页在这台机器上完全无法用鼠标点过,开发时被彻底卡死。
     * 这条通道只用于本机调试,不改变产品逻辑 —— 真机上仍然是点按钮或捏合。
     *
     * 用法:`adb shell am broadcast -a com.liuguang.DEBUG_CONFIRM`
     */
    private val debugReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                "com.liuguang.DEBUG_CONFIRM" -> {
                    android.util.Log.i("liuguang", "DEBUG_CONFIRM broadcast received")
                    com.liuguang.space.content.IntroControl.confirm?.invoke()
                }
                "com.liuguang.DEBUG_DOCK" -> {
                    // 调试专用:直接弹出竖向胶囊工具条(不依赖空间手势),
                    // 用于本机验证工具条的视觉/动画效果。真机上仍走长按空白处。
                    android.util.Log.i("liuguang", "DEBUG_DOCK broadcast received")
                    com.liuguang.space.content.DockControl.debugShow?.invoke()
                }
                "com.liuguang.DEBUG_LOGIN_SUCCESS" -> {
                    // 调试专用:模拟「登录成功」。
                    //
                    // 用途:验证登录成功后 LINK START 面板会被收掉
                    // (上一版忘了收,面板一直挂在场景里挡东西)。
                    //
                    // 走的是和真机登录完全相同的代码路径:
                    //   设 AuthState.currentUser → 触发 HomeStage 的 LaunchedEffect
                    //   → intro.finishForLogin() → enterScene() → reload → 关窗口
                    //
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_LOGIN_SUCCESS
                    android.util.Log.i("liuguang", "DEBUG_LOGIN_SUCCESS received")
                    com.liuguang.space.content.AuthStore.saveUserLocally(context ?: return, "cs")
                    com.liuguang.space.content.AuthState.currentUser.value = "cs"
                }
                "com.liuguang.DEBUG_MINIMIZE_AUTH" -> {
                    // 调试专用:模拟「最小化」登录窗口。
                    //
                    // ⚠️ 和 DEBUG_CLOSE_AUTH 是两条完全不同的路径:
                    //   DEBUG_CLOSE_AUTH    → closeWindowContainer  → 窗口销毁 → onDispose
                    //   DEBUG_MINIMIZE_AUTH → minimizeWindowContainer → 窗口离场 → isOnstage
                    // 两者都要回退到 LINK START 确认页,必须分别验证。
                    //
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_MINIMIZE_AUTH
                    android.util.Log.i("liuguang", "DEBUG_MINIMIZE_AUTH received")
                    com.liuguang.space.content.AuthControl.minimizeWindow?.invoke()
                }
                "com.liuguang.DEBUG_CLOSE_AUTH" -> {
                    // 调试专用:模拟"用户点标题栏 ✕ 关掉登录窗口"。
                    //
                    // 为什么不直接用 adb 点 ✕:模拟器射线点不到窗口内的控件,
                    // 而这条路径要验证的恰恰是"窗口离场后状态有没有收回来"。
                    //
                    // 真实路径是 AuthWindowContent 里的 isOnstage 监听,
                    // 这里直接 closeWindowContainer 就会触发同一个监听。
                    //
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_CLOSE_AUTH
                    android.util.Log.i("liuguang", "DEBUG_CLOSE_AUTH received")
                    com.liuguang.space.content.AuthControl.closeWindow?.invoke()
                }
                "com.liuguang.DEBUG_LOGIN" -> {
                    // 调试专用:跳过开场并直接弹登录窗口。
                    // 模拟器点不到 LINK 面板按钮时用这个进入登录流程。
                    android.util.Log.i("liuguang", "DEBUG_LOGIN broadcast received")
                    com.liuguang.space.content.IntroControl.loginInstead?.invoke()
                }
                "com.liuguang.DEBUG_ENTER" -> {
                    // 调试专用:直接把当前用户置为已登录,跳过认证进主场景
                    android.util.Log.i("liuguang", "DEBUG_ENTER broadcast received")
                    com.liuguang.space.content.AuthState.currentUser.value =
                        com.liuguang.space.content.AuthState.currentUser.value ?: "__debug__"
                    com.liuguang.space.content.IntroControl.confirm?.invoke()
                }
                "com.liuguang.DEBUG_CREATE_MEMORY" -> {
                    // 调试专用:直接创建一个测试光团(跳过新建窗口的输入流程)。
                    // 用途:在模拟器上自动化验证"位置是否真的存下来了"。
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_CREATE_MEMORY
                    val n = (System.currentTimeMillis() % 10000).toString()
                    android.util.Log.i("liuguang", "DEBUG_CREATE_MEMORY received")
                    com.liuguang.space.content.DockControl.debugCreateFromBroadcast?.invoke(n)
                }
                "com.liuguang.DEBUG_LOGOUT" -> {
                    // 调试专用:直接触发退出登录,验证"回到 LINK START 确认页"。
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_LOGOUT
                    android.util.Log.i("liuguang", "DEBUG_LOGOUT received")
                    com.liuguang.space.content.AuthControl.logout?.invoke()
                    com.liuguang.space.content.AuthState.currentUser.value = null
                }
                "com.liuguang.DEBUG_PROFILE" -> {
                    // 调试专用:直接打开「我的」窗口(模拟器上窗口内按钮点不到)。
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_PROFILE
                    android.util.Log.i("liuguang", "DEBUG_PROFILE received")
                    com.liuguang.space.content.DockControl.debugProfile?.invoke()
                }
                "com.liuguang.DEBUG_EDIT_FIRST" -> {
                    // 调试专用:对第一个光团触发「修改内容」流程,
                    // 用于验证打开的是完整表单页而不是命名页。
                    android.util.Log.i("liuguang", "DEBUG_EDIT_FIRST received")
                    val first = com.liuguang.space.content.MemoryListState.memories.firstOrNull()
                    if (first != null) {
                        com.liuguang.space.content.ProfileControl.edit?.invoke(first.id)
                    }
                }
                "com.liuguang.DEBUG_RENAME_FIRST" -> {
                    // 调试专用:对第一个光团触发「重命名」流程,验证只改名字。
                    android.util.Log.i("liuguang", "DEBUG_RENAME_FIRST received")
                    val first = com.liuguang.space.content.MemoryListState.memories.firstOrNull()
                    if (first != null) {
                        com.liuguang.space.content.MenuState.targetId.value = first.id
                        com.liuguang.space.content.MenuState.renameRequested.value = true
                    }
                }
                "com.liuguang.DEBUG_OPEN_VIDEO" -> {
                    // 调试专用:直接打开第一个带视频的光团,用于验证
                    // "视频右上角关闭按钮"是否正常出现、位置是否正确。
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_OPEN_VIDEO
                    android.util.Log.i("liuguang", "DEBUG_OPEN_VIDEO received")
                    val withVideo = com.liuguang.space.content.MemoryListState.memories
                        .firstOrNull { it.video != null }
                    if (withVideo != null) {
                        com.liuguang.space.content.DockControl.debugOpenMemory?.invoke(withVideo.id)
                    } else {
                        android.util.Log.w("liuguang", "DEBUG_OPEN_VIDEO: no memory has video")
                    }
                }
                "com.liuguang.DEBUG_MAKE_VIDEO_ORB" -> {
                    // 调试专用:造一个自带视频的光团并立刻打开它。
                    // 用于在干净的模拟器环境里验证视频面板和右上角关闭按钮,
                    // 不必手工走一遍"新建 → 选视频 → 命名"。
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_MAKE_VIDEO_ORB
                    android.util.Log.i("liuguang", "DEBUG_MAKE_VIDEO_ORB received")
                    com.liuguang.space.content.DockControl.debugMakeVideoOrb?.invoke()
                }
                "com.liuguang.DEBUG_DELETE_ORB" -> {
                    // 调试专用:按 id 删除光团(走 ProfileControl.delete 真实路径:
                    // 本地删除 + 云端 unshare + 防复活记录),验证「删了又出现」修复。
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_DELETE_ORB --es id u12345
                    val delId = intent.getStringExtra("id") ?: ""
                    android.util.Log.i("liuguang", "DEBUG_DELETE_ORB received id=$delId")
                    if (delId.isNotEmpty()) {
                        com.liuguang.space.content.ProfileControl.delete?.invoke(delId)
                    }
                }
                "com.liuguang.DEBUG_LOAD_LARGEST_ROOM" -> {
                    // 调试专用:直接加载 files/roommesh 下最大的房间文件,
                    // 用于单独验证 PBR 真实模型渲染效果。
                    android.util.Log.i("liuguang", "DEBUG_LOAD_LARGEST_ROOM received")
                    com.liuguang.space.content.DockControl.debugLoadLargestRoom?.invoke()
                }
                "com.liuguang.DEBUG_ENTER_SPACE" -> {
                    // 调试专用:直接对"绑定空间的光团"执行「进入空间」,
                    // 验证悬浮房间模型是否正确重建 + 摆到正前方。
                    android.util.Log.i("liuguang", "DEBUG_ENTER_SPACE received")
                    com.liuguang.space.content.DockControl.debugEnterSpace?.invoke()
                }
                "com.liuguang.DEBUG_RECORD_ROOM_TO_LAST" -> {
                    // 调试专用:端到端验证「记录空间→保存绑定→上传」全流程。
                    // 模拟器扫描拿不到真网格,用假房间数据代替,但后续逻辑全真实。
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_RECORD_ROOM_TO_LAST
                    android.util.Log.i("liuguang", "DEBUG_RECORD_ROOM_TO_LAST received")
                    com.liuguang.space.content.DockControl.debugRecordRoomToLastOrb?.invoke()
                }
                "com.liuguang.DEBUG_INJECT_FAKE_ROOM" -> {
                    // 调试专用:注入假房间数据,验证"保存→恢复"链路。
                    //
                    // 模拟器不产生真实空间网格(state=PAUSED),所以存档逻辑
                    // 没法用真数据验证。这条造一个 2m³ 的假房间,
                    // 用来证明序列化/JSON/重建/位姿还原都正确。
                    //
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_INJECT_FAKE_ROOM
                    //      → DEBUG_SAVE_MESH → DEBUG_RESTORE_MESH
                    android.util.Log.i("liuguang", "DEBUG_INJECT_FAKE_ROOM received")
                    com.liuguang.space.content.DockControl.debugInjectFakeRoom?.invoke()
                }
                "com.liuguang.DEBUG_SAVE_MESH" -> {
                    // 调试专用:保存当前扫描到的房间到本地
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_SAVE_MESH
                    android.util.Log.i("liuguang", "DEBUG_SAVE_MESH received")
                    com.liuguang.space.content.DockControl.debugSaveMesh?.invoke()
                }
                "com.liuguang.DEBUG_RESTORE_MESH" -> {
                    // 调试专用:从本地存档恢复房间(不重新扫描)
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_RESTORE_MESH
                    android.util.Log.i("liuguang", "DEBUG_RESTORE_MESH received")
                    com.liuguang.space.content.DockControl.debugRestoreMesh?.invoke()
                }
                "com.liuguang.DEBUG_TOGGLE_MESH" -> {
                    // 调试专用:启停空间网格扫描(房间建模)
                    //
                    // 官方不开放摄像头原始数据,但提供系统已经扫好的空间网格。
                    // 打开后能看到房间的线框/半透明轮廓,产生"回到这个空间"的感觉。
                    //
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_TOGGLE_MESH
                    android.util.Log.i("liuguang", "DEBUG_TOGGLE_MESH received")
                    com.liuguang.space.content.DockControl.debugToggleMesh?.invoke()
                }
                "com.liuguang.DEBUG_TOGGLE_MESH_VISIBLE" -> {
                    // 调试专用:显示/隐藏房间网格(不动扫描状态)
                    android.util.Log.i("liuguang", "DEBUG_TOGGLE_MESH_VISIBLE received")
                    com.liuguang.space.content.DockControl.debugToggleMeshVisible?.invoke()
                }
                "com.liuguang.DEBUG_TRY_DRAG_OTHER_ORB" -> {
                    // 调试专用:尝试拖动**别人的**光团,验证被拒绝。
                    //
                    // 对应用户要求:「别人放置的光团,不能改变它的位置」。
                    //
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_TRY_DRAG_OTHER_ORB
                    android.util.Log.i("liuguang", "DEBUG_TRY_DRAG_OTHER_ORB received")
                    com.liuguang.space.content.DockControl.debugTryDragOtherOrb?.invoke()
                }
                "com.liuguang.DEBUG_RAYCAST_CLOSE_BTN" -> {
                    // 调试专用:主动朝视频关闭按钮打一条射线,打印命中的实体名。
                    //
                    // 用途:诊断「关闭按钮点不动」。
                    //   isVideoCloseButton 的判定逻辑已验证是对的,
                    //   所以问题只可能在"射线到底撞到了谁"。
                    //   模拟器射线驱动不了实体,只能这样主动打一条拿证据。
                    //
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_RAYCAST_CLOSE_BTN
                    android.util.Log.i("liuguang", "DEBUG_RAYCAST_CLOSE_BTN received")
                    com.liuguang.space.content.DockControl.debugRayCastCloseBtn?.invoke()
                }
                "com.liuguang.DEBUG_TEST_CLOSE_BTN" -> {
                    // 调试专用:绕过射线,直接验证"点击关闭按钮"这条代码路径。
                    //
                    // 模拟器的射线驱动不了 3D 实体(官方明确),所以真机上"点 ✕"这个动作
                    // 无法在模拟器里复现。这条广播直接模拟"射线命中了圆钮子实体",
                    // 用来确认 isVideoCloseButton 的父链查找 + closeVideoById 都正常。
                    //
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_TEST_CLOSE_BTN
                    android.util.Log.i("liuguang", "DEBUG_TEST_CLOSE_BTN received")
                    com.liuguang.space.content.DockControl.debugTestCloseButton?.invoke()
                }
                "com.liuguang.DEBUG_TEST_CONFIRM_HIT" -> {
                    // 调试专用:直接验证「登录」按钮的命中判定,不依赖射线。
                    //
                    // 为什么需要:模拟器的 `input tap` 驱动不了空间射线,
                    // 所以"点登录按钮"这个动作在模拟器上永远测不出结果 ——
                    // 无论几何判定对不对,都是同样的现象(没反应)。
                    //
                    // 这条广播用**按钮中心的真实世界坐标**去跑 isConfirmButtonPoint,
                    // 直接看判定是否通过,这样才能确认「登录点不动」修没修好。
                    //
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_TEST_CONFIRM_HIT
                    android.util.Log.i("liuguang", "DEBUG_TEST_CONFIRM_HIT received")
                    com.liuguang.space.content.IntroControl.debugTestConfirmHit?.invoke()
                }
                "com.liuguang.DEBUG_ANIM_OFF" -> {
                    // 调试专用:关掉光团呼吸动画,用于隔离性能瓶颈。
                    // 如果关掉后 FPS 明显回升,说明瓶颈在每帧的实体变换写入;
                    // 如果没变化,说明瓶颈在别处(渲染、合成、系统层)。
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_ANIM_OFF
                    android.util.Log.i("liuguang", "DEBUG_ANIM_OFF received")
                    com.liuguang.space.content.PerfSwitches.animateEnabled = false
                }
                "com.liuguang.DEBUG_ANIM_ON" -> {
                    android.util.Log.i("liuguang", "DEBUG_ANIM_ON received")
                    com.liuguang.space.content.PerfSwitches.animateEnabled = true
                }
                "com.liuguang.DEBUG_TEST_PLAY_BTN" -> {
                    // 调试专用:绕过射线,直接验证"控制条点击接收盒"这条路径。
                    //
                    // 模拟器的射线驱动不了 3D 实体,没法真的点控制条。
                    // 这条广播拿接收盒自己当 target 去跑 isVideoControlPanel,
                    // 再确认 toggleVideoPlay 真的翻转了播放状态。
                    //
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_TEST_PLAY_BTN
                    android.util.Log.i("liuguang", "DEBUG_TEST_PLAY_BTN received")
                    com.liuguang.space.content.DockControl.debugTestPlayButton?.invoke()
                }
                "com.liuguang.DEBUG_MAKE_PUBLIC_ORB" -> {
                    // 调试专用:用当前账号建一个**公开**光团并上传云端。
                    //
                    // 用途:验证「A 设为公开的光团,B 登录后能不能看到」。
                    // 需要两个账号配合:
                    //   1. 用 cs 登录 → 这条广播建公开光团 → 上传云端
                    //   2. 退出 → 用 test 登录 → 看能不能拉到
                    //
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_MAKE_PUBLIC_ORB
                    android.util.Log.i("liuguang", "DEBUG_MAKE_PUBLIC_ORB received")
                    com.liuguang.space.content.DockControl.debugMakePublicOrb?.invoke()
                }
                "com.liuguang.DEBUG_MENU_OWN_ORB" -> {
                    // 调试专用:直接弹出**自己的光团**的操作菜单,
                    // 用于验证「记录这个空间」按钮确实在里面。
                    //
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_MENU_OWN_ORB
                    android.util.Log.i("liuguang", "DEBUG_MENU_OWN_ORB received")
                    val mine = com.liuguang.space.content.MemoryListState.memories
                        .firstOrNull { it.isMine() }
                    if (mine != null) {
                        com.liuguang.space.content.MenuState.targetId.value = mine.id
                        android.util.Log.i(
                            "liuguang",
                            "DEBUG_MENU_OWN_ORB: target=${mine.id}",
                        )
                        com.liuguang.space.content.DockControl.debugOpenMenu?.invoke()
                    } else {
                        android.util.Log.w("liuguang", "DEBUG_MENU_OWN_ORB: 没有自己的光团")
                    }
                }
                "com.liuguang.DEBUG_MENU_OTHER_ORB" -> {
                    // 调试专用:直接弹出**别人的光团**的操作菜单,
                    // 用于验证它只显示"这是 Ta 的光团 + 关闭",没有改/删按钮。
                    //
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_MENU_OTHER_ORB
                    android.util.Log.i("liuguang", "DEBUG_MENU_OTHER_ORB received")
                    val other = com.liuguang.space.content.MemoryListState.memories
                        .firstOrNull { !it.isMine() }
                    if (other != null) {
                        com.liuguang.space.content.MenuState.targetId.value = other.id
                        android.util.Log.i(
                            "liuguang",
                            "DEBUG_MENU_OTHER_ORB: target=${other.id} owner=${other.ownerName()}",
                        )
                        com.liuguang.space.content.DockControl.debugOpenMenu?.invoke()
                    } else {
                        android.util.Log.w("liuguang", "DEBUG_MENU_OTHER_ORB: 没有别人的光团")
                    }
                }
                "com.liuguang.DEBUG_TRY_HACK_OTHER_ORB" -> {
                    // 调试专用:对**别人的光团**跑一遍越权操作,验证全部被拒绝。
                    //
                    // 对应用户要求:「别人账号的东西一般不能修改」。
                    // 模拟真机长按别人的光团后,依次尝试
                    // 改私密 / 改内容 / 改名 / 删除,正确行为是 4 条「拒绝」日志,
                    // 且目标光团的数据一个字节都不变。
                    //
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_TRY_HACK_OTHER_ORB
                    android.util.Log.i("liuguang", "DEBUG_TRY_HACK_OTHER_ORB received")
                    com.liuguang.space.content.DockControl.debugTryHackOtherOrb?.invoke()
                }
                "com.liuguang.DEBUG_MAKE_EMPTY_TITLE_ORB" -> {
                    // 调试专用:造一个**只有内容、没有标题**的光团。
                    //
                    // 用途:验证 2026-12-12 修的那个 bug ——
                    //   标题不是必填,但短按光团时原来只判 title/audio,
                    //   所以"只有内容"的光团点下去**不开窗口**,
                    //   用户以为新建失败。
                    //
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_MAKE_EMPTY_TITLE_ORB
                    android.util.Log.i("liuguang", "DEBUG_MAKE_EMPTY_TITLE_ORB received")
                    com.liuguang.space.content.DockControl.debugMakeEmptyTitleOrb?.invoke()
                }
                "com.liuguang.DEBUG_OPEN_OWNER" -> {
                    // 调试专用:直接打开某个光团主人的主页。
                    //
                    // 为什么需要:主人胶囊在**窗口里的 Compose 控件**,模拟器点得到;
                    // 但"先进光团、再点胶囊"这两步串起来很麻烦,
                    // 这条广播直接跳到第二步,方便单独验证主人主页的样子。
                    //
                    // 取第一个有主人的光团;没有就退化成当前登录用户。
                    //
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_OPEN_OWNER
                    android.util.Log.i("liuguang", "DEBUG_OPEN_OWNER received")
                    val owner = com.liuguang.space.content.MemoryListState.memories
                        .firstNotNullOfOrNull { it.ownerName() }
                        ?: com.liuguang.space.content.AuthState.currentUser.value
                    if (owner != null) {
                        com.liuguang.space.content.OwnerControl.open?.invoke(owner)
                    } else {
                        android.util.Log.w("liuguang", "DEBUG_OPEN_OWNER: no owner found")
                    }
                }
                "com.liuguang.DEBUG_OPEN_MEMORY_WINDOW" -> {
                    // 调试专用:直接打开第 N 个光团的内容窗口(默认第 0 个),
                    // 用于单独验证「主人胶囊 + 时间」这一行的排版。
                    //
                    // 用法:adb shell am broadcast -a com.liuguang.DEBUG_OPEN_MEMORY_WINDOW \
                    //         --ei index 0
                    val idx = intent.getIntExtra("index", 0)
                    android.util.Log.i("liuguang", "DEBUG_OPEN_MEMORY_WINDOW received index=$idx")
                    com.liuguang.space.content.DockControl.debugOpenMemoryWindow?.invoke(idx)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 把启动函数暴露给全局,新建窗口点"照片"时调用
        PhotoPickerLauncher.launch = { pickPhoto.launch("image/*") }
        // 注入空间数据权限的检查/申请入口(供扫描入口调用)
        SpatialPermissionHelper.hasPermission = {
            ContextCompat.checkSelfPermission(
                this,
                "com.picovr.permission.SPATIAL_DATA",
            ) == PackageManager.PERMISSION_GRANTED
        }
        SpatialPermissionHelper.request = { onResult ->
            pendingPermissionCallback = onResult
            spatialPermissionLauncher.launch("com.picovr.permission.SPATIAL_DATA")
        }
        // ══════════════════════════════════════════════════════════════
        // ⚠️ 这里**故意不申请** HAND_TRACKING 运行时权限(2026-12-13 移除)
        //
        //   昨晚为了"以防将来到需要读手部关节"而加了运行时申请,
        //   结果真机/模拟器上弹出一个系统权限框:
        //
        //      允许"留光"获取你的手势实时追踪数据?
        //      [不允许]  [允许]
        //
        //   这个框**盖住了登录窗口**,而且模拟器的 input tap 点不动它
        //   (系统弹窗在 3D 里点不动,本项目已知限制)。
        //   等于用户一进 App 就被一个点不掉的框挡住 —— 演示直接废掉。
        //
        //   最重要的是:**这个权限对手势交互毫无必要**。
        //   官方文档明确区分:
        //     · 手势点击/捏合(Poke / DirectPinch / GazePinch)
        //       → 由 detectSpatialPointerEvent 提供,**不需要权限**
        //       → 本项目的点击/拖动/缩放已经全部支持
        //     · 读取手部关节坐标(画虚拟手、指尖精确碰撞)
        //       → 才需要这个权限,而本项目没用到
        //
        //   所以正确做法是:让用户在需要时**自己**去申请,而不是启动就弹。
        //   Manifest 里的 <uses-permission> 保留着(声明不等于申请,不会弹框),
        //   以后要读关节数据时再在具体功能点加运行时申请即可。
        // ══════════════════════════════════════════════════════════════
        // ══════════════════════════════════════════════════════════════
        // ⚠️ 调试广播后门保护(代码缺陷审查报告 P1,2026-12-13 修复):
        //   所有 DEBUG_* 广播只在 debug 构建注册。release 构建里
        //   BuildConfig.DEBUG=false,整个 registerReceiver 块被编译跳过,
        //   第三方无法用 am broadcast 伪造登录/未授权上传/强制登出。
        // ══════════════════════════════════════════════════════════════
        if (com.liuguang.space.BuildConfig.DEBUG) {
            registerDebugReceivers()
        }
    }

    private fun registerDebugReceivers() {
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_CONFIRM"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_DOCK"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_LOGIN_SUCCESS"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_MINIMIZE_AUTH"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_CLOSE_AUTH"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_LOGIN"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_ENTER"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_CREATE_MEMORY"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_LOGOUT"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_PROFILE"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_EDIT_FIRST"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_RENAME_FIRST"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_OPEN_VIDEO"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_MAKE_VIDEO_ORB"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_DELETE_ORB"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_LOAD_LARGEST_ROOM"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_ENTER_SPACE"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_RECORD_ROOM_TO_LAST"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_INJECT_FAKE_ROOM"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_SAVE_MESH"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_RESTORE_MESH"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_TOGGLE_MESH"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_TOGGLE_MESH_VISIBLE"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_TRY_DRAG_OTHER_ORB"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_RAYCAST_CLOSE_BTN"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_TEST_CLOSE_BTN"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_TEST_CONFIRM_HIT"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_ANIM_OFF"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_ANIM_ON"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_TEST_PLAY_BTN"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_MAKE_PUBLIC_ORB"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_MENU_OWN_ORB"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_MENU_OTHER_ORB"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_TRY_HACK_OTHER_ORB"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_MAKE_EMPTY_TITLE_ORB"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_OPEN_OWNER"),
            Context.RECEIVER_EXPORTED,
        )
        registerReceiver(
            debugReceiver,
            IntentFilter("com.liuguang.DEBUG_OPEN_MEMORY_WINDOW"),
            Context.RECEIVER_EXPORTED,
        )
    }

    /**
     * 键盘应急出口(仅确认页生效)。
     *
     * ⚠️ 关键修复:`IntroControl.emergencyConfirm()` 以前写好了但**没有任何地方调用**,
     * 于是按 Enter 走的是系统返回键 → 直接退出应用,看起来就像"卡死/闪退"。
     * 这里在 Activity 层拦截,并且**只在自己消费掉按键时才 return true**,
     * 不在确认页时保持原行为,不影响登录框等其它按键输入。
     */
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        if (com.liuguang.space.content.IntroControl.emergencyConfirm(keyCode)) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onBackPressed() {
        // 确认页时返回键 = 进入空间,而不是退出应用
        if (com.liuguang.space.content.IntroControl.emergencyConfirm(
                android.view.KeyEvent.KEYCODE_BACK,
            )
        ) {
            return
        }
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(debugReceiver) }
        // 2026-12-17 修 P3:清掉静态注入的回调,避免单例持有已销毁的 Activity。
        runCatching { PhotoPickerLauncher.launch = null }
        runCatching {
            SpatialPermissionHelper.hasPermission = null
            SpatialPermissionHelper.request = null
        }
        pendingPermissionCallback = null
        super.onDestroy()
    }
}

/**
 * 全局启动照片选择的入口(LaunchActivity 在 onCreate 时注入)
 */
object PhotoPickerLauncher {
    var launch: (() -> Unit)? = null
}

/**
 * 空间数据(SPATIAL_DATA)权限的申请入口。
 *
 * ══════════════════════════════════════════════════════════════
 * 为什么单独一个对象,而不是在 HomeStage 里直接申请:
 *   权限申请需要 Activity 上下文 + registerForActivityResult 的 launcher,
 *   而 HomeStage 是 Compose 内容层,拿不到这两个。
 *   LaunchActivity 在 onCreate 时把自己注入这里,扫描入口就能调。
 * ══════════════════════════════════════════════════════════════
 */
object SpatialPermissionHelper {
    /** 由 LaunchActivity 注入:检查是否已有 SPATIAL_DATA 权限 */
    var hasPermission: (() -> Boolean)? = null

    /** 由 LaunchActivity 注入:发起运行时申请,onResult 回传是否已授权 */
    var request: ((onResult: (Boolean) -> Unit) -> Unit)? = null

    /** 申请失败后的提示(由 HomeStage 在扫描入口展示/记录) */
    var lastDenied = false
}
