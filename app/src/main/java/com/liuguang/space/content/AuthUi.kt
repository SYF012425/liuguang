package com.liuguang.space.content

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.LocalSpatialContainerStateManager

// ---------------------------------------------------------------------------
// 「留光」登录 / 注册界面
//
// 视觉:磨砂玻璃底(由 Main.kt 的 backgroundMaterial 提供)+ 半透明白卡片做文字衬底
// 流程:LINK START → 点「登录」→ 这里 → 底部小字可切注册
//
// ⚠️ 关于"点不动"的教训(踩了好几轮):
// 1. 内容高度必须小于窗口高度,或用 verticalScroll 兜住。
//    内容超出窗口被裁剪时,视觉上还能看到一部分,但那部分**命中区域已不存在**,
//    表现就是"看得见、点不动"。
// 2. 不要用 wrapContentHeight 套在 ContentSize 窗口里 —— 会让命中区域变 0。
// 3. AuthState.showLogin 默认必须是 false,否则 Stage 第一帧就把输入吞掉。
// ---------------------------------------------------------------------------

/**
 * 登录/注册页的配色。
 *
 * ⚠️ 全部改成**深色系**(2026-12-10):
 *   这个窗口的底板是 `backgroundMaterial(Material.Regular)` 乳白磨砂(明度约 92%)。
 *   原来整套配色是白色系(authCyan #9DF0FF / authDim #EDF4FF / Color.White),
 *   实测截图里「留光」「登录」「用户名」「密码」「还没有账号?」几乎全看不见,
 *   只剩「进入空间」那个深色按钮能认出来。
 *
 *   这已经是同一类问题的第五次(工具条 / 我的 / 表单 / 光团窗口 / 登录页)。
 *   规律:**浅色磨砂底上只能用深色文字。**
 */
private val authInk = Color(0xFF1F2A33)      // 主文字
private val authInkDim = Color(0x991F2A33)  // 次要文字
private val authInkFaint = Color(0x661F2A33) // 辅助文字 / 占位
private val authAccent = Color(0xFF1A6B85)   // 强调色:深青,不是亮青(亮青在浅底上飘)
private val authCard = Color(0x0F1F2A33)     // 卡片底:极淡的墨色,靠边界区分层次
private val authCardBorder = Color(0x1A1F2A33)

/**
 * 认证窗口的统一入口:内部在「登录」和「注册」之间切换。
 *
 * 为什么合并:原来两个独立窗口切换要关一个开一个,
 * 每次都触发 WindowContainer 的生命周期(创建 SpatialStubActivity),
 * 所以会明显卡一下。现在切换只是 Compose 重组,瞬间完成。
 */
