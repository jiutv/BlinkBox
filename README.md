# BlinkBox（TVBox OSC · Kotlin + Compose 重构版）

影视聚合客户端（点播 + 直播），基于原 TVBox OSC 代码重构。

- UI 已整体迁移到 **Kotlin + Jetpack Compose + Material3**，按**手机竖屏**重新适配
- 界面采用**液态玻璃 / 乳白玻璃**设计体系，支持浅色（晨光奶白）与深色（深海夜色）双主题，并支持品牌色、自定义色值、壁纸与动效
- 播放内核沿用成熟的 Doikki `VideoView` + `PlayFragment`，控制层已改为 **Compose 覆盖层**（`PlayerOverlay`），纯音频源自动进入**音乐播放页**
- 包名 `com.github.tvbox.osc.jun`（仅 `applicationId` 保留旧名，应用显示名为 BlinkBox）
- minSdk 21 / compileSdk 33 / targetSdk 28
- APK 产物：单一 `universal` flavor（armeabi-v7a + arm64-v8a + Python 桥接），一次构建只出一个包

### 版本号规则

由 CI 的 `github.run_number` 推导，每次打包自增：

```
major = 1 + run_number / 100
minor = (run_number / 10) % 10
patch = run_number % 10
versionCode = 1000 + run_number
```

产物命名 `BlinkBox_universal_v<major>.<minor>.<patch>.apk`，Release tag 同名。

---

## 一、当前功能

### 点播
- 首页：站点名（点击切换 / 长按刷新）+ 搜索入口 + 分类 Tab + 筛选 + 网格列表 + 分页；轮播与背景随封面主色渐变
- 详情页：影片信息、线路切换、剧集选择（分页 + 正序/倒序）、快速搜索（底部上滑抽屉，可点词重搜）、内嵌预览、全屏播放；深色封面背景（高清 ARGB_8888 原图 centerCrop 铺满 + 轻压暗遮罩，不模糊），标题右侧评分星级，演员与简介点击文字展开全部，站点行右侧「收藏 | 详情 ›」，操作栏（收藏/快搜/播放器/待看）；详情抽屉内左侧封面 + 完整信息（含站点/线路/评分/年份/地区/语言/类型/导演/演员/编剧等）、显示链接与复制链接
- 搜索：普通搜索 + 聚合搜索（FastSearch）、搜索历史、多站勾选
- 收藏 / 观看历史 / 播放记录：网格展示、删除模式、清空、跳转详情
- 待看清单：详情页 / 首页长按 / 播放器「更多」可加入待看，记录页新增「待看」Tab 集中管理
- 智能剪贴板识别：首页 / 搜索页前台时自动识别剪贴板片名或链接，弹层提供一键搜索 / 打开链接，同一内容不重复提示
- 播放：Exo / IJK / 系统播放器、线路自动切换、字幕、弹幕、倍速、投屏（DLNA）
- 倍速与清晰度记忆：跨剧集 / 影片记住上次选择的倍速与清晰度，起播自动应用
- 画中画：全屏播放后可进入系统画中画小窗；关闭小窗时自动停声，音乐模式不触发画中画
- 短剧：点开短剧自动竖屏全屏播放，返回直接回到详情页；详情预览态与全屏态布局分离
- 广告过滤：内置插播 / 片头广告过滤规则与域名拦截，持续补充规则

### 直播
- 频道分组 / 频道列表 / 频道搜索、数字键换台
- EPG 节目单（日期切换、回看、节目信息条）
- 时移（左右键唤出进度条，±10s）
- 直播源密码组、多源切换、分辨率与网速状态、换台快照

