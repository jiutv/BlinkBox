# BlinkBox（TVBox OSC · Kotlin + Compose 重构版）

影视聚合客户端（点播 + 直播），基于原 TVBox OSC 代码重构。
当前 UI 已整体迁移到 **Kotlin + Jetpack Compose + Material3**，并按**手机竖屏**重新适配；播放内核仍复用成熟的 `VideoView` / `PlayFragment`（通过 `AndroidView` 承载）。

- 包名：`com.github.tvbox.osc.jun`（仅 applicationId 保留，应用显示名已是 BlinkBox）
- 版本：`1.<十位>.<个位>`，每次 CI 打包自动 +1（1.0.9 → 1.1.0 → 1.1.1），由 `github.run_number` 映射
- minSdk 21 / compileSdk 33 / targetSdk 28
- APK 产物：单一 `universal` flavor（armeabi-v7a + arm64-v8a 双 ABI，含 Python 桥接），一次构建只产出一个 APK

---

## 一、当前功能

### 点播
- 首页：站点名（点击切换站点 / 长按刷新）+ 搜索入口 + 分类 Tab + 筛选 + 网格列表 + 分页加载
- 详情页：影片信息、线路切换、剧集选择、快速搜索、预览播放、全屏播放
- 搜索：普通搜索 + 聚合搜索（FastSearch）、搜索词历史、多站勾选
- 收藏 / 观看历史：网格展示、删除模式、清空、跳转详情
- 播放：Exo / IJK / 系统播放器、线路自动切换、字幕、弹幕、倍速、投屏（DLNA）

### 直播
- 频道分组 / 频道列表 / 频道搜索、数字键换台
- EPG 节目单（日期切换、回看、节目信息条）
- 时移（左右键唤出进度条，±10s）
- 直播源密码组、多源切换、分辨率与网速状态、换台快照

### 配置与系统
- **配置管理**（设置 → 配置管理）：点播 / 直播两个标签，历史列表支持启用（互斥单选）、复制、删除、新增；点播支持从本地文件导入
- 崩溃定位页：全局捕获未处理异常，写出 `crash/crash-*.log`，并在独立进程展示异常类型、消息、崩溃位置、设备信息与完整堆栈（可复制 / 重启 / 退出；下次启动会补显上次崩溃）
- 手机竖屏：全部 Activity `screenOrientation="portrait"`，AutoSize 设计尺寸 600 × 1066
- Web 配置服务：应用内 HTTP 服务（`api.html` / `push.html`）仍保留，可浏览器远程配置与推送

---

## 二、技术栈

| 分类 | 使用 |
| --- | --- |
| 语言 | Kotlin（新代码全部）、Java（存量待迁移） |
| UI | Jetpack Compose + Material3（`compose-bom 2023.06.01`，Kotlin 1.8.x，编译器扩展 1.4.8） |
| 播放 | Doikki VideoView（Exo / IJK / 系统）、`PlayFragment` + `VodController` / `LiveController` |
| 网络 | OkGo / OkHttp、DoH（dnsoverhttps） |
| 数据 | Hawk（键值）、Room（历史 / 收藏） |
| 爬虫 | catvod Spider（jar / js / python 三种模式） |
| 适配 | AndroidAutoSize（设计尺寸 600 × 1066，竖屏） |
| 构建 | Gradle + AGP，GitHub Actions 自动打包发布 |

### 本地构建

```bash
# 需要本地 Android SDK（platforms;android-33、build-tools;30.0.3）
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

./gradlew assembleUniversalDebug   # 调试包（armv7 + arm64）
./gradlew assembleRelease          # 单 universal 包（armv7 + arm64 + Python 桥接）
```

Release 签名可通过 `-PRELEASE_STORE_FILE/-PRELEASE_STORE_PASSWORD/-PRELEASE_KEY_ALIAS/-PRELEASE_KEY_PASSWORD` 传入。

### CI 与发布

- 触发：推送到 `main`（`**.md`、`LICENSE` 变更不触发）、PR、手动 `workflow_dispatch`
- 流程：安装 SDK → `assembleRelease -PbuildNumber=<run_number>`（失败自动重试 3 次）→ 收集 APK → 上传 artifact → 发布 Release
- 版本号：`1.${run_number/10}.${run_number%10}`，即每次打包 +1，`1.0.9 → 1.1.0`；`versionCode = 1000 + run_number`
- 产物命名：`BlinkBox_universal_v1.<十位>.<个位>.apk`（Release tag 同名）
- Release 说明自动写入最近 10 条提交

---

## 三、目录结构（关键路径）

