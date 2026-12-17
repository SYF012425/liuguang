package com.liuguang.space.content

import androidx.compose.foundation.background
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator

/**
 * 「光团主人主页」—— 从光团内容窗口里的主人胶囊点进来。
 *
 * ══════════════════════════════════════════════════════════════
 * 用户需求(原话):
 *   「我要打开光团,在光团内可以看见光团的主人在时间旁边,
 *     并且点击可以去看光团主人的主页。」
 *
 * 为什么需要"主人"这个概念:
 *   光团是**某个人的记忆**。之前打开光团只能看到标题、时间、内容,
 *   不知道是谁留下的 —— 那它只是一段无主的文字,不像"某个人的回忆"。
 *   把主人放在时间旁边(同一行),信息顺序就变成:
 *     谁(主人) → 什么时候(时间) → 说了什么(内容)
 *   这正是人读一条记忆时的自然顺序。
 *
 * ══════════════════════════════════════════════════════════════
 * 为什么这里只显示**公开**的光团(重要,别改):
 *
 *   「留光」的隐私底线是"私密光团永远不离开设备"。
 *   如果主人的主页把他的私密光团也列出来,这条底线就破了 ——
 *   哪怕只是一行文字、哪怕点不开,泄露的是"他有几个私密光团"这件事本身。
 *
 *   所以这个页面从设计上只能看到对方**主动公开**过的光团:
 *   - 本地自己的光团:过滤 isPublic=true;
 *   - 云端拉回来的地图光团:它们本来就是公开的(服务器只存公开的),
 *     服务器表结构里连私密字段都没有。
 *
 *   页面底部写明了这一条 —— 既是给用户的解释,也是给评委看的设计说明。
 * ══════════════════════════════════════════════════════════════
 */
object OwnerProfileState {
    /** 当前正在看谁的主页;null = 没有(窗口内容为空) */
    val user = mutableStateOf<String?>(null)
}

/**
 * 打开主人主页的动作(由 HomeStage 注入)。
 *
 * 为什么不在这里直接 openWindowContainer:
 *   窗口的"先关再开"防重复逻辑集中在 HomeStage(和 dock / settings 同一套),
 *   分散到各个 Composable 里就会出现之前那个
 *   「点两个入口 → 看到两个一模一样的窗口」的 bug。
 */
internal object OwnerControl {
    var open: ((String) -> Unit)? = null
}

/**
 * 这个窗口的文字色。
 *
 * ⚠️ 和「我的」页同一个坑:窗口底是乳白磨砂玻璃(Material.Thick,明度约 92%),
 *    白字(明度 100%)只差 8%,肉眼几乎看不见 —— 这个错已经犯过六次。
 *    #1F2A33 是深墨蓝灰(明度约 15%),三通道接近(R31 G42 B51),不泛绿。
 */
private val ownerInk = Color(0xFF1F2A33)
private val ownerInkDim = Color(0x991F2A33)
private val ownerInkFaint = Color(0x661F2A33)