### 音乐播放
- 纯音频流自动识别并进入**音乐播放页**（可在 设置 → 播放设置 → 播放器与画面 中开关）
- 液态玻璃风格竖屏界面：封面 / 标题 / 歌手 / 进度条 / 歌词，横竖屏自适应
- 控制：播放暂停、上一首 / 下一首、快退 / 快进 10s、拖动进度、播放列表抽屉
- 歌词区点击任意歌词行可直接跳转到对应时间；随机 / 循环模式切换有提示；歌单删除带二次确认
- 播放模式：顺序 / 列表循环 / 单曲循环、随机播放
- 在线歌词：按歌名 + 歌手依次匹配网易云 / QQ 音乐 / 酷狗并回退 LRCLIB，LRC 本地缓存，当前句高亮
- 我的音乐（设置 → 我的音乐 / 播放页歌单抽屉）：收藏歌曲（含完整来源元数据）、自建 / 重命名 / 删除歌单、歌单加歌与播放
- 播放队列持久化：音乐模式实时保存整条队列、当前曲目与循环模式，应用被杀后可在「我的音乐」继续播放
- 后台播放：同步系统媒体通知与锁屏控制，退到桌面后继续播放
- 音乐模式显示透明系统状态栏 / 导航栏，不进入画中画；顶部与底部按钮自动避开状态栏 / 导航栏，切歌保持音乐界面不闪黑屏加载页

### 播放器交互（Compose OSD）
- 极简纯白图标风格，控制层显示时顶栏 / 底栏一起浮现、自动隐藏
- 顶栏：返回（紧贴片名左侧，随控制层隐藏）/ 片名 / 投屏 / 画中画 / 倍速 / 设置；全屏时上方显示当前时间与电量
- 底栏：播放暂停、快退 10s、快进 10s、上一集、下一集、片头、片尾（分开设置）、选集、横竖屏切换
- 进度区：当前时间 / 总时长 + 细白线进度条，支持点击与拖动
- 手势：单击唤出控制条、双击左 1/3 快退 10s / 右 1/3 快进 10s / 中间播放暂停、
  横滑进度、左 1/4 亮度、右 1/4 音量、长按锁屏
- 锁屏：锁头与收藏 / 历史等按钮使用统一深色半透明圆形底；锁定后自动隐藏控制条
- 全屏与方向：跟随系统自动旋转、手动旋转、旋转锁定、沉浸式系统栏补偿；返回键回到详情页
- 睡眠定时关闭：播放器「更多」/ 横屏设置面板提供 15 / 30 / 45 / 60 / 90 / 120 分钟定时与「播完本集后关闭」，到点暂停并退出播放

### 界面与主题
- 液态玻璃设计体系：ThemeBackdrop 渐变光斑背景 + 乳白玻璃面板 / 胶囊 / 悬浮 Dock
- 主题：**晨光奶白**（浅色）、**深海夜色**（深色）两套，旧主题偏好自动映射
- 品牌色：多套预设 + 跟随封面取色 + 自定义色值（面板式输入，实时预览）；切换后背景光斑、卡片、高亮同步变化
- 「我的」设置页：顶部当前配置概览 + 外观主推卡 + 功能列表；设置入口：内容 / 播放 / 外观 / 网络与解析 / 数据 / 配置管理 / 关于 / 调试（连按 0 四次显示）
- 系统栏：边到边透明状态栏与导航栏，首页背景与列表延伸到系统栏下方，底部 Dock 与列表自动避让；图标颜色随主题深浅切换
- 平板 / 宽屏适配：Compose 网格按屏宽自适应列数（`adaptiveSpanCount`），首页/收藏网格最宽 1200dp 居中；AutoSize 在 `sw600dp` 设备按实际屏宽为基准，XML 弹窗与 Compose 缩放一致

### 配置与系统
- 配置管理：点播 / 直播两个标签，历史列表支持启用（互斥单选）、复制、删除、新增；点播支持本地文件导入
- 配置健康检查：一键测速全部配置 / 当前配置站点体检 / 深度体检（搜索接口 + 执行 Spider），逐条记录请求 URL、HTTP 状态、耗时与返回值；失效配置自动标灰，站点报告可查看全部原始字段、JAR/脚本校验与请求明细
- 站点请求日志与 Java 爬虫导出：单站点可一键抓取「首页 → 分类 → 详情 → 搜索」完整流程，逐条展示请求 URL / Query 参数 / 请求头 / 请求体 / 响应类型 / 响应预览与 cURL；支持复制整站日志，并按抓包结果生成可编译的 TVBox Java Spider 骨架（`RequestLogExporter`）
- 订阅自动更新：按间隔（关闭 / 6 / 12 / 24 小时）后台检查已保存配置的内容与站点变化，发现新增 / 移除源时提示「有新源」，可一键应用更新或忽略
- 崩溃定位页：全局捕获未处理异常，写出 `crash/crash-*.log`，独立 `:crash` 进程展示异常类型、消息、位置、设备信息与完整堆栈
- 手机竖屏：全部 Activity `screenOrientation="portrait"`，AutoSize 设计尺寸 600 × 1066
- Web 配置服务：应用内 HTTP 服务（`api.html` / `push.html`），可浏览器远程配置与推送

