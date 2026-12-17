# 留光

> 有些瞬间,只在某个地方发生。我们把它们封存在发生的地方,像在真实世界里留下一团光。

「留光」是一款 **PICO 空间应用(PICO Spatial SDK 6.3.4 / Kotlin)**:你在真实空间的任意位置放下一枚发光的"光团"锚点,把那一刻的**文字、照片、视频、声音、3D 场景**封存进去。路过的人走到这里点开它,就能沉浸式地"走进你的生活瞬间"——看到你看到的、听到你听到的、读到你留下的那句话。

---

## 核心体验

- **留下光团** —— 在空间里放下一枚磨砂光团,写下标题、想留的话、给它起个名字,可附照片、视频、环境声、3D 场景。
- **撞见记忆** —— 走到光团前点开,文字、照片、视频、声音一起重现那一刻。
- **看见是谁留下的** —— 光团内容窗口显示**主人**和**时间**,点头像可以进入**主人主页**,看到 Ta 公开过的所有光团。
- **跨设备分享** —— 设为「公开」的光团上传云端,别人在附近就能看到并点开。
- **云端为准** —— 公开光团以云端为唯一数据源(含位置):你删除/设为私密后,别人那边同步时立即消失;拉取失败时保留现有地图光团,不会把人清空。
- **自由布置** —— 光团、照片、视频都可拖动;照片与视频始终正面朝你;双指可缩放;3D 模型可拖动缩放、点一下关闭。
- **多窗口共存** —— 每个光团独立文字窗口 + 独立音频窗口,可同时打开多个互不干扰。
- **后台声音** —— 音频独立于窗口播放,像"放着歌去看别的光团"。
- **管理光团** —— 长按弹出菜单,可**重命名 / 修改 / 删除**;「我的」页里可直接管理全部。(「记录空间」入口已暂停,只保留占位说明)
- **空间记录(暂停开放)** —— 房间扫描与空间重建需要**原始传感器流或官方重建服务**,当前版本已关闭该功能:各入口保留并显示「需要原始传感器流或官方重建服务 · 敬请期待」,不申请权限、不启动扫描,相关接口已短路;已有本地房间存档不删除,代码保留待后续接入后重新开放。
- **隐私优先** —— 账号登录后才能进入空间;私密光团**永不上传**。

---

## 隐私设计(核心)

这是「留光」的立身之本,不是一个可选项。

### 数据边界

| 数据 | 位置 |
|---|---|
| 私密光团 | **只在设备本地** —— 服务端表结构里连字段都没有 |
| 公开光团 | 云端(只有用户主动勾选「公开」的才上传) |
| 账号密码 | 云端(PBKDF2-SHA256,20 万次迭代,每账号独立盐) |

> 「私密光团不会上传」这件事**从架构上就成立**,而不是靠一句承诺 ——
> 服务端根本没有存私密内容的列。

### 三条强制规则

| 身份 | 自己的光团 | 别人的光团 | 未登录 |
|---|---|---|---|
| 看 | ✓ | ✓(仅公开的) | ✗ |
| 改内容 / 改名 | ✓ | ✗ | ✗ |
| 改可见性 | ✓ | ✗ | ✗ |
| 删 | ✓ | ✗ | ✗ |

**实现上做了三层防护**,不只是把按钮藏起来:

1. **唯一判据** —— `Memory.isMine()`,按 `owner`(用户名)判断,不依赖 UI 状态
2. **UI 分形态** —— 别人的光团菜单里根本没有任何操作按钮
3. **动作层强校验** —— `updateMemory` / `renameMemory` / `deleteMemory` / `toggleMemoryPublic` 四个底层函数各有一道闸门,不满足直接拒绝并打警告

> 为什么第 3 层必要:别人的光团被设为「公开」后,`toggleMemoryPublic`
> 会立刻调 `shareMemory` 把它上传、或 `unshareMemory` 把它下线 ——
> 用 cs 的 token 操作 test 的数据,等于篡改对方的记忆。

---

## 交互设计

### 支持手柄和手势(两种都行)

