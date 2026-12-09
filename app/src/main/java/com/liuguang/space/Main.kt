package com.liuguang.space

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.liuguang.space.content.CreateWindowContent
import com.liuguang.space.content.HomeStage
import com.liuguang.space.content.MemoryListState
import com.liuguang.space.content.MemoryWindowContent
import com.liuguang.space.content.MenuWindowContent
import com.liuguang.space.content.AudioWindowContent
import com.liuguang.space.content.AuthWindowContent
import com.liuguang.space.content.ProfileWindowContent
import com.liuguang.space.content.SettingsWindowContent
import com.liuguang.space.content.SpatialDockContent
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
        // 长按光团弹出的菜单(修改/删除)
        WindowContainer(
            id = "menu_window",
            resizeType = ContainerResizeType.ContentSize,
            defaultCaptionBarType = CaptionBarType.AutomaticHide,
        ) {
            PicoTheme {
                Box(
                    modifier = Modifier
                        .windowConstraints(
                            minWidth = 320.dp, minHeight = 240.dp,
                            maxWidth = 420.dp, maxHeight = 360.dp,
                        )
                        .clip(RoundedCornerShape(28.dp))
                        .backgroundMaterial(enable = true, style = Material.Regular),
                ) {
                    MenuWindowContent()
                }
            }
        }
        // 新建光团窗口
        WindowContainer(
            id = "create_window",
            resizeType = ContainerResizeType.ContentSize,
            defaultCaptionBarType = CaptionBarType.AutomaticHide,
        ) {
            PicoTheme {
                Box(
                    modifier = Modifier
                        .windowConstraints(
                            minWidth = 480.dp, minHeight = 320.dp,
                            maxWidth = 700.dp, maxHeight = 560.dp,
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
        // ⚠️ 从 AttachmentPanel 改为 WindowContainer:
        // 贴片面板里的 Compose 控件实测收不到点击(entityUUID=0, hitHoverNodeIds=[]),
        // 而 WindowContainer 的点击一直正常(新建/设置/登录窗口都验证过)。
        // 可用性优先于"无边框贴片"的视觉。
        //
        // 尺寸说明:
        //   窗口实际像素尺寸由 SpatialDockContent 里的
        //   SpatialContainerUtils.resizeCurrentWindowContainer(420,760) 决定,
        //   但系统有**最小宽度限制**(实测最少给 640px)。
        //   所以这里不再用 windowConstraints 死锁宽高,直接 fillMaxSize ——
        //   让内容始终铺满窗口,避免"内容只占一半、右边留白"的错位感。
        WindowContainer(
            id = "dock_window",
            resizeType = ContainerResizeType.ContentSize,
            defaultCaptionBarType = CaptionBarType.AutomaticHide,
        ) {
            PicoTheme {
                Box(
                    modifier = Modifier
                        // ⚠️ 这里的宽高必须和窗口**实际像素尺寸**对得上。
                        // 实测:resizeCurrentWindowContainer 请求 420x760,
                        // 系统最小宽度限制让它变成 640x760 像素。
                        // 640px 在该屏(2560 宽)下换算约 300dp。
                        // 如果这里给太窄(比如 200dp),内容只占窗口左边一块,
                        // 右边留白 + 圆角错位 —— 看起来就是"两层窗口叠着"的接缝。
                        .fillMaxSize()
                        .clip(RoundedCornerShape(40.dp))
                        .backgroundMaterial(enable = true, style = Material.Thick),
                ) {
                    SpatialDockContent()
                }
            }
        }
        // 「我的」窗口(从工具条第三项打开)
        WindowContainer(
            id = "me_window",
            resizeType = ContainerResizeType.ContentSize,
            defaultCaptionBarType = CaptionBarType.AutomaticHide,
        ) {
            PicoTheme {
                Box(
                    modifier = Modifier
                        .windowConstraints(
                            minWidth = 420.dp, minHeight = 380.dp,
                            maxWidth = 560.dp, maxHeight = 640.dp,
                        )
                        .clip(RoundedCornerShape(32.dp))
                        .backgroundMaterial(enable = true, style = Material.Thick),
                ) {
                    ProfileWindowContent()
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
        ) {
            PicoTheme {
                Box(
                    modifier = Modifier
                        .windowConstraints(
                            minWidth = 480.dp, minHeight = 720.dp,
                            maxWidth = 620.dp, maxHeight = 1200.dp,
                        )
                        .clip(RoundedCornerShape(36.dp))
                        .backgroundMaterial(enable = true, style = Material.Thick),
                ) {
                    AuthWindowContent()
                }
            }
        }
    }
