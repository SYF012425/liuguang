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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import kotlinx.coroutines.delay

/**
 * 空间扫描引导窗口。
 *
 * 用户需求:「点击光点就出现提示,根据提示完成当下环境的建模,并保存」
 *
 * 阶段流转(状态在 SpatialScanState,由 HomeStage 驱动):
 *   GUIDING → 提示环视房间,实时显示网格数 + 保存按钮
 *   SAVING  → 正在保存
 *   DONE    → 已保存,点光团即可打开
 */

// 本窗口文字色:scan_window 是乳白磨砂底,必须深色
private val scanInk = Color(0xFF1F2A33)
private val scanInkDim = Color(0x991F2A33)

@Composable
fun ScanGuideWindowContent() {
    // ⚠️ 2026-12-17:空间记录功能已关闭(见 SpatialRecordPolicy)。
    //   窗口保留,但只显示占位说明:不再展示扫描引导、网格计数与保存按钮。
    if (!SpatialRecordPolicy.ENABLED) {
        SpatialRecordNoticeContent()
    } else {
        ScanGuideContent()
    }
}

/** 空间记录已关闭时的占位说明 —— 不启动扫描、不申请权限 */
@Composable
private fun SpatialRecordNoticeContent() {
    val nav = LocalSpatialNavigator.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp, vertical = 26.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "记录空间", fontSize = 30.sp, color = scanInk)
            Button(onClick = { nav.closeWindowContainer() }) {
                Text(text = "✕", fontSize = 24.sp, color = Color.White)
            }
        }

        Spacer(modifier = Modifier.height(28.dp))

        Text(
            text = SpatialRecordPolicy.COMING_SOON,
            fontSize = 36.sp,
            color = scanInk,
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = SpatialRecordPolicy.REASON,
            fontSize = 20.sp,
            color = scanInk,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = SpatialRecordPolicy.NOTE,
            fontSize = 15.sp,
            color = scanInkDim,
        )

        Spacer(modifier = Modifier.height(30.dp))

        Button(
            onClick = { nav.closeWindowContainer() },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = "知道了", fontSize = 20.sp, color = Color.White)
        }
    }
}

/** 正常扫描引导内容(仅在 SpatialRecordPolicy.ENABLED = true 时使用) */
@Composable
private fun ScanGuideContent() {
    val nav = LocalSpatialNavigator.current
    val stage = SpatialScanState.stage.value
    val meshCount = SpatialScanState.meshCount.value
    val savedOk = SpatialScanState.savedOk.value

    // 轮询刷新网格数(扫描异步,网格陆续加进来)
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(stage) {
        if (stage == SpatialScanState.Stage.GUIDING) {
            while (SpatialScanState.stage.value == SpatialScanState.Stage.GUIDING) {
                tick++
                delay(500L)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp, vertical = 26.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        // 标题栏
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "记录这个空间", fontSize = 30.sp, color = scanInk)
            Button(onClick = {
                if (SpatialScanState.stage.value == SpatialScanState.Stage.GUIDING) {
                    SpatialMeshControl.toggle?.invoke(false)
                }
                SpatialScanState.reset()
                nav.closeWindowContainer()
            }) {
                Text(text = "✕", fontSize = 24.sp, color = Color.White)
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        when (stage) {
            SpatialScanState.Stage.GUIDING -> {
                GuideBody(meshCount = meshCount)
            }
            SpatialScanState.Stage.SAVING -> {
                Text(text = "正在保存…", fontSize = 22.sp, color = scanInk)
                Spacer(modifier = Modifier.height(10.dp))
                Text(text = "已扫描到 $meshCount 个区域", fontSize = 16.sp, color = scanInkDim)
            }
            SpatialScanState.Stage.DONE -> {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(Color(0x221F8A5B)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "✓", fontSize = 40.sp, color = Color(0xFF1F8A5B))
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = if (savedOk) "空间已保存" else "空间已更新",
                    fontSize = 24.sp,
                    color = scanInk,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "现在点开这个光团,就能走进这个空间了",
                    fontSize = 16.sp,
                    color = scanInkDim,
                )
                Spacer(modifier = Modifier.height(22.dp))
                Button(
                    onClick = {
                        SpatialScanState.reset()
                        nav.closeWindowContainer()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = "完成", fontSize = 20.sp, color = Color.White)
                }
            }
            SpatialScanState.Stage.IDLE -> {
                Text(text = "准备扫描…", fontSize = 20.sp, color = scanInkDim)
            }
        }
    }
}

/** 引导阶段主体:提示 + 实时进度 + 保存按钮 */
@Composable
private fun GuideBody(meshCount: Int) {
    Column {
        Text(text = "环视房间一圈", fontSize = 24.sp, color = scanInk)
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "慢慢转动身体,让头显看清四周的墙壁、地面和家具。\n" +
                "扫描到的轮廓会以淡蓝色显示出来。",
            fontSize = 16.sp,
            color = scanInkDim,
        )

        Spacer(modifier = Modifier.height(22.dp))

        // 实时网格数
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "已扫描区域", fontSize = 16.sp, color = scanInkDim)
            Text(
                text = "$meshCount 个",
                fontSize = 20.sp,
                color = if (meshCount > 0) Color(0xFF1F8A5B) else scanInkDim,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 简易进度条
        val pct = if (meshCount <= 0) 0f else (meshCount.coerceAtMost(8) / 8f)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(Color(0x1A000000)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(pct)
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xFF6E9A8A)),
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        Text(
            text = if (meshCount == 0) {
                "还没扫到轮廓。往前走几步,或转身看向不同方向。"
            } else {
                "继续环视,轮廓越完整,重建出来的空间越接近真实。"
            },
            fontSize = 14.sp,
            color = scanInkDim,
        )

        Spacer(modifier = Modifier.height(22.dp))

        Button(
            onClick = { SpatialMeshControl.finishScan?.invoke() },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = if (meshCount > 0) "保存这个空间" else "开始扫描",
                fontSize = 20.sp,
                color = Color.White,
            )
        }
    }
}