| 交互方式 | 说明 |
|---|---|
| **Poke** | 手指直接戳 |
| **DirectPinch** | 拇指食指捏合 |
| **GazePinch** | 视线瞄准 + 捏合 |
| **RayBasedPinch** | 手柄射线 + 扳机 |

> 代码用 `detectSpatialPointerEvent` + `TargetEntity.any()`,
> **自动接收全部四种输入源**,不需要为手势单独开启。
> 但 PICO 系统里手部和手柄是两种模式,需要在系统设置里启用「手势交互」。

### 常用操作

| 操作 | 效果 |
|---|---|
| **长按空白处** | 唤出竖向胶囊工具条(新建 / 设置 / 我的) |
| **点光团** | 有文字弹内容窗口;有音频弹音频窗口;有视频开始播放;有照片显示照片 |
| **长按光团** | 弹出菜单:重命名 / 删除 / 修改(仅自己的光团) |
| **点主人头像** | 进入主人主页,看 Ta 公开的光团 |
| **点视频面板** | 播放 / 暂停;面板下方进度条与音量条 |
| **拖动照片 / 视频 / 光团 / 3D 模型** | 自由改变位置 |
| **双指捏合** | 缩放照片 / 视频 / 3D 模型 |
| 抓取房间模型(暂停开放) | 空间记录关闭后不再加载房间模型;手势代码保留 |

---

## 技术实现

| 项 | 值 |
|---|---|
| 平台 | PICO OS 6 · Spatial(Stage 容器) |
| 语言 | Kotlin + Jetpack Compose |
| SDK | PICO Spatial SDK **6.3.4** |
| 构建 | AGP 8.13 / Gradle 8.13 / JDK 21 |
| 空间交互 | `detectSpatialPointerEvent` / `detectSpatialDragGesture` / `detectSpatialScaleGesture` / `detectSpatialTransformGesture`(仅房间模型;空间记录暂停期间不生效) |
| 空间重建(暂停开放) | 代码保留:`MeshTrackingManager` + `MeshResource.createWithMeshModel`(扫描房间 → 保存 → 回放);`PhysicallyBasedMaterial` + `computeNormals()` 真实感材质;悬浮房间模型自适应缩放 2.6m。当前由 `SpatialRecordPolicy.ENABLED=false` 关闭全部入口与接口 |
| 多窗口 | `WindowContainer` —— 每个光团独立文字窗口 + 独立音频窗口 |
| 本地存储 | `SharedPreferences` + JSON(**按用户名隔离存档**) |
| 云端 | 自建 Python + SQLite 服务(`server/`),含 APK 下载页与 `/api/*` 接口 |

### 架构要点