@Composable
fun AuthWindowContent() {
    // ══════════════════════════════════════════════════════════════
    // 登录窗口「关闭」或「最小化」时,都要回到 LINK START 确认页
    //
    // 用户反馈两轮:
    //   1) 「进入空间之后把登录窗口关了就什么都没有了」
    //   2) 「最小化登录窗口也要回弹 link 页面」
    //
    // ⚠️ 关键:**「关闭」和「最小化」是两种不同的窗口行为**,必须分别处理
    //
    //   | 操作 | 窗口表现 | Compose 组合 | 该用哪个钩子 |
    //   |---|---|---|---|
    //   | 关闭(✕)   | 窗口销毁 | **被销毁** → onDispose 触发 | DisposableEffect.onDispose |
    //   | 最小化     | 窗口离场 | **仍存在**,只是 isOnstage=false | isOnstage 监听 |
    //
    //   我第一版只用 isOnstage 监听「关闭」,结果一次都没触发 ——
    //   因为关闭是销毁,不是离场。
    //   第二版只用 onDispose 处理「关闭」,最小化又不触发 ——
    //   因为最小化只是离场,组合还在。
    //   **两种都要写。**
    //
    // ⚠️ 必须判断「是不是用户真的离开了」:
    //   · onDispose 在「登录成功 → HomeStage 主动关窗口」时也会触发
    //   · isOnstage 变 false 在「登录成功关窗口」时也会发生
    //   两种情况 currentUser 都已不是 null,用登录态把它们排除掉。
    // ══════════════════════════════════════════════════════════════

    /** 回退到 LINK START 确认页的统一动作(关闭/最小化共用) */
    fun backToConfirmPage(reason: String) {
        // 只在还没登录时回退 —— 登录成功那条路径由 HomeStage 自己处理,
        // 两处都动会重复触发,导致窗口闪一下又被打开。
        if (AuthState.currentUser.value != null) return
        // ⚠️ 登录成功流程中(IntroDirector.finishForLogin 已开始收场),
        //    不要再把确认页拉回来 —— 否则刚收掉的 HUD 又弹出来挡场景。
        if (IntroState.suppressConfirmFallback) {
            android.util.Log.i(
                "liuguang",
                "auth_window $reason -> 跳过回退(登录流程中)",
            )
            return
        }
        android.util.Log.i("liuguang", "auth_window $reason -> back to confirm page")
        AuthState.showLogin.value = false
        AuthState.showRegister.value = false
        AuthState.error.value = null
        AuthState.pending.value = false
        // 回到 LINK START 确认页(不重播隧道动画)
        IntroControl.showConfirmPage?.invoke()
    }

    // ---- 路径 1:最小化 ----
    //
    // ══════════════════════════════════════════════════════════════
    // ⚠️ 这里试错了两次,最后换了思路(2026-12-13)
    //
    //   目标:用户把登录窗口**最小化**时,回退到 LINK START 确认页。
    //
    //   试过但**失败**的两个 API(实测日志为证):
    //     · isOnstage —— 官方定义"相机能看到整个容器、未被遮挡"
    //       最小化后窗口仍在视野内 → 一直是 true
    //     · isSighted —— 官方定义"容器任何部分在 FOV 内"
    //       最小化后窗口还在视野里 → 一直是 true
    //   实测:
    //     isSighted=true everSighted=false
    //     minimize auth_window -> true     ← API 说成功了
    //     (之后没有任何可见性状态变化)
    //
    //   结论:**SDK 6.3.4 没有暴露"最小化"这个状态**。
    //   它不是"看不见",而是"系统把你收进了一个条幅/图标里",
    //   两个可见性 API 都只描述"看得见多少",管不到这件事。
    //
    //   ✔ 最终方案(不检测,改为不依赖检测):
    //     在用户点「登录」时,**不要**让 LINK START 面板消失 ——
    //     让它留在场景里当背景(见 HomeStage 的 loginInstead)。
    //     这样用户最小化登录窗口后,自然就看到背后的 LINK START,
    //     不需要任何最小化检测。检测不到的东西就别依赖它。
    //
    //   下面这两个监听保留着,但只做日志 + 兜底:
    //   万一某个 OS 版本真的让 isSighted 变 false,也能触发回退。
    // ══════════════════════════════════════════════════════════════
    val containerState = LocalSpatialContainerStateManager.current
    val sighted by containerState.isSighted
    var everSighted by remember { mutableStateOf(false) }
    LaunchedEffect(sighted) {
        android.util.Log.i(
            "liuguang",
            "auth_window isSighted=$sighted everSighted=$everSighted",
        )
        if (sighted) {
            everSighted = true
        } else if (everSighted) {
            // 某些 OS 版本最小化后可能真的看不见 —— 那就回退
            backToConfirmPage("no longer sighted")
        }
    }

    // ---- 路径 2:关闭(窗口销毁) ----
    DisposableEffect(Unit) {
        onDispose {
            android.util.Log.i("liuguang", "auth_window onDispose fired")
            backToConfirmPage("disposed (closed)")
        }
    }

    // 用淡入淡出做切换过渡,视觉上更连贯(仍然只有一次窗口创建)
    val showRegister = AuthState.showRegister.value
    androidx.compose.animation.Crossfade(
        targetState = showRegister,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 180),
        label = "auth_switch",
    ) { isRegister ->
        if (isRegister) {
            RegisterContent()
        } else {
            LoginContent()
        }
    }
}