---

## 二、技术栈

| 分类 | 使用 |
| --- | --- |
| 语言 | Kotlin 1.8.22；`app` 模块已全部迁移为 Kotlin（292 个 / 0 Java），`player` / `quickjs` 内嵌第三方模块仍为 Java（66 个） |
| UI | Jetpack Compose + Material3（`compose-bom 2023.06.01`，Material3 1.1.1，编译器扩展 1.4.8） |
| 播放 | Doikki VideoView（Exo / IJK / 系统）、`PlayFragment` + `VodController` / `LiveController` + Compose `PlayerOverlay` |
| 网络 | OkGo / OkHttp、DoH（dnsoverhttps） |
| 数据 | Hawk（键值）、Room（历史 / 收藏 / 缓存） |
| 爬虫 | catvod Spider（jar / js / python 三种模式） |
| 适配 | AndroidAutoSize（手机 600 × 1066 竖屏；平板 sw600dp 按实际宽度基准）+ Compose 自适应列数 |
| 构建 | Gradle 7.5 / AGP 7.2.2、GitHub Actions 自动打包发布 |

### 本地构建

```bash
# 需要本地 Android SDK（platforms;android-33、build-tools;30.0.3）
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

./gradlew assembleUniversalDebug   # 调试包（armv7 + arm64）
./gradlew assembleRelease          # 单 universal 包（armv7 + arm64 + Python 桥接）
```

Release 签名通过 `-PRELEASE_STORE_FILE/-PRELEASE_STORE_PASSWORD/-PRELEASE_KEY_ALIAS/-PRELEASE_KEY_PASSWORD` 传入。

### CI 与发布

- 触发：推送 `main`（`**.md`、`LICENSE` 变更不触发）、PR、手动 `workflow_dispatch`
- 流程：安装 SDK → `assembleRelease -PbuildNumber=<run_number>`（失败自动重试 3 次）→ 收集 APK → 上传 artifact → 发布 Release
- Release 说明自动写入最近 10 条提交

---

## 三、目录结构（关键路径）

```
app/src/main/java/com/github/tvbox/osc/
├── base/                 ComposeActivity、App、BaseActivity、BaseLazyFragment（全 Kotlin）
├── ui/
│   ├── activity/         16 个页面，全部 Kotlin + Compose
│   ├── component/        26 个 Compose 组件（Blink* 设计体系、PlayerOverlay、MusicPlayerOverlay、HomeContent …）
│   ├── fragment/         PlayFragment.kt（播放核心，View 体系）
│   ├── dialog/ adapter/ tv/   已全部 Kotlin（17 弹窗 / 9 适配器 / 3 自定义 View）
│   └── theme/            BlinkColors / BlinkDimens / BlinkShapes / BlinkTypography、主题包
├── player/               播放器封装（全 Kotlin）；PlayerOrientation.kt（方向策略）
│   ├── controller/       BaseController / VodController / LiveController（Kotlin）
│   └── danmu/ render/ thirdparty/
├── server/               Web 配置与推送服务（全 Kotlin，7 个文件）
├── subtitle/             字幕解析与渲染（Kotlin，22）
├── dlna/                 投屏（Kotlin，7）
├── cache/ data/          Room 实体、DAO、缓存（Kotlin）
├── bean/ api/ callback/ viewmodel/  数据与回调（Kotlin）
└── com/github/catvod/    内嵌爬虫引擎（Kotlin，含 com.p2p）
```

页面清单（16）：`HomeActivity`、`DetailActivity`、`DramaActivity`、`DramaPlayActivity`、`SearchActivity`、`FastSearchActivity`、`HistoryActivity`、`CollectActivity`、`RecordActivity`、`LocalFileActivity`、`PushActivity`、`TransferActivity`、`SettingActivity`、`ConfigManagerActivity`、`LivePlayActivity`、`CrashActivity`。