- **开场动画(LINK START)** —— 黑幕球体 + 光之隧道速度线 + HUD 逐行点亮 + 光团飞入 + 程序合成音效,**全部代码生成,无外部视频素材**。
- **光团可见性的唯一出口** —— `setClustersVisible()`,必须同时满足「已登录 && 已确认进入场景」。任何一个条件不满足就隐藏,调用方传 `true` 也绕不过去。
- **光团创建的唯一入口** —— `spawnCluster(pos, mem)`,统一负责注入可见性回调 + 初始隐藏 + 挂载素材。四个调用点都只做 `add` + 入列。
- **账号隔离** —— 存档按 `memories_json_<SHA256(用户名)>` 分 key,换账号读的是另一份,不会串号(哈希而非有损替换,避免两个用户名碰撞到同一 key)。
- **空间记录(暂停开放)** —— 因缺少原始传感器流或官方重建服务,2026-12-17 起关闭:新增 `SpatialRecordPolicy`(总开关 `ENABLED=false`、占位文案),工具球「记录空间」、长按菜单「记录这个空间」、设置「空间记录」、内容窗口「空间记录」均改为只展示「需要原始传感器流或官方重建服务 · 敬请期待」;`SpatialMeshManager` 的扫描/保存/回放接口全部短路,`SPATIAL_DATA` 权限不再申请。代码与已有存档保留(原实现:扫描时把 `MeshAnchor` 的顶点/索引/位姿序列化成 `filesDir/roommesh/<id>.json`;回放时 `MeshModel` → `MeshResource` 重建;PBR 暖灰 + 平滑法线 + 单面渲染;悬浮模型自适应缩放到 2.6m;距扫描原点 4m 过滤、最多渲染 40 个)。
- **公开光团云端为准** —— `applyRemoteOrbs` 每次同步清空全部云端来源光团并按云端列表全量重建(坐标原样使用);`recentlyDeletedIds` 在 60 秒内跳过刚删除的 id,防止云端同步把已删光团"复活";`/api/nearby` 在 `excludeUser` 为空时返回全部公开光团(含自己的,`mine` 字段标识),自己的公开光团拖动后通过 `/api/share` 把新位置推回云端;同步失败回调 `null` 时保留现有地图光团。
- **删除一致性** —— 删除光团三层修复:无 token 时明确提示"登录会话已失效";`unshareMemory` 失败 1.5 秒后重试一次;删除立即从本地列表与场景移除,同步竞态用 `recentlyDeletedIds` 兜底;同步失败分支也立即移除已删光团。
- **健壮性(2026-12-17 补)** —— 主循环与开场 `tick` 包 try/catch(单帧异常不终止动画);GLB 加载失败只记日志不崩场景;相册选图改为 `openInputStream` 拷贝到应用缓存(修 scoped storage 下 `MediaStore.DATA` 返回 null 导致照片静默丢失);调试广播仅在 `BuildConfig.DEBUG` 构建注册。
- **空间射线兜底** —— `detectSpatialPointerEvent` 只在射线命中实体时回调,空白处会打空。场景里放了一块不可见碰撞平面承接射线,保证「长按空白处」始终可用。

---

## 运行

```bash
# 环境要求:PICO CLI、JDK 21、Android SDK(Build Tools 35)

# 1. 启动模拟器(保持该窗口开启,--watch 防止被回收)
pico-cli emulator start --avd Pico_Emulator_6_3 --watch

# 2. 构建
./gradlew assembleDebug

# 3. 安装并启动
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.liuguang.space/.platform.LaunchActivity
```

> **注意**:本项目使用 Stage(全空间)容器,运行时独占整个空间,其他应用会退到后台。
> 这是 PICO OS 6 Full Space 的设计机制 —— Stage 用于无边界沉浸式场景,
> 而 `WindowContainer` 才支持多应用共存。

### 演示账号

| 账号 | 密码 |
|---|---|
| `cs` | `123456` |
| `test` | `123456` |

登录页有「点击填入」按钮,不用手打。

### 云端服务

`server/liuguang_server.py` —— Python 标准库 + SQLite,无第三方依赖。

```bash
# 部署(可参考 server/liuguang.service)
python3 liuguang_server.py

# 接口
/api/health  /api/register  /api/login  /api/logout  /api/whoami
/api/share   /api/unshare   /api/nearby /api/stats  /api/debug/dump

# 下载页与安装包(server/static/)
GET /                               -> 下载页 index.html
GET /download/liuguang_1213.apk     -> 安装包(静态文件流式返回)
```

> 线上地址:`http://39.96.19.51:8080/`(下载页),`http://39.96.19.51:8080/download/liuguang_1213.apk`(APK)。  
> `/download/` 路由在 12/13 下午服务器回滚时丢失,12/17 已恢复为从 `server/static/` 流式返回,并上传了最新构建的 APK。

> ⚠️ **明文 HTTP 是赛期内的明确取舍**:服务器在境内,域名需 ICP 备案才能走 443,
> 备案要 1-3 周来不及。因此走 `http://IP:8080`,并在 `network_security_config.xml`
> 里**精确放行这一个 IP**(`base-config` 仍禁止明文)。
> 正式上线必须换 HTTPS —— 这不是"没做好",是时间压力下的取舍。

---

## 目录结构

