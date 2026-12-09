# 留光

> 有些瞬间,只在某个地方发生。我们把它们封存在发生的地方,像在真实世界里留下一团光。

「留光」是一款 **PICO 空间应用(PICO Spatial SDK 6.3.4 / Kotlin)**:你在真实空间的任意位置放下一枚发光的"光团"锚点,把那一刻的**文字、照片、视频、声音、3D 场景**封存进去。路过的人走到这里点开它,就能沉浸式地"走进你的生活瞬间"——看到你看到的、听到你听到的、读到你留下的那句话。

## 核心体验

- **留下光团**——在空间里放下一枚磨砂光团,写下标题、想留的话、给它起个名字,可附照片、视频、环境声、3D 场景。
- **撞见记忆**——走到光团前点开,文字、照片、视频、声音一起重现那一刻。
- **自由布置**——光团、照片、视频都可拖动;照片与视频始终正面朝你;双指可缩放;3D 模型可拖动缩放、点一下关闭。
- **后台声音**——音频独立于窗口播放,像"放着歌去看别的光团"。
- **管理光团**——长按弹出菜单,可**重命名 / 修改 / 删除**。
- **隐私优先**——账号登录后才能进入空间,光团归属于你,重启不丢。

## 交互设计

| 操作 | 效果 |
|---|---|
| **长按空白处** | 唤出竖向胶囊工具条(新建 / 设置),浮现在手指所点位置,可拖动调整 |
| **点光团** | 有文字弹出文字窗口;有音频弹出音频窗口(**两个独立窗口并排**);有视频开始播放;有照片显示照片 |
| **长按光团** | 弹出菜单:重命名 / 删除 / 修改 |
| **点视频面板** | 播放 / 暂停;面板下方的进度条与音量条可精确拖动 |
| **拖动照片 / 视频 / 光团 / 3D 模型** | 自由改变位置 |
| **双指捏合** | 缩放照片 / 视频 / 3D 模型 |

## 技术实现

| 项 | 值 |
|---|---|
| 平台 | PICO OS 6 · Spatial(Full Space / Stage 容器) |
| 语言 | Kotlin + Jetpack Compose |
| SDK | PICO Spatial SDK **6.3.4** |
| 构建 | Android Gradle Plugin 8.13 / Gradle 8.13 / JDK 21 |
| 空间交互 | `detectSpatialPointerEvent`(点击与自研长按) / `detectSpatialDragGesture` / `detectSpatialScaleGesture` |
| 多窗口 | `WindowContainer`,每个光团独立文字窗口 + 独立音频窗口 |
| 本地存储 | `SharedPreferences` + JSON(账号信息、光团列表,重启可恢复) |

### 关键技术点

- **视频播放**——SDK 6.3.4 的 `VideoMaterial` 在 Kotlin metadata 中被标记为 `internal`,直接用 Kotlin 无法调用。项目通过反射绕过了这层限制,完整方案见下方"踩坑记录"。
- **照片/视频始终面向用户**——使用 SDK 内置 `LookAtComponent().setViewerAsTarget()`,而非手写 HMD 朝向计算。
- **开场动画(LINK START)**——黑幕球体 + 光之隧道速度线 + HUD 逐行点亮 + 光团飞入 + 程序合成音效,全部由代码生成,无外部视频素材。
- **空间射线兜底**——`detectSpatialPointerEvent` 只在射线命中实体时回调,空白处会打空导致收不到事件。项目在场景中放置了不可见的碰撞平面承接射线,保证"长按空白处"始终可用。

## 运行

```bash
# 环境要求:PICO CLI、JDK 21、Android SDK(Build Tools 35)

# 1. 启动模拟器(保持该窗口开启,--watch 防止被回收)
pico-cli emulator start --avd Pico_Emulator_6_3 --watch

# 2. 构建
./gradlew assembleDebug

# 3. 安装并启动
pico-cli app install app/build/outputs/apk/debug/app-debug.apk --replace
pico-cli app launch com.liuguang.space
```

> **注意**:本项目使用 Stage(全空间)容器,运行时独占整个空间,其他应用会退到后台。这是 PICO OS 6 Full Space 的设计机制——Stage 用于无边界的沉浸式场景,而 WindowContainer 才支持多应用共存。

## 目录结构

```
app/src/main/java/com/liuguang/space/
├── Main.kt                      # 应用入口:Stage + 全部 WindowContainer 声明
├── content/
│   ├── HomeStage.kt             # 核心场景:光团、手势、窗口联动、照片/视频/音频/3D
│   ├── Intro.kt                 # 开场动画 LINK START + HUD + 设置窗口
│   ├── Auth.kt                  # 账号存储与登录状态
│   ├── AuthUi.kt                # 登录 / 注册界面(单窗口内切换)
│   └── MemoryStore.kt           # 光团本地持久化
└── platform/                    # Application + LaunchActivity(含调试广播入口)

app/src/main/assets/             # 演示素材:照片、音频、视频、glb 模型
```

## 调试入口

应用内置了几个调试广播,便于在模拟器上验证(模拟器的 `input tap` 无法驱动空间射线交互):

```bash
adb shell am broadcast -a com.liuguang.DEBUG_LOGIN     # 跳过开场,直接弹登录窗口
adb shell am broadcast -a com.liuguang.DEBUG_ENTER     # 模拟已登录,直接进主场景
adb shell am broadcast -a com.liuguang.DEBUG_DOCK      # 唤出竖向工具条
adb shell am broadcast -a com.liuguang.DEBUG_CONFIRM   # 收掉开场
```

## 踩坑记录(对二次开发有价值)

以下问题都已在代码中以注释形式标注:

1. **`VideoMaterial` 需反射创建** —— 构造器在字节码中是 public,但 Kotlin 元数据标记为 internal。必须用 `VideoMaterial(BlendingMode)` 构造器(无参构造会得到空指针资源),并对结果调用 `toGlobal()`,否则报 "closed VideoMaterial"。
2. **视频数据源必须用 `AssetFileDescriptor`** —— `CypressMediaPlayer.setDataSource(String)` 不支持 `asset://` 协议,会返回 `ERROR_IO`。
3. **视频必须 `prepareAsync()`** —— 同步 `prepare()` 会得到 `state 0 is invalid`。
4. **`TextureResource.load` 会自动加 `asset://` 前缀** —— 不要再手动加,否则路径变成 `asset://asset://...` 报 `NO_ENTRY`。而 `AudioResource.load` 的 URL **需要**手动加 `asset://`。
5. **大图必须压缩** —— 13.7MB 的原图会在主线程解码导致卡死,应压缩到 ~1024px / ~180KB。
6. **`AttachmentPanel` 不能挂 `CollisionComponent`** —— 挂上后整个面板不再渲染。
7. **长按判定要用指针 2D 坐标** —— 用 `position3D` 会因 billboard 旋转导致命中点漂移,把"按住不动"误判为拖动。
8. **`detectSpatialPointerEvent` 需要射线命中实体才回调** —— 空白处需要用隐形碰撞平面兜底。

## 素材说明

原型阶段的照片、音频、视频、3D 模型为演示素材。真实"记录生活"由用户在空间里创建光团并添加内容——目前的素材选择器支持在预置素材间循环切换,接入系统文件选择器后可支持任意照片。

## 关于本项目

参加 **PICO Space Program 2026**(PICO Spatial 赛道)。

团队:**浮游城开发组**

作品围绕"记录美好生活、分享体验"——把空间变成一本可以走进去的生活日记。照片和视频记录了画面,却丢掉了**地点、氛围和当时的情绪**;「留光」想做的,是把美好瞬间留在它真实发生的地方。