---

## 四、播放层设计

### 1. 方向与全屏策略（`player/PlayerOrientation.kt`）

静态工具对象，收口所有 `requestedOrientation` 赋值，替代原先散落各处的手写代码：

| 方法 | 行为 |
| --- | --- |
| `followSystem()` | `FULL_USER`，交还系统自动旋转 |
| `enterFullscreen(activity, portraitVideo)` | 竖屏视频 `USER_PORTRAIT`，否则 `SENSOR_LANDSCAPE` |
| `exitFullscreen()` | 回到 `PORTRAIT`（应用整体竖屏） |
| `rotate()` | 手动横竖屏互换 |
| `lock()` | 锁定当前方向 |
| `isAutoRotateEnabled()` | 读 `Settings.System.ACCELEROMETER_ROTATION` |
| `hideSystemBars()` | 沉浸式（沿用旧 `hideSysBar` 的 legacy flag，避免与新 API 双写冲突） |

详情页行为：
- 进入全屏预览 → `enterFullscreen` + 2 秒后 `followSystem`（给用户下一次物理旋转留出自动接管的窗口）
- 物理横屏自动进全屏，**必须同时满足** `showPreview` 且播放器 `isPlaying`（与选集/清晰度入口保持一致，避免解析失败、缓冲中、关闭预览时切出空壳全屏）
- 转回竖屏自动退出全屏；旋转锁定期间两者都不触发
- `onConfigurationChanged` / `onWindowFocusChanged` 中补 `hideSystemBars`，规避部分 ROM 系统栏回弹
- `onSaveInstanceState` 持久化 `fullWindows` 与 `rotateLocked`，重建后恢复

### 2. Compose OSD（`ui/component/PlayerOverlay.kt`）

覆盖在 `VideoView` 之上，只调用 `VideoView` / `BaseController` 已有 API，不改播放内核。

- 控制条可见时覆盖层不消费触摸（选集/倍速/弹幕等原生按钮可用）；隐藏时接管手势
- 手势边缘 24dp 让位给系统返回/侧滑，避免误触
- 时间格式统一走 `PlayProgressStore.formatTime`，支持 `hh:mm:ss`
- 时间文字 `fontFeatureSettings = "tnum"` + 最小宽度，进位时进度条不抖动
- 横滑进度按总时长自适应：满屏 ≈ 总时长 1/4，限制 30s ~ 20min
- 预览态（详情页 16:9 小窗）不叠加 `navigationBarsPadding()`，控制条不被导航栏顶起
- 退出播放器归还窗口亮度（`BRIGHTNESS_OVERRIDE_NONE`），避免详情页残留偏暗

### 3. 状态同步：事件驱动

`BaseController` 新增回调接口，替代 200ms 轮询控制器状态：

```java
public interface OnControllerStateListener {
    void onVisibilityChanged(boolean visible);
    void onLockStateChanged(boolean locked);
}
```

覆盖层挂载时注册、销毁时解绑；另保留 1s 低频兜底（预览态切换，以及内核 `STATE_IDLE` 会直接复位锁定状态、不触发回调的情况）。

---

## 五、Kotlin 迁移进度

当前规模：**app 模块 Kotlin 292 个 / Java 0 个**（app 源集全部迁移完成）。

> 说明：仓库根目录的独立 `player/` 模块（Doikki VideoView + IJK，61 个 Java）与 `quickjs/` 模块（JS 引擎，5 个 Java）属内嵌第三方代码，**尚未迁移**，不计入 app 的迁移完成度。

### 已完成（app 模块零 Java）
- `cache/`（8）、`data/`（2）、`callback/`（2）、`bean/`（2）
- `base/`（3）：`App`、`BaseActivity`、`BaseLazyFragment`
- `viewmodel/`（2）、`api/`（2）
- `player/`（19）：播放器封装、Controller、弹幕、渲染、第三方播放器
- `server/`（1）、`dlna/`（7）
- `subtitle/`（22）：字幕解析与渲染引擎
- `com/github/catvod/`（25）与 `com/p2p`、`okhttp3/dnsoverhttps`（4）
- flavor `python`（6）：Chaquopy 桥接