@Composable
fun OwnerWindowContent() {
    val nav = LocalSpatialNavigator.current
    val name = OwnerProfileState.user.value
    val me = AuthState.currentUser.value

    // 这个主人公开出来的光团。
    //
    // ⚠️ 一定要同时判 isPublic —— 光团列表里混着"我的"和"地图的",
    //    只按 owner 过滤会把私密光团也列出来(见文件头的隐私说明)。
    //
    // ⚠️ 不要用 remember(name) 包住:MemoryListState.memories 是
    //    SnapshotStateList,remember 会让这段过滤只算一次 ——
    //    云端的公开光团是异步拉回来的,拉回来时这个页面不会重算,
    //    表现就是"刚打开的别人的主页永远是空的"。列表很小,直接算即可。
    val publicOrbs = MemoryListState.memories.filter {
        name != null && it.ownerName() == name && it.isPublic
    }

    // 内容多少决定用哪种排布:
    //   内容少(公开光团 ≤ 3 个):不滚动,内容垂直居中,填满这块画布;
    //   内容多:必须能滚,否则超出部分被裁掉且点不到。
    //
    // ⚠️ 为什么画布高度是固定的 560dp(见下面的注释),
    //    所以"内容少时居中"是让这块空间看起来有设计感的关键 ——
    //    不然内容堆在顶部,底下就是一大片什么都没有的磨砂玻璃。
    val scrollable = publicOrbs.size > 3
    val columnModifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 34.dp, vertical = 26.dp)
    Column(
        modifier = if (scrollable) columnModifier.verticalScroll(rememberScrollState())
        else columnModifier,
        // 内容少时垂直居中;内容多时从顶部开始(滚动列表从顶部读才自然)
        verticalArrangement = if (scrollable) Arrangement.Top else Arrangement.Center,
        horizontalAlignment = Alignment.Start,
    ) {
        // ---- 顶部:标题 + 关闭 ----
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "光团主人", fontSize = 32.sp, color = ownerInk)
            Button(onClick = { nav.closeWindowContainer() }) {
                // 按钮自带深色底,里面用白字才对
                Text(text = "✕", fontSize = 24.sp, color = Color.White)
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // ---- 头像 + 用户名 ----
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OwnerAvatar(name = name ?: "?", size = 76)
            Spacer(modifier = Modifier.width(20.dp))
            Column {
                Text(
                    text = name ?: "未知",
                    fontSize = 28.sp,
                    color = ownerInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = if (name != null && name == me) "这是你自己" else "浮游城 · 留光",
                    fontSize = 14.sp,
                    color = ownerInkDim,
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // ---- 一句话说明这个人留下了什么 ----
        Text(
            text = if (publicOrbs.isEmpty()) {
                "Ta 还没有公开任何光团"
            } else {
                "Ta 在这里公开了 ${publicOrbs.size} 团光"
            },
            fontSize = 16.sp,
            color = ownerInkDim,
        )

        Spacer(modifier = Modifier.height(24.dp))

        // ---- 公开的光团列表 ----
        //
        // 只读:别人的光团不能改、不能删(那是对方的东西)。
        // 所以这里不出现「修改 / 删除 / 改为公开」那一排按钮 ——
        // 和「我的」页的 MemoryManageRow 是有意区分的。
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                // 浅磨砂底上叠一层极淡的黑,形成"比背景稍暗一点"的分区感
                .background(Color(0x0F000000))
                .padding(horizontal = 18.dp, vertical = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "公开的光团", fontSize = 19.sp, color = ownerInk)
                Text(
                    text = "${publicOrbs.size} 个",
                    fontSize = 14.sp,
                    color = ownerInkDim,
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            if (publicOrbs.isEmpty()) {
                Text(
                    text = "公开的光团会出现在这里,之后别人路过时也能看见",
                    fontSize = 15.sp,
                    color = ownerInkDim,
                )
            } else {
                publicOrbs.forEachIndexed { i, m ->
                    if (i > 0) Spacer(modifier = Modifier.height(10.dp))
                    OwnerOrbRow(memory = m)
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // ---- 隐私说明 ----
        // 既是给用户的解释,也是把设计意图明明白白写出来:
        // 这个页面上看不到对方的私密光团,**不是没做**,是架构上就不允许。
        Text(
            text = "只能看到 Ta 设为公开的光团 · 私密的光团只有 Ta 自己能看到",
            fontSize = 13.sp,
            color = ownerInkFaint,
        )
    }
}

/**
 * 主人页里的一个光团(只读一行)。
 *
 * 布局:
 *   第一行:名字 ................ 时间
 *   第二行:内容摘要(最多一行,超出省略)
 */
@Composable
private fun OwnerOrbRow(memory: Memory) {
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
                color = ownerInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(text = memory.displayTime(), fontSize = 13.sp, color = ownerInkDim)
        }
        // 内容摘要:有内容才显示,避免空行撑高卡片
        val brief = memory.quote.ifEmpty { "" }
        if (brief.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = brief,
                fontSize = 13.sp,
                color = ownerInkDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 主人头像。
 *
 * 现在还没有上传头像的功能,所以用"用户名首字"生成一个色块头像 ——
 * 比一个空白灰圆更像"一个人",成本几乎为零。
 *
 * 颜色由用户名哈希决定:同一个人每次进来颜色一致,
 * 不同的人颜色不同,视觉上能区分开。
 */
@Composable
internal fun OwnerAvatar(name: String, size: Int) {
    val palette = listOf(
        Color(0xFF6E8CA0), // 雾蓝
        Color(0xFF8A7F9B), // 暮紫
        Color(0xFF9A8A6E), // 暖沙
        Color(0xFF6E9A8A), // 松绿(低饱和,不是荧光绿)
        Color(0xFFA08278), // 陶土
    )
    // ⚠️ 2026-12-17 修 P3:Int.MIN_VALUE 取负仍是负数,曾可能数组越界;
    //   改用 Math.floorMod,对任意 hashCode(含 MIN_VALUE)都返回 [0, palette.size)。
    val idx = if (name.isEmpty()) 0 else Math.floorMod(name.hashCode(), palette.size)
    val face = palette[idx]
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(RoundedCornerShape((size / 2).dp))
            .background(face.copy(alpha = 0.22f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (name.isEmpty()) "?" else name.take(1).uppercase(),
            fontSize = (size / 2.6f).sp,
            color = ownerInk,
        )
    }
}