@Composable
fun LoginContent() {
    val nav = LocalSpatialNavigator.current
    var name by remember { mutableStateOf(TextFieldValue("")) }
    var password by remember { mutableStateOf(TextFieldValue("")) }
    val error = AuthState.error.value
    val scroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            // 可滚动:保证所有内容都在可命中区域内,长内容也不会被裁掉
            .verticalScroll(scroll)
            .padding(horizontal = 40.dp, vertical = 30.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        AuthBrand()
        Spacer(modifier = Modifier.height(22.dp))

        Text(text = "登录", fontSize = 28.sp, color = authInk)
        Spacer(modifier = Modifier.height(6.dp))
        Text(text = "登录后,你留下的光团只有你能看见", fontSize = 16.sp, color = authInkDim)
        Spacer(modifier = Modifier.height(18.dp))

        // ---- 表单卡片 ----
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(authCard)
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            AuthFieldLabel("用户名")
            Spacer(modifier = Modifier.height(6.dp))
            TextField(
                value = name,
                onValueChange = {
                    name = it
                    AuthState.error.value = null
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Spacer(modifier = Modifier.height(14.dp))

            AuthFieldLabel("密码")
            Spacer(modifier = Modifier.height(6.dp))
            TextField(
                value = password,
                onValueChange = {
                    password = it
                    AuthState.error.value = null
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )

            if (error != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x1AC0392B))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(text = error ?: "", fontSize = 15.sp, color = Color(0xFFB03A2E))
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // ⚠️ 不用 PICO 默认 Button:
        //    它是深灰胶囊,在这块乳白磨砂上虽然能看见,但**看不出是主操作** ——
        //    整个页面唯一该突出的东西,反而最没存在感。
        //    改成实心深青胶囊:浅底上对比最强,且和品牌色一致。
        //
        // ⚠️ 点击后不能立刻判定成功/失败:
        //    密码校验在云端(异步),要等服务器返回。
        //    所以这里只负责"发起请求",结果由 AuthState.error / currentUser
        //    异步回填,界面自己重组。
        val pending = AuthState.pending.value
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .clip(RoundedCornerShape(29.dp))
                .background(if (pending) authAccent.copy(alpha = 0.55f) else authAccent)
                .clickable(enabled = !pending) {
                    // 触发云端登录。返回 null 只表示"已受理",不是"登录成功"。
                    val base = name.text.trim()
                    if (base.isNotEmpty()) {
                        AuthState.error.value = null
                        AuthControl.login?.invoke(base, password.text)
                    } else {
                        AuthState.error.value = "请输入用户名"
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (pending) "正在验证…" else "进入空间",
                fontSize = 20.sp,
                fontWeight = FontWeight(600),
                letterSpacing = 1.5.sp,
                color = Color.White,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 演示账号:两个内置号,各一个「点击填入」。
        //
        // ⚠️ 为什么放两个:
        //    要验证「A 设成公开的光团,B 能不能看见」「A 设成私密的 B 一定看不见」,
        //    必须用两个不同账号对比。原来只有一个 cs,切号要先退出再手打密码,
        //    测起来很麻烦。现在两个都能一键填入。
        //
        // 布局:两行竖排(横排会挤,窗口宽 480~620dp,两个号加密码放一行放不下)。
        AuthStore.builtinAccounts.forEach { (accName, accPass) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(authCard)
                    .clickable {
                        name = TextFieldValue(accName)
                        password = TextFieldValue(accPass)
                        AuthState.error.value = null
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "演示账号  $accName / $accPass",
                    fontSize = 14.sp,
                    color = authInkDim,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = "点击填入", fontSize = 14.sp, color = authAccent)
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "还没有账号?", fontSize = 15.sp, color = authInkDim)
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        // 只切页面状态,不关窗口(关窗口会重建容器,导致卡顿)
                        AuthEvents.onOpenRegister?.invoke()
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                Text(text = "注册 ›", fontSize = 16.sp, color = authAccent)
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
    }
}

@Composable
fun RegisterContent() {
    val nav = LocalSpatialNavigator.current
    var name by remember { mutableStateOf(TextFieldValue("")) }
    var password by remember { mutableStateOf(TextFieldValue("")) }
    var password2 by remember { mutableStateOf(TextFieldValue("")) }
    val error = AuthState.error.value
    val scroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 40.dp, vertical = 30.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        AuthBrand()
        Spacer(modifier = Modifier.height(20.dp))

        Text(text = "创建账号", fontSize = 28.sp, color = authInk)
        Spacer(modifier = Modifier.height(6.dp))
        Text(text = "你的光团属于你,别人看不见", fontSize = 16.sp, color = authInkDim)
        Spacer(modifier = Modifier.height(16.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(authCard)
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            AuthFieldLabel("用户名")
            Spacer(modifier = Modifier.height(6.dp))
            TextField(
                value = name,
                onValueChange = {
                    name = it
                    AuthState.error.value = null
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Spacer(modifier = Modifier.height(12.dp))

            AuthFieldLabel("密码")
            Spacer(modifier = Modifier.height(6.dp))
            TextField(
                value = password,
                onValueChange = {
                    password = it
                    AuthState.error.value = null
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Spacer(modifier = Modifier.height(12.dp))

            AuthFieldLabel("确认密码")
            Spacer(modifier = Modifier.height(6.dp))
            TextField(
                value = password2,
                onValueChange = {
                    password2 = it
                    AuthState.error.value = null
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )

            if (error != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x1AC0392B))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(text = error ?: "", fontSize = 15.sp, color = Color(0xFFB03A2E))
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 同登录页:实心深青胶囊,让主操作在浅底上最突出
        // 同样是异步:注册校验在云端,点击后等服务器返回
        val pendingReg = AuthState.pending.value
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .clip(RoundedCornerShape(29.dp))
                .background(if (pendingReg) authAccent.copy(alpha = 0.55f) else authAccent)
                .clickable(enabled = !pendingReg) {
                    if (password.text != password2.text) {
                        AuthState.error.value = "两次输入的密码不一致"
                    } else if (name.text.trim().isEmpty()) {
                        AuthState.error.value = "请输入用户名"
                    } else {
                        AuthState.error.value = null
                        AuthControl.register?.invoke(name.text.trim(), password.text)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (pendingReg) "正在创建…" else "创建并进入",
                fontSize = 20.sp,
                fontWeight = FontWeight(600),
                letterSpacing = 1.5.sp,
                color = Color.White,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "已经有账号?", fontSize = 15.sp, color = authInkDim)
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        // 同上:只切状态
                        AuthEvents.onOpenLogin?.invoke()
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                Text(text = "去登录 ›", fontSize = 16.sp, color = authAccent)
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
    }
}

/** 顶部品牌区:发光小点 + 「留光」+ 一行说明 */
@Composable
private fun AuthBrand() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            // 外圈:淡墨光环,给中间的光点一点"呼吸"的底
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(27.dp))
                    .background(authCard),
            )
            // 内圈光点。
            // ⚠️ 原来是白→浅蓝的径向渐变,在乳白磨砂底上完全看不见(白上白)。
            //    改成深青中心 → 淡青边缘:中心实、边缘虚,像一颗真的光点。
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color(0xFF1A6B85), Color(0x337FE7FF)),
                        )
                    ),
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(text = "留光", fontSize = 38.sp, color = authInk)
        Spacer(modifier = Modifier.height(6.dp))
        Text(text = "把这一刻,留在这里", fontSize = 15.sp, color = authInkDim)
    }
}

@Composable
private fun AuthFieldLabel(text: String) {
    Text(text = text, fontSize = 15.sp, color = authInk)
}
