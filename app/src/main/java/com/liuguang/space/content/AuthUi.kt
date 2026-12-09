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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator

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

private val authCyan = Color(0xFF9DF0FF)
private val authDim = Color(0xFFEDF4FF)
private val authCard = Color(0x33FFFFFF)

/**
 * 认证窗口的统一入口:内部在「登录」和「注册」之间切换。
 *
 * 为什么合并:原来两个独立窗口切换要关一个开一个,
 * 每次都触发 WindowContainer 的生命周期(创建 SpatialStubActivity),
 * 所以会明显卡一下。现在切换只是 Compose 重组,瞬间完成。
 */
@Composable
fun AuthWindowContent() {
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
    var error by remember { mutableStateOf<String?>(null) }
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

        Text(text = "登录", fontSize = 28.sp, color = Color.White)
        Spacer(modifier = Modifier.height(6.dp))
        Text(text = "登录后,你留下的光团只有你能看见", fontSize = 16.sp, color = authDim)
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
                    error = null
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
                    error = null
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
                        .background(Color(0x4DFF5A5A))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(text = error ?: "", fontSize = 15.sp, color = Color(0xFFFFD0D0))
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Button(
            onClick = {
                val err = AuthControl.login?.invoke(name.text.trim(), password.text)
                if (err == null) {
                    error = null
                    AuthState.currentUser.value = name.text.trim()
                } else {
                    error = err
                }
            },
            modifier = Modifier.fillMaxWidth().height(58.dp),
        ) {
            Text(text = "进入空间", fontSize = 20.sp, color = Color.White)
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 演示账号提示:一键填入,省去现场输入密码的麻烦
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0x1AFFFFFF))
                .clickable {
                    name = TextFieldValue("cs")
                    password = TextFieldValue("123456")
                    error = null
                }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "演示账号  cs / 123456", fontSize = 14.sp, color = authDim)
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = "点击填入", fontSize = 14.sp, color = authCyan)
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "还没有账号?", fontSize = 15.sp, color = authDim)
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
                Text(text = "注册 ›", fontSize = 16.sp, color = authCyan)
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
    var error by remember { mutableStateOf<String?>(null) }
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

        Text(text = "创建账号", fontSize = 28.sp, color = Color.White)
        Spacer(modifier = Modifier.height(6.dp))
        Text(text = "你的光团属于你,别人看不见", fontSize = 16.sp, color = authDim)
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
                    error = null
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
                    error = null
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
                    error = null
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
                        .background(Color(0x4DFF5A5A))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(text = error ?: "", fontSize = 15.sp, color = Color(0xFFFFD0D0))
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        Button(
            onClick = {
                if (password.text != password2.text) {
                    error = "两次输入的密码不一致"
                } else {
                    val err = AuthControl.register?.invoke(name.text.trim(), password.text)
                    if (err == null) {
                        error = null
                        AuthState.currentUser.value = name.text.trim()
                    } else {
                        error = err
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().height(58.dp),
        ) {
            Text(text = "创建并进入", fontSize = 20.sp, color = Color.White)
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "已经有账号?", fontSize = 15.sp, color = authDim)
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
                Text(text = "去登录 ›", fontSize = 16.sp, color = authCyan)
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
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(27.dp))
                    .background(Color(0x24FFFFFF)),
            )
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.radialGradient(listOf(Color.White, Color(0xEEE8F6FF)))
                    ),
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(text = "留光", fontSize = 38.sp, color = Color.White)
        Spacer(modifier = Modifier.height(6.dp))
        Text(text = "把这一刻,留在这里", fontSize = 15.sp, color = authDim)
    }
}

@Composable
private fun AuthFieldLabel(text: String) {
    Text(text = text, fontSize = 15.sp, color = Color.White)
}