### 笔记
- Java 调 Kotlin `companion` 成员：字段用 `@JvmField`、方法用 `@JvmStatic`
- Kotlin 自定义 View 使用 `@JvmOverloads` 保留 XML 构造器
- Room DAO 通过 `kotlin-kapt` 处理
- 迁移完成判定：CI universal flavor 编译通过 + 相关页面真机回归无崩溃

## 六、仓库强制约定

- **不再新增任何 `.java` 文件**；新页面、新组件、新工具类一律 Kotlin
- 已有 Java 文件只允许"语言迁移后删除"，不允许在 Java 里继续堆新逻辑
- 最终目标：`app/src` 内 `find -name "*.java" | wc -l` 为 **0**（当前已达成；独立 `player`/`quickjs` 第三方模块按后续规划处理）
- 迁移完成判定：CI universal flavor 编译通过 + 相关页面真机回归无崩溃
- 颜色 / 间距 / 圆角 / 字体一律走主题 token（`BlinkColors` / `BlinkDimens` / `BlinkShapes` / `BlinkTypography`），禁止散落硬编码
- **分支约定：仓库只保留 `main` 分支**。所有改动直接提交并推送到 `main`，不新建、不推送其他分支；AI/工具若自动创建 `trae/agent-*` 临时分支，应切回 `main` 提交。本地可通过 `git config core.hooksPath .githooks` 启用钩子强制约束（见 `.githooks/`：`post-checkout` 自动切回 main，`pre-push` 拒绝推送非 main 分支）

### 版本约束（升级前必须整体评估）

- Gradle 7.5 / AGP 7.2.2 / Kotlin 1.8.22
- Compose BOM 2023.06.01（Material3 1.1.1）
- Pager 使用**旧 API**：`rememberPagerState()` 无参 + `HorizontalPager(pageCount = n, state = state)`

### 踩过的坑

- `LazyRow` / `LazyColumn` / `LazyVerticalGrid` 内用成员函数 `item{}` / `items(count = n){}`，不要同时 import `lazy.items` 与 `lazy.grid.items`
- Material3 1.1.1 下 `TextFieldDefaults.textFieldColors(...)` 需要 `@OptIn(ExperimentalMaterial3Api::class)`
- `Hawk.get(key, ArrayList())` 必须写 `ArrayList<String>()`
- `SubtitleHelper.getTextSize()` 返回 `Int`，乘小数要 `(x * 0.6f).toInt()`
- Java 调 Kotlin `companion` 成员：字段要 `@JvmField`、方法要 `@JvmStatic`（`receiver` 迁移时踩过）
- Kotlin 里 `java.util.Map` 的 `forEach` 与 `kotlin.collections.Map` 签名不同，接口统一用 kotlin `Map`
- 十六进制颜色常量（如 `0x99000000`）在 Kotlin 会推断为 `Long`，需要 `.toInt()`
- 全屏切换等会重建 View 的场景，保持 `AndroidView` 调用点不变，用 `state` 驱动 `modifier`，避免播放器被重建
- 锁屏拦截层只能有**一个** `pointerInput`：多个叠加时后声明的会先消费事件，导致前一个 `detectTapGestures` 永远收不到事件

---

## 七、最近更新（2026-12-24）

**界面与主题**
- 全新液态玻璃 / 乳白玻璃 UI：「我的」页改为整张连续玻璃面板，新增 Morning/Liquid 渐变光斑背景与乳白悬浮 Dock
- 首页背景与列表延伸到透明状态栏 / 导航栏下方，系统导航键直接浮在内容上；底部 Dock 与列表尾部自动避让
- 主题精简为「晨光奶白（浅色）」「深海夜色（深色）」，跟随品牌色动态生成背景光斑
- 品牌色自定义色值改为面板式输入，带实时色值和胶囊应用按钮
- 设置页重做：当前配置概览、外观主推卡、功能列表、深色 / 浅色自适应系统栏
- 全 App 页面与新设计语言统一，修复旧页面背景、卡片与设置页风格不一致问题