```
app/src/main/java/com/github/tvbox/osc/
├── base/                 BaseActivity、BaseLazyFragment、ComposeActivity(Kt)、App
├── ui/
│   ├── activity/         13 个页面，全部 Kotlin + Compose
│   ├── component/        HomeContent、GridPage、VodGridCard（Compose 公共组件）
│   ├── fragment/         PlayFragment.kt（播放核心，View 体系）
│   ├── dialog/           19 个 Java 弹窗（待迁移）
│   ├── adapter/          9 个 Java 列表适配器（待迁移）
│   ├── tv/               二维码生成 + 3 个自定义 View（待迁移）
│   └── theme/            Compose 主题
├── player/               播放器封装、Controller、弹幕、渲染（Java）
├── bean/                 数据模型（Java）
├── cache/ data/          Hawk / Room 数据层（Java）
├── server/               Web 配置与推送服务（Java）
├── subtitle/             字幕解析与渲染（Java）
├── dlna/                 投屏（Java）
├── util/                 工具类（Java）
├── viewmodel/            SourceViewModel / SubtitleViewModel（Java）
└── com/github/catvod/    内嵌爬虫引擎（Java，第三方）
```

---

## 四、Kotlin / Compose 迁移进度

### 已完成（Kotlin，51 个文件）

**页面（13 个，全部 Compose）**
`HomeActivity`、`DetailActivity`、`SearchActivity`、`FastSearchActivity`、`HistoryActivity`、`CollectActivity`、`LocalFileActivity`、`PushActivity`、`TransferActivity`、`SettingActivity`、`ConfigManagerActivity`、`LivePlayActivity`、`CrashActivity`

**基础与组件（7 个）**
`ComposeActivity`、`HomeContent`、`GridPage`、`VodGridCard`、`PlayFragment`（仅语言迁移，仍为 View）、`CrashHandler`、`Theme`

**弹窗 / 适配器 / 自定义控件（31 个）**
- 弹窗 19：`BaseDialog`、`AboutDialog`、`BackupDialog`、`CastDeviceDialog`、`ConfirmClearDialog`、`DanmuApiDialog`、`DanmuSettingDialog`、`DescDialog`、`EpisodeDialog`、`LivePasswordDialog`、`QuickSearchDialog`、`RemoteDialog`、`SearchCheckboxDialog`、`SearchDanmuDialog`、`SearchSubtitleDialog`、`SelectDialog`、`SubtitleDialog`、`TipDialog`、`XWalkInitDialog`
- 适配器 9：`BackupAdapter`、`ButtonAdapter`、`CheckboxSearchAdapter`、`ParseAdapter`、`QuickSearchAdapter`、`SearchDanmuAdapter`、`SearchSubtitleAdapter`、`SearchWordAdapter`、`SelectDialogAdapter`
- 自定义控件 3：`QRCodeGen`、`AudioWaveView`、`MarqueeTextView`（无引用的 `SearchKeyboard` 已删除）

### 剩余 Java：**114 个（main）+ 6 个（flavor）**

| 模块 | 数量 | 说明 | 优先级 | 进度 |
| --- | --- | --- | --- | --- |
| `com/`（catvod、p2p 等） | 29 | 内嵌爬虫引擎、JS/RSA、P2P | P3 | - |
| `subtitle/` | 22 | 字幕解析/渲染引擎 | P2 | - |
| `player/` | 19 | 播放器、Controller、弹幕、渲染、第三方播放器 | P2 | - |
| `server/` | 8 | Web 配置/推送服务 | P2 | **7/8**（剩 RemoteServer NanoHTTPD 继承层） |
| `cache/` | 8 | Room 实体、DAO、缓存管理 | P1 | ✅ |
| `dlna/` | 7 | 投屏 | P2 | - |
| `receiver/` | 3 | 广播接收 | P2 | ✅ |
| `glide/` | 3 | 图片加载扩展 | P2 | ✅ |
| `base/` | 3 | `App`、`BaseActivity`、`BaseLazyFragment` | P1 | ✅ |
| `viewmodel/` | 2 | 点播/字幕 ViewModel | P1 | ✅ |
| `picasso/` | 2 | 图片加载扩展 | P2 | ✅ |
| `data/` | 2 | 数据库与数据管理 | P1 | ✅ |
| `callback/` | 2 | LoadSir 回调 | P1 | ✅ |
| `bean/` | 2 | `AbsJson`、`AbsSortJson` 转换器 | P1 | ✅ |
| `api/` | 2 | `ApiConfig`、`DanmakuApi` | P1 | ✅ |
| flavor `python` | 6 | Chaquopy 桥接（`src/python/java`） | P2 | - |

**已迁移：25 + server(7) = 32 / 120；P2 完成约 44%**

### 建议迁移顺序

1. ~~**P0 — UI 层（32）**：弹窗 / 适配器 / 自定义控件~~ ✅ 已完成。
2. ~~**P1 — 基础层（88）**：`bean` → `event` → `base` → `cache`/`data` → `callback`/`api`/`viewmodel` → `util`~~ ✅ 已完成（`util` 已零 Java）。
3. **P2 — 播放与服务（73）**：`player` → `server` → `dlna` → `receiver` → `glide`/`picasso` → `subtitle` → flavor 桥接（6）。
4. **P3 — 内嵌第三方（29）**：`com.catvod.*`、`okhttp3.dnsoverhttps`、`com.p2p`。这部分与上游保持一致更安全，建议最后处理，迁移时同步上游并做完整回归。