```
app/src/main/java/com/liuguang/space/
├── Main.kt                      # 应用入口:Stage + 全部 WindowContainer 声明
├── content/
│   ├── HomeStage.kt             # 核心场景:光团、手势、窗口联动、照片/视频/音频/3D
│   ├── Intro.kt                 # 开场动画 LINK START + HUD + 设置 + 「我的」页
│   ├── Auth.kt                  # 账号状态与内置账号
│   ├── AuthUi.kt                # 登录 / 注册界面(单窗口内切换)
│   ├── CloudApi.kt              # 云端接口(注册/登录/分享/拉取)
│   ├── MemoryStore.kt           # 光团本地持久化(按用户名隔离)
│   ├── OwnerProfile.kt          # 光团主人主页
│   └── PerfSwitches.kt          # 性能调试开关
└── platform/                    # Application + LaunchActivity(含调试广播)

server/
├── liuguang_server.py           # 云端服务(Python + SQLite)
├── liuguang.service             # systemd 配置
└── static/
    ├── index.html               # 下载页
    └── liuguang_1213.apk        # 最新安装包(部署时放入,不提交进 Git)

app/src/main/assets/             # 演示素材:照片、音频、视频、glb 模型
```

---

## 调试入口

应用内置了一批调试广播,便于在模拟器上验证
(模拟器的 `input tap` 无法驱动空间射线交互,这是官方限制):

```bash
# 流程
adb shell am broadcast -a com.liuguang.DEBUG_CONFIRM         # 跳过开场直接进场景
adb shell am broadcast -a com.liuguang.DEBUG_LOGIN           # 打开登录窗口
adb shell am broadcast -a com.liuguang.DEBUG_LOGIN_SUCCESS   # 模拟登录成功
adb shell am broadcast -a com.liuguang.DEBUG_MINIMIZE_AUTH   # 最小化登录窗口
adb shell am broadcast -a com.liuguang.DEBUG_CLOSE_AUTH      # 关闭登录窗口

# 内容
adb shell am broadcast -a com.liuguang.DEBUG_CREATE_MEMORY    # 建测试光团
adb shell am broadcast -a com.liuguang.DEBUG_MAKE_PUBLIC_ORB  # 建公开光团并上传
adb shell am broadcast -a com.liuguang.DEBUG_MAKE_VIDEO_ORB   # 建带视频的光团
adb shell am broadcast -a com.liuguang.DEBUG_OPEN_MEMORY_WINDOW --ei index 0

# 验证
adb shell am broadcast -a com.liuguang.DEBUG_TRY_HACK_OTHER_ORB  # 越权测试(应全被拒)
adb shell am broadcast -a com.liuguang.DEBUG_MENU_OTHER_ORB      # 别人的光团菜单(只读)
adb shell am broadcast -a com.liuguang.DEBUG_RAYCAST_CLOSE_BTN   # 关闭按钮几何诊断
```

---

## 踩坑记录(对二次开发有价值)

以下问题都已在代码中以注释形式详细标注。

### 空间交互

1. 🔴 **`detectSpatial*Gesture` 绝不能用裸 `TargetEntity.any()`** —— 这个坑在本项目踩了 **3 次**(transform gesture 导致长按失效 ×2、drag/scale gesture 导致**点击全失效**)。复合手势在"识别阶段"就会消费事件流,裸 `any()` 等于抢走所有按下事件,`detectSpatialPointerEvent` 收不到完整的 down/up 序列。**必须用 `any { 条件 }` 把作用域收窄到真正需要的实体**:
   ```kotlin
   // 对:只有可拖动实体参与识别
   detectSpatialDragGesture(context, TargetEntity.any { isCluster(it) || isPhotoPanel(it) })
   // 错:抢走所有点击
   detectSpatialDragGesture(context, TargetEntity.any())
   ```
   只有 `detectSpatialPointerEvent` 本身可以用裸 `any()`(它是基础事件,本来就该收全部)。