**播放器**
- 播放器控制层改为纯白极简风格：无底色图标、细进度条 + 圆点，顶部返回键紧贴片名并随控制层显隐
- 顶栏新增投屏、画中画、当前时间与电量；底栏拆分为播放暂停 / 快退 10s / 快进 10s / 上一集 / 下一集 / 片头 / 片尾 / 选集 / 横竖屏
- 修复竖屏预览控制条居中、全屏顶栏过靠下、锁屏按钮底色不匹配等问题
- 画中画关闭后自动停声，移除重复的关闭按钮
- 新增纯音频流音乐播放页：液态玻璃风格、在线歌词、播放列表、随机 / 列表循环 / 单曲循环、后台媒体通知；设置中提供开关
- 播放设置新增「音乐播放页」开关

**功能与修复**
- 短剧自动竖屏全屏播放，返回键直接回到详情页
- 广告过滤规则补充，支持插播广告域名拦截
- 修复画中画关闭后仍有声音、全屏横屏被系统栏遮挡等问题
- 修复第三方 Spider 延迟关闭弹窗导致的 `not attached to window manager` 崩溃：崩溃处理忽略该类无害窗口脱离异常并恢复主线程消息循环；`AppManager.currentActivity()` 自动跳过已销毁页面
- 加载速度优化：
  - Spider 调用线程池拆分（列表串行、详情串行、起播独立、通用并发 4），统一复用超时执行池，组件不再每次请求新建 `SingleThreadExecutor`；`getFixUrl` 与 XML/JSON 解析移出主线程
  - 详情页：点击卡片预取详情原始响应（同站点请求去重）、3 分钟内存缓存、缓存命中直接解析；详情页图片同步预热
  - 播放器：起播请求不被列表/详情排队阻塞；不再每次起播清空 Glide 内存缓存；IJK 原生库改为使用时加载
  - 首页/分类：OkHttp 长连接池提升到 16、单域名并发 10、连接超时降到 10s；`JarLoader` 代理端口反射注入只做一次；XStream 实例按线程复用；EPG/QuickJS 懒加载，播放器缓存清理移到后台线程
  - 首页/分类/搜索接口的解析与请求构造全部移出主线程，移除启动阶段多余的 50ms 延迟
- 详情页信息补全：标题与「年份 · 地区 · 语言 · 类型」行保持原样，下方不再套卡片边框，直接以纯文字行展示站点（自动换源时额外显示原站点）、导演、演员、简介及编剧/评分/备注/集数/时长/上映/更新时间等补充字段；JSON 详情补充映射评分、编剧、上映日期、总集数、时长、分类及简介兜底字段，并修复演员与导演被头部截断省略、HTML 空白处理把文字挤成一连串的问题
- 播放器解析站点显示与选择：Compose 控制层标题下显示当前播放站点与解析站点（例如 `站点：xx · 解析：xx ▾`），点击解析信息可直接切换解析站点；横屏分栏设置/更多菜单也提供解析站点列表，切换后记忆为默认解析并立即重新解析当前地址；直连播放自动隐藏解析标识

**P0 体验补强**
- 睡眠定时关闭：播放器定时关闭（多档分钟数 + 播完本集），到点暂停并退出
- 待看清单：`WatchLaterStore` 本地存储，详情页 / 首页长按 / 播放器可加入或移出，记录页新增「待看」Tab
- 智能剪贴板识别：`ClipboardHelper` 识别片名与链接，首页 / 搜索页一键搜索或打开，记录已处理内容避免重复弹窗
- 倍速与清晰度记忆：`HawkConfig.PLAY_SPEED` / `PLAY_QUALITY` 跨剧集记忆，清晰度起播时自动重排到首选

**音乐模式补全**
- 音乐库：`MusicLibraryStore` 统一管理收藏歌曲与自建歌单（JSON 持久化，含旧版收藏迁移）
- 音乐播放页抽屉新增「队列 / 歌单 / 收藏」页签，支持收藏当前歌曲、新建歌单、加入当前歌曲、直接切换歌单 / 收藏队列
- 独立音乐播放页 `MusicPlayActivity` 与「我的音乐」管理页 `MusicActivity`（设置 → 我的音乐）
- 歌词多源兜底：网易云 → QQ 音乐 → 酷狗 → LRCLIB 依次尝试
- 播放队列持久化：`MusicQueueStore` 实时保存队列快照，杀进程后可在「我的音乐 → 继续播放」恢复

