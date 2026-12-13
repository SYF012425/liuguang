package com.liuguang.space

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.liuguang.space.content.CreateWindowContent
import com.liuguang.space.content.HomeStage
import com.liuguang.space.content.MemoryListState
import com.liuguang.space.content.MemoryWindowContent
import com.liuguang.space.content.MenuWindowContent
import com.liuguang.space.content.OwnerWindowContent
import com.liuguang.space.content.AudioWindowContent
import com.liuguang.space.content.AuthWindowContent
import com.liuguang.space.content.ProfileWindowContent
import com.liuguang.space.content.SettingsWindowContent
import com.liuguang.space.content.SpatialDockContent
import com.liuguang.space.content.ScanGuideWindowContent
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultStage
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.WindowContainer
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.platform.Material
import com.pico.spatial.ui.platform.resize.CaptionBarType
import com.pico.spatial.ui.platform.resize.ContainerResizeType

fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        DefaultStage {
            PicoTheme {
                HomeStage()
            }
        }
        // 预声明 10 个记忆窗口(按序号从动态记忆列表读内容;新建的光团会新增进列表)
        for (i in 0 until 10) {
            WindowContainer(
                id = "memory_window_$i",
                resizeType = ContainerResizeType.ContentSize,
                defaultCaptionBarType = CaptionBarType.AutomaticHide,
                // ⚠️ 显式 Placement.none()(2026-12-13 真机实测修复):
                //   真机上点开光团后窗口"看不见",查 dumpsys 发现:
                //     mLastNonFullscreenBounds=Rect(1668, 356 - 2492, 1820)
                //   而屏幕只有 1920 宽 —— 窗口被排到了**屏幕右侧外**。
                //   原因:不声明 placement 时,PICO 会按"已存在窗口"的策略
                //   把新窗口一路往右排,开几个之后就跑到视野外了。
                //   Placement.none() 明确表示"不相对任何窗口定位",
                //   系统就会把它放到用户正前方的默认位置。
                placement = { com.pico.spatial.ui.foundation.dsl.Placement.none() },
            ) {
                val mem = MemoryListState.memories.getOrNull(i)
                PicoTheme {
                    Box(
                        modifier = Modifier
                            .windowConstraints(
                                minWidth = 380.dp, minHeight = 280.dp,
                                maxWidth = 560.dp, maxHeight = 420.dp,
                            )
                            .clip(RoundedCornerShape(32.dp))
                            .backgroundMaterial(enable = true, style = Material.Regular),
                    ) {
                        if (mem != null) {
                            MemoryWindowContent(mem)
                        }
                    }
                }
            }
        }
        // 预声明 10 个音频窗口(独立于文字窗口,放在文字窗口右侧)
        for (i in 0 until 10) {
            WindowContainer(
                id = "audio_window_$i",
                resizeType = ContainerResizeType.ContentSize,
                defaultCaptionBarType = CaptionBarType.AutomaticHide,
                placement = {
                    val anchor = this.containers.firstOrNull { c -> c.id == "memory_window_$i" }
                    if (anchor != null) com.pico.spatial.ui.foundation.dsl.Placement.right(anchor, 16.dp)
                    else com.pico.spatial.ui.foundation.dsl.Placement.none()
                },
            ) {
                val mem = MemoryListState.memories.getOrNull(i)
                PicoTheme {
                    Box(
                        modifier = Modifier
                            .windowConstraints(
                                minWidth = 380.dp, minHeight = 280.dp,
                                maxWidth = 560.dp, maxHeight = 420.dp,
                            )
                            .clip(RoundedCornerShape(32.dp))
                            .backgroundMaterial(enable = true, style = Material.Regular),
                    ) {
                        if (mem != null && mem.audio != null) {
                            AudioWindowContent(mem)
                        }
                    }
                }
            }
        }
        // 长按光团弹出的菜单(修改内容 / 重命名 / 记录空间 / 删除)
        WindowContainer(
            id = "menu_window",
            resizeType = ContainerResizeType.ContentSize,
            defaultCaptionBarType = CaptionBarType.AutomaticHide,
            placement = { com.pico.spatial.ui.foundation.dsl.Placement.none() },
        ) {
            PicoTheme {
                Box(
                    modifier = Modifier
                        // 内容:标题 + 状态行 + 四个按钮 + 间距。
                        // 之前只有三个按钮时 maxHeight 480 够用,现在多了
                        // 「记录这个空间」,四个按钮 + 标题 + 状态行需要约 520dp,
                        // 提到 600 留足余量(内容本身也有滚动兜底)。
                        .windowConstraints(
                            minWidth = 340.dp, minHeight = 300.dp,
                            maxWidth = 460.dp, maxHeight = 600.dp,
                        )
                        .clip(RoundedCornerShape(28.dp))
                        .backgroundMaterial(enable = true, style = Material.Regular),
                ) {
                    MenuWindowContent()
                }
            }
        }
        // 新建 / 修改光团窗口
        //
        // ⚠️ 尺寸必须容得下**最长的那个状态**。实测内容高度:
        //   新建第一步:标题 + 内容 + 4 素材 + "下一步" ≈ 340dp
        //   新建第二步(命名):名字 + 可见性 + 确认 ≈ 420dp
        //   编辑模式:标题 + 内容 + 4 素材 + 名字 + 可见性 + 保存 ≈ 760dp ← 最长
        //
        // 之前 maxHeight 只有 560dp,编辑页底部"保存修改"按钮**被裁出窗口**,
        // 用户看不到也点不到 —— 这就是"修改光团有问题,确定都没有"的根因。
        WindowContainer(
            id = "create_window",
            resizeType = ContainerResizeType.ContentSize,
            defaultCaptionBarType = CaptionBarType.AutomaticHide,
            placement = { com.pico.spatial.ui.foundation.dsl.Placement.none() },
        ) {
            PicoTheme {
                Box(
                    modifier = Modifier
                        .windowConstraints(
                            minWidth = 520.dp, minHeight = 360.dp,
                            maxWidth = 760.dp, maxHeight = 1000.dp,
                        )
                        .clip(RoundedCornerShape(32.dp))
                        .backgroundMaterial(enable = true, style = Material.Regular),
                ) {
                    CreateWindowContent()
                }
            }
        }
        // 设置窗口(我的入口 / 开场动画开关 / 重播 / 退出登录)
        WindowContainer(
            id = "settings_window",
            resizeType = ContainerResizeType.ContentSize,
            defaultCaptionBarType = CaptionBarType.AutomaticHide,
            placement = { com.pico.spatial.ui.foundation.dsl.Placement.none() },
        ) {
            PicoTheme {
                Box(
                    modifier = Modifier
                        .windowConstraints(
                            // 保持和"新建窗口"接近的保守尺寸:过大可能导致窗口创建失败
                            minWidth = 460.dp, minHeight = 480.dp,
                            maxWidth = 620.dp, maxHeight = 760.dp,
                        )
                        .clip(RoundedCornerShape(32.dp))
                        .backgroundMaterial(enable = true, style = Material.Regular),
                ) {
                    SettingsWindowContent()
                }
            }
        }
        // 竖向快捷面板(新建 / 设置 / 我的)
        //
        // 目标:既要有**真磨砂玻璃**(Material.Thick 实时模糊,用户认可的那种质感),
        //       又要把宽度压下来。
        //
        // 关键组合(之前没试全):
        //   1) 窗口 `enableMaterialBackground = false` —— 关掉窗口自带的磨砂底板,
        //      外面的"大方框"就不渲染了;
        //   2) 内容里的窄胶囊自己挂 `backgroundMaterial(enable = true)` ——
        //      由 get 系统的实时模糊,所以磨砂质感依然是**真的**,不是自绘渐变。
        //
        // 之前"透明窗口 + 内容 backgroundMaterial 不渲染"失败的原因是
        // 当时没同时关掉窗口底板,两者叠加冲突。现在把窗口底板关掉,
        // 内容层的 material 才有机会自己渲染。
        WindowContainer(
            id = "dock_window",
            resizeType = ContainerResizeType.ContentSize,
            defaultCaptionBarType = CaptionBarType.AutomaticHide,
            enableMaterialBackground = false,
            placement = { com.pico.spatial.ui.foundation.dsl.Placement.none() },
        ) {
            PicoTheme {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    SpatialDockContent()
                }
            }
        }
        WindowContainer(
            id = "me_window",
            resizeType = ContainerResizeType.ContentSize,
            defaultCaptionBarType = CaptionBarType.AutomaticHide,
            placement = { com.pico.spatial.ui.foundation.dsl.Placement.none() },
        ) {
            PicoTheme {
                Box(
                    modifier = Modifier
                        // 用户要求"我的界面相对再大一点好看清楚"
                        // 加了光团管理列表(每条两行 + 三个按钮),原 420x380 太小
                        .windowConstraints(
                            minWidth = 620.dp, minHeight = 700.dp,
                            maxWidth = 820.dp, maxHeight = 1000.dp,
                        )
                        .clip(RoundedCornerShape(32.dp))
                        .backgroundMaterial(enable = true, style = Material.Thick),
                ) {
                    ProfileWindowContent()
                }
            }
        }
        // 主人主页窗口(点光团内容里的主人胶囊进来)        //
        // 为什么单独一个窗口而不是复用 me_window:
        //   me_window 是「我的」—— 只能看自己,还能改/删自己的光团;
        //   这里是「别人的主页」—— 只读,只能看他公开出来的光团。
        //   两者权限完全不同,合并会让"我的"里出现别人的管理按钮。
        WindowContainer(
            id = "owner_window",
            resizeType = ContainerResizeType.ContentSize,
            defaultCaptionBarType = CaptionBarType.AutomaticHide,
            placement = { com.pico.spatial.ui.foundation.dsl.Placement.none() },
        ) {
            PicoTheme {
                Box(
                    modifier = Modifier
                        .windowConstraints(
                            // ⚠️ 高度按**最少内容**定:头像 + 一句说明 + 空列表提示 + 隐私说明。
                            //    之前写 520dp,内容只有 400dp 出头,窗口底部空了一大块 ——
                            //    ContentSize 模式下 minHeight 会把窗口**撑到**这个值,
                            //    多出来的就是那块空白。
                            minWidth = 560.dp, minHeight = 700.dp,
                            maxWidth = 760.dp, maxHeight = 1000.dp,
                        )
                        .clip(RoundedCornerShape(32.dp))
                        .backgroundMaterial(enable = true, style = Material.Thick),
                ) {
                    OwnerWindowContent()
                }
            }
        }
        // 认证窗口(登录 + 注册合并为一个窗口)
        //
        // 为什么合并:原来登录/注册是两个独立 WindowContainer,切换时要关一个开一个,
        // 而每个 WindowContainer 都会创建自己的 SpatialStubActivity —— 窗口生命周期开销很大,
        // 表现出来就是"切换卡一下"。
        // 合并成一个窗口后,切换只是 Compose 内部重组,瞬间完成,没有任何窗口开销。
        WindowContainer(
            id = "auth_window",
            resizeType = ContainerResizeType.ContentSize,
            defaultCaptionBarType = CaptionBarType.AutomaticHide,
            placement = { com.pico.spatial.ui.foundation.dsl.Placement.none() },
        ) {
            PicoTheme {
                Box(
                    modifier = Modifier
                        .windowConstraints(
                            // ⚠️ 高度要容得下登录页最长的状态。
                            // 加了第二个演示账号(「点击填入」多一行)后,
                            // 内容高度多出约 50dp,原来的 minHeight=720 装不下,
                            // 底部「还没有账号?注册」被裁掉、窗口底板露出来。
                            // 现在 minHeight 提到 820。
                            minWidth = 480.dp, minHeight = 820.dp,
                            maxWidth = 620.dp, maxHeight = 1300.dp,
                        )
                        .clip(RoundedCornerShape(36.dp))
                        .backgroundMaterial(enable = true, style = Material.Thick),
                ) {
                    AuthWindowContent()
                }
            }
        }
        // 空间扫描引导窗口(长按光团 →「记录这个空间」)
        //
        // 内容按 SpatialScanState 的阶段切换:
        //   GUIDING → 提示环视房间 + 实时网格数 + 保存按钮
        //   SAVING  → 正在保存
        //   DONE    → 已保存,点光团即可打开
        WindowContainer(
            id = "scan_window",
            resizeType = ContainerResizeType.ContentSize,
            defaultCaptionBarType = CaptionBarType.AutomaticHide,
            placement = { com.pico.spatial.ui.foundation.dsl.Placement.none() },
        ) {
            PicoTheme {
                Box(
                    modifier = Modifier
                        .windowConstraints(
                            minWidth = 460.dp, minHeight = 360.dp,
                            maxWidth = 620.dp, maxHeight = 720.dp,
                        )
                        .clip(RoundedCornerShape(32.dp))
                        .backgroundMaterial(enable = true, style = Material.Regular),
                ) {
                    ScanGuideWindowContent()
                }
            }
        }
    }