2. **`AttachmentPanel` 里的 Compose 控件收不到空间射线点击** —— 这个坑在本项目中踩了 **7 次以上**。任何需要点击的东西都不能放在贴片里,必须用 3D 几何体 + 隐形碰撞盒。
3. **`detectSpatialPointerEvent` 需要射线命中实体才回调** —— 空白处射线打空,事件根本不会产生。必须放隐形碰撞平面兜底。
4. **长按判定要用指针 2D 坐标** —— 用 `position3D` 会因 billboard 旋转导致命中点漂移,把"按住不动"误判为拖动。
5. **`AttachmentPanel` 不能挂 `CollisionComponent`** —— 挂上后整个面板不再渲染。
6. **子实体的 `enabled` 是独立的** —— 改父节点不会自动带上子节点。只关根实体会出现"光团没了、名字还飘在空中"。
7. **`WindowContainer` 的「关闭」和「最小化」是两种行为** —— 关闭会销毁 Compose 组合(走 `onDispose`),最小化只是离场。而且**两个可见性 API(`isOnstage` / `isSighted`)检测不到最小化**。
8. **`windowConstraints` 的 `minHeight` 不生效** —— 实测画布高度恒为 560dp,改 300/420/520/700 都一样。宽度生效。

### 空间重建(网格)

9. **`MeshTrackingManager.anchorUpdates()` 是增量流,没有全量重发** —— 必须先 `collect` 再 `start()`,最后 `loadAllAnchors()` 补快照。顺序错了会出现"房间只扫出来一半"。
10. **真实房间会被切成几十到上百个 anchor** —— 每个 mesh 是独立 `ModelEntity` = 独立 draw call。全画会掉帧,必须做渲染上限(本项目取 40);但**数据要全部记录**,否则保存的房间是残缺的。
11. **网格渲染在非主线程做** —— 解析 JSON、展开顶点、创建 `MeshResource` 都要放 IO 线程,主线程做会 ANR。
12. **`EulerAngles` 的字段是 `pitch`/`yaw`/`roll`** —— 不是 x/y/z。

### 空间重建进阶 / 权限 / 云端同步(12/13 下午 – 12/17)

> ⚠️ 2026-12-17:空间记录功能已关闭(见 `SpatialRecordPolicy`),以下 13–16 条为**保留记录**,供重新开放时参考。

13. 🔴 **扫描前必须运行时申请 `SPATIAL_DATA`** —— 只在 Manifest 声明不够,用户点「记录空间」时才弹窗申请;拒绝则扫描静默失败(0 网格)。真机实测拿到 `state=RUNNING`,一轮扫到 61 个 anchor。
14. **扫描态与模型态要分开** —— 贴墙网格会与真实墙面重合,用户看起来像"还在扫描";保存后立即 `stopTrackingKeepEntities()` + `rebuildAsFloatingModel()` 清掉贴墙网格,重建为悬浮模型。同时**必须真正调 `MeshTrackingManager.stop()`**,否则保存后 tracking 仍在后台跑。
15. **PBR 材质参数** —— `PhysicallyBasedMaterial` + `computeNormals()` 平滑法线 + 单面渲染 `BACK` + baseColor 暖灰 `0.62` + 缩放到 2.6m;之前 1.6m 会糊成白盒子。悬浮模型按距扫描原点 4m 过滤、上限 40 个网格。
16. **3D 模型手势** —— `detectSpatialTransformGesture` 的目标必须收窄到包含 `room_model_handle` 碰撞盒的网格实体(`SpatialMeshManager.isMeshEntity(it)`),根节点必须挂 `TransformComponent`;否则手势条件恒不成立或抢走点击事件。
17. **云端同步失败不能清空地图** —— WiFi 间歇超时时 `/api/nearby` 请求失败回调 `null`(区别于"成功但空列表"),调用方保留现有地图光团;成功才按云端全量重建。
18. **删除要防"复活"** —— 删除后 `unshareMemory` 失败要重试;60 秒内 `recentlyDeletedIds` 跳过同步;同步失败分支也立即从本地移除已删光团。
19. **退出登录顺序** —— 先清内存登录态 `AuthState.currentUser.value = null`,再 `AuthControl.logout()`,否则确认页按钮仍显示「进入空间」。
20. **相册选图 scoped storage** —— `MediaStore.Images.Media.DATA` 在 Android 10+ 对非本应用图片返回 null;必须 `openInputStream` 拷到应用缓存再用绝对路径加载。

### 资源加载