**配置健康检查与订阅自动更新**
- `ConfigHealthChecker`：独立于当前使用配置的检测流程，支持配置拉取测速、站点首页 / 搜索接口检测、JAR / JS / Python 协议校验与 Spider 深度执行，记录每次请求的 URL / 状态 / 耗时 / 字节数
- `ProbeRequestRecorder`：深度体检 / 单站点抓取时通过 OkHttp 拦截器捕获 Spider 真实请求，记录阶段（初始化 / 首页 / 分类 / 详情 / 搜索）、Query 参数、请求头、请求体、响应 Content-Type 与响应预览（`peekBody` 不消耗原响应）
- `RequestLogExporter`：把站点配置字段 + 全部请求明细整理为可复制日志文本，生成单条 cURL 与 TVBox Java Spider 骨架（`com.github.catvod.spider` 包，自动填入抓到的 URL / 请求头 / 分类 tid / 视频 id / 搜索关键词）
- `ConfigHealthChecker.traceSite`：按需对单个 Spider 站点重新执行首页 / 分类 / 详情 / 搜索抓取，避免全量深度体检耗时过长；报告详情页新增「抓取完整请求日志 / 复制日志 / 生成 Java」入口
- `ConfigHealthStore`：持久化体检摘要与站点可用状态，失效配置在列表自动标灰
- `ConfigUpdateManager`：定时检查订阅配置的内容哈希与站点列表，提示「有新源」并支持应用更新（写入缓存后热重载）或忽略
- 配置管理页新增「测速全部 / 当前体检 / 检查更新」工具栏、自动检查间隔切换与完整体检报告浮层（站点的全部字段、请求明细、Spider 各阶段返回预览）

**工程**
- app 模块已 100% Kotlin（292 个 / Java 0）；`player`、`quickjs` 两个内嵌第三方模块仍为 Java（66 个），为后续迁移目标

---

## 八、待改进 / 已知不足

### 功能与交互
- [ ] 首页暂无「添加站点」入口；如需可跳转配置管理页
- [ ] 配置管理切换直播源只更新本地配置，不即时影响正在播放的直播页（需退出重进）
- [ ] 删除最后一条点播源会清空 `API_URL`，首页呈空源状态（按"不内置默认源"设计）
- [ ] 配置管理删除当前项会自动切到第一条并热加载，重载期间约 1.5s 空窗
- [ ] 直播页遥控/焦点导航为 Compose 自实现，与旧 RecyclerView 焦点顺序不完全一致
- [ ] 时移条由 `SeekBar` 改为 `Slider`，左右键唤出后需再按 ±10s
- [ ] EPG 节目单改为独立浮层，平板/大屏空间利用待调
- [ ] 已移除应用内「扫码配置」入口（Web 配置页仍可访问）
- [ ] 首页全出血透明系统栏适配目前仅首页启用，设置等二级页仍保留安全区，背景衔接可继续统一
- [ ] 去广告依赖本地规则与域名拦截，加密 / 动态拼接的插播广告仍可能漏过
- [ ] 短剧接口调试页仅开发自检用，尚未整理成通用诊断工具
- [ ] Spider 深度体检已能通过统一 OkHttp 拦截器捕获脚本发起的请求与参数，但使用非统一网络库（自行 new OkHttpClient / 原生 HttpURLConnection）或异步线程发起的请求仍无法捕获；生成的 Java 骨架需按目标站点响应结构补齐解析与播放线路逻辑

### 音乐播放
- [x] 歌词多源兜底：网易云 → QQ 音乐 → 酷狗 → LRCLIB（`LyricsRepository`）
- [x] 收藏歌曲与自建歌单：播放页抽屉可收藏 / 加入歌单，设置 → 我的音乐可管理歌单与播放
- [x] 播放队列持久化：`MusicQueueStore` 保存队列快照，杀进程后可在「我的音乐」继续播放
- [ ] 音乐播放页仅对纯音频流自动进入，普通视频源暂不支持手动切换到音乐模式
- [ ] 新版独立音乐播放页 `MusicPlayActivity` 的真机 UI 与耳机线控需继续回归