> 迁移方式：逐文件 `Rename` 为 `.kt` → 编译修复 → 删除旧 `.java` → 推送 CI 验证。每批完成后更新本节的统计数字。

---

## 五、仓库强制约定

- **不再新增任何 `.java` 文件**；新页面、新组件、新工具类一律 Kotlin。
- 已有 Java 文件只允许"语言迁移后删除"，不允许在 Java 里继续堆新逻辑。
- 最终目标：`find app/src -name "*.java" | wc -l` 为 **0**（含内嵌第三方，按 P3 逐步处理）。
- 迁移完成的判定：CI universal flavor 编译通过 + 相关页面真机回归无崩溃。

### Compose / Kotlin 注意事项（踩过的坑）

- `LazyRow` / `LazyColumn` / `LazyVerticalGrid` 内用成员函数 `item{}` / `items(count = n){}`，不要同时 import `lazy.items` 与 `lazy.grid.items`（同名冲突）。
- Material3 `1.1.1` 下 `TextFieldDefaults.textFieldColors(...)` 需要 `@OptIn(ExperimentalMaterial3Api::class)`。
- `Hawk.get(key, ArrayList())` 必须写 `ArrayList<String>()`，否则类型推断失败。
- `SubtitleHelper.getTextSize()` 返回 `Int`，乘小数要 `(x * 0.6f).toInt()`。
- 后台线程更新 Compose `mutableStateOf` 必须 `runOnUiThread`。
- Java 静态方法供 Java 调用时需要 `@JvmStatic`。
- 全屏切换等会重建 View 的场景，保持 `AndroidView` 调用点不变，用 `state` 驱动 `modifier`，避免播放器被重建。

---

## 六、待改进 / 已知不足（TODO）

### 功能与交互
- [ ] 首页暂无「添加站点」入口；如需，可加「+」跳转配置管理页。
- [ ] 配置管理中切换直播源只更新本地配置，**不会即时影响正在播放的直播页**（需退出重进）；可给直播页加 `TYPE_LIVE_API_URL_CHANGE` 监听。
- [ ] 删除最后一条点播源后会清空 `API_URL`，首页呈空源状态（按"不内置默认源"设计，但体验需确认）。
- [ ] 配置管理删除当前项会自动切到第一条并热重载，重载期间有约 1.5s 空窗。
- [ ] 直播页的遥控/焦点导航是 Compose 自实现，和旧 RecyclerView 焦点顺序不完全一致，需真机回归。
- [ ] 时移条由 `SeekBar` 改为 `Slider`，左右键唤出后需再按 ±10s，操作手感需验证。
- [ ] EPG 节目单从"频道面板右栏"改为独立浮层，平板/大屏下的空间利用需再调整。
- [ ] 已移除应用内「扫码配置」入口（Web 配置页仍可通过地址访问）；是否需要在配置管理里补一个入口待定。
- [ ] 直播源不再支持"从本地文件选择"（按需求直播弹窗仅地址输入）。

### 适配与视觉
- [ ] 竖屏按 600 × 1066 适配，TV 横屏 / 平板布局尚未单独回归。
- [x] UI 层（弹窗 / 适配器 / 自定义控件）已全部迁移 Kotlin，`ui/` 目录零 Java。
- [ ] 弹窗虽然已是 Kotlin，但仍使用 XML 布局 + AutoSize `vs_*` 尺寸，与 Compose 字号体系混用，视觉一致性待统一。
- [ ] 首页顶栏移除日期后，长期未回归"超长站点名 + 窄屏"的截断表现。

### 工程与质量
- [ ] 无单元测试 / UI 测试；CI 只做 `assembleRelease` 编译验证，无 lint、无静态检查。
- [ ] 崩溃日志仅写本地文件（内部存储 + 外部目录），无上报；独立 `:crash` 进程仅负责展示。
- [ ] 依赖版本较旧（compileSdk 33、targetSdk 28、AGP/Gradle、Material3 1.1.1），升级需要兼容性验证。
- [ ] 尚有 38 个 layout XML，多数服务于未迁移的 Java 弹窗/播放器，迁移后需逐批清理死资源。
- [ ] `PlayFragment` 只完成语言迁移，播放器 UI（`VodController` / `LiveController`）、字幕、弹幕仍为 Java View 体系。
- [ ] `DetailActivity` 内嵌 `PlayFragment` 通过 `FrameLayout` + `AndroidView` 承载，返回栈/全屏状态需持续回归。
- [ ] Python 桥接的 6 个 Chaquopy Java 文件迁移需确认 Kotlin 与 Chaquopy 注解/反射的兼容性。

---

## 七、配置文件示例（JSON 接口）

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

## 八、致谢

- [TVBox OSC](https://github.com/o0HalfLife0o/TVBoxOSC)：项目基础
- [catvod](https://github.com/catvod)：Spider 爬虫接口
- Doikki VideoPlayer、OkGo、Hawk、LoadSir、AndroidAutoSize 等开源库