21. **`TextureResource.load` 会自动加 `asset://` 前缀** —— 不要手动加,否则变成 `asset://asset://...` 报 `NO_ENTRY`。而 `AudioResource.load` 的 URL **需要**手动加。
22. **视频数据源必须用 `AssetFileDescriptor`** —— `CypressMediaPlayer.setDataSource(String)` 不支持 `asset://`,会返回 `ERROR_IO`。
23. **视频必须 `prepareAsync()`** —— 同步 `prepare()` 会得到 `state 0 is invalid`。
24. **`VideoMaterial` 需反射创建** —— 构造器在字节码中 public,但 Kotlin metadata 标记为 internal;且需 `toGlobal()`,否则报 "closed VideoMaterial"。
25. **大图必须压缩** —— 13.7MB 原图会在主线程解码导致卡死,应压到 ~1024px / ~180KB。

### Compose

26. 🔴 **`IllegalStateException: Unsupported concurrent change during composition`** —— 本项目为此崩过两次。**在组合期间(尤其 `SpatialView` 的 content/attachments 块里)修改 `mutableStateListOf` 或场景结构,会直接抛异常。** 必须用 `Handler.post` 推迟到组合之外。
27. **崩溃后所有点击都没反应** —— 进程死掉后看起来完全像"按钮点不动"。排查时**先查 `pidof` 和 `FATAL EXCEPTION`**,不要先看 UI 代码。
28. **主循环与 GLB 加载要 try/catch** —— 每帧循环里任一 ECS 异常会终止整个协程(动画/控制条同步/开场 tick 全停且无日志);单帧异常只记日志、下一帧继续。

### 其他

29. **浅色磨砂底上的文字必须用深色** —— `backgroundMaterial` 的乳白底(明度 ~92%)上放白字几乎看不见。这个坑在本项目踩了 7 次,统一用 `#1F2A33`。
30. **`adb install -r` 签名不一致时会失败** —— 但错误信息很像普通警告,容易忽略。换签名后必须**先 uninstall**。
31. ⚠️ **`pico-cli` 必须 dot-source `pico-env.ps1`** —— 直接用 `npm-global` 里的 shim 会拉到带 Low 完整性标签的 node,子进程写 `%TEMP%` 被拒,模拟器起不来。若 PowerShell 禁止运行脚本,先执行 `Set-ExecutionPolicy -Scope Process Bypass -Force`。

---

## 素材说明

原型阶段的照片、音频、视频、3D 模型为演示素材。真实"记录生活"由用户在空间里创建光团并添加内容 —— 目前的素材选择器支持在预置素材间循环切换,接入系统文件选择器后可支持任意照片。

---

## 关于本项目

参加 **PICO Space Program 2026**(PICO Spatial 赛道)。

团队:**浮游城开发组**

作品围绕"记录美好生活、分享体验"—— 把空间变成一本可以走进去的生活日记。照片和视频记录了画面,却丢掉了**地点、氛围和当时的情绪**;「留光」想做的,是把美好瞬间留在它真实发生的地方。

---

## 已知限制(如实说明)

| 限制 | 原因 |
|---|---|
| 光团位置是"相对坐标" | 尚未接入 PICO Spatial Anchor,目前按相对距离匹配,不是真实世界坐标 |
| 云端走明文 HTTP | 境内服务器 + 域名无法及时 ICP 备案(赛期取舍,见上) |
| 窗口高度固定 560dp | SDK 6.3.4 的 `WindowContainer` 行为(已实测确认) |
| 素材选择器只切换预置素材 | 系统文件选择器已接入照片,音频/视频/3D 仍在预置素材间切换 |
| 空间记录功能暂停开放(2026-12-17) | 房间扫描/重建需要原始传感器流或官方重建服务;入口显示「敬请期待」,不申请 `SPATIAL_DATA`,扫描/保存/回放接口短路 | 接入官方重建服务或传感器流后把 `SpatialRecordPolicy.ENABLED` 改回 `true` 重新开放 |
| 房间模型手势操纵(已随功能暂停) | 代码保留 `detectSpatialTransformGesture`(目标收窄到房间模型碰撞盒),支持平移/旋转/缩放;12/13 下午新增后未经真机复测 | 重新开放后真机复测并按手感调灵敏度 |