### 播放层
- [ ] 竖屏全屏按 fit 缩放，19.5:9 屏幕上下有少量黑边（可选裁剪铺满，需评估字幕/弹幕对齐）
- [ ] 返回键仍是 `onBackPressed()` 重写，未迁移 `OnBackPressedDispatcher`（targetSdk 28，暂无用户可见影响）
- [ ] 播放内核仍在 Fragment 内，未抽成 Service + MediaController
- [ ] 播放器界面仍基于 View 体系（已全部为 Kotlin），未 Compose 化
- [ ] 画中画依赖系统 Android 8+，部分 ROM 对后台小窗与关闭回调存在差异，需更多机型回归
- [ ] 音乐模式对第三方系统媒体控制（耳机线控 / 车机蓝牙等）兼容尚未完整验证

### 适配与视觉
- [ ] **平板 / 宽屏适配（首轮已完成）**：Compose 网格按宽度自适应列数（`Theme.kt` 的 `adaptiveSpanCount`：手机保持原列数，≥600dp 后每多 320dp 加一列、上限 8 列，已接入首页 / 搜索 / 聚合搜索 / 短剧 / 设置 / 记录页）；首页与收藏网格限制最大宽度 `MaxGridWidth = 1200dp` 并居中；`BaseActivity.getSizeInDp()` 在 `smallestScreenWidthDp >= 600` 时以实际屏宽为 AutoSize 基准，避免 XML 视图/弹窗被整体等比放大。**仍需 TV 横屏 / 平板真机回归，以及详情页、配置管理等其他页面的宽屏视觉打磨**
- [ ] 弹窗虽已 Kotlin，但仍用 XML 布局 + AutoSize `vs_*` 尺寸，与 Compose 字号体系混用（已通过上条 AutoSize 平板基准放宽对齐，彻底统一需迁移为 Compose 弹窗，属于较大改造）
- [ ] 尚有 36 个 layout XML（已清理 4 个死 layout：`item_keyboard`、`layout_keyborad`、`dialog_desc`、`dialog_remote` 及 2 个无用弹窗类 `DescDialog`/`RemoteDialog`），多数服务于播放器/字幕/自定义 View，可继续逐批清理死资源
- [ ] 深色主题对比度：已提升 `BlinkColors` / `MediaColors` 的深色 `Stroke`、`Divider`、`TextTertiary` 对比度；**XML 弹窗仍使用固定浅色调色板**（`colors.xml` 的 `dialog_*`），深色主题下弹窗保持浅色，待后续做主题化改造

### 工程与质量
- [ ] 无单元测试 / UI 测试；CI 只做 `assembleRelease` 编译验证，无 lint、无静态检查
- [ ] 崩溃日志仅写本地文件，无上报
- [ ] 依赖版本较旧（compileSdk 33、targetSdk 28、AGP/Gradle、Material3 1.1.1），升级需兼容性验证
- [ ] Python 桥接已迁移为 Kotlin，仍需真机验证 Chaquopy 与反射调用兼容性

---

## 九、配置文件示例（JSON 接口）

```jsonc
// searchable: 搜索开关      0:关闭 1:启用
// filterable: 首页可选      0:否   1:是
// playerType: 播放器类型    0:系统 1:IJK 2:EXO
// 采集接口类型              0:xml 1:json 3:jar 4:remote
// parses 解析类型           0:嗅探(自带播放器) 1:解析(返回直链)
// 直播参数                  ua:自定义UA epg:节目网址 logo:台标网址
{
  "spider": "./your.jar",
  "wallpaper": "./api/img",
  "sites": [],
  "parses": [],
  "hosts": [
    "cache.ott.ystenlive.itv.cmvideo.cn=base-v4-free-mghy.e.cdn.chinamobile.com",
    "cache.ott.bestlive.itv.cmvideo.cn=ip"
  ],
  "lives": [],
  "rules": [],
  "doh": [
    { "name": "腾讯", "url": "https://doh.pub/dns-query" },
    { "name": "阿里", "url": "https://dns.alidns.com/dns-query" },
    { "name": "360",  "url": "https://doh.360.cn/dns-query" }
  ]
}
```

---

## 十、致谢

- [TVBox OSC](https://github.com/o0HalfLife0o/TVBoxOSC)：项目基础
- [catvod](https://github.com/catvod)：Spider 爬虫接口
- Doikki VideoPlayer、OkGo、Hawk、LoadSir、AndroidAutoSize 等开源库
