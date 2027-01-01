# AGENTS.md

## 项目概览

锐音（Reel Audio）是一款 Android 音频播放器，应用包名为 `com.ron.reelaudio`，界面文案为中文，应用名称为“锐音”。

主要功能：

- 播放本地音频、自定义网络音频（URL）、网络电台以及 NAS（WebDAV）音频。
- 通过 radio-browser.info 公共服务按国家/地区一键导入电台，并按省份/州归类。
- 按名称、国家、语言、标签组合搜索电台，查看热门电台，多选收藏/加入分类/分享。
- 收藏、分类管理、多选导出 EXTINF、有效性检查与无效项清理。
- Media3 / ExoPlayer 后台播放（`PlaybackService` + `MediaSession`），支持顺序与随机播放次序。
- NAS 配置管理，密码使用 Android Keystore 加密（`CredentialCipher`），音频缓存到应用私有目录。
- 设置页：应用版本、反馈邮箱、播放次序、NAS 管理、用户协议与隐私声明。

## 技术栈

- Kotlin，Android Views + ViewBinding（`buildFeatures.viewBinding = true`），无 Compose。
- AndroidX AppCompat / Material / RecyclerView / Lifecycle（ViewModel + LiveData）。
- Media3 ExoPlayer、Media3 Session、Media3 HLS。
- 本地持久化使用 `StationDatabaseHelper`（SQLite）与 `AppPreferences`（SharedPreferences）。
- 自研 `WebDavClient` / `WebDavXmlParser`。
- 网络接口：`RadioBrowserApi`（radio-browser.info）。
- `minSdk = 28`，`compileSdk = 37`，JDK 11。

## 目录结构

```
app/src/main/java/com/ron/reelaudio/
├── MainActivity.kt      # 底部导航（收藏/分类/频道/频道探索/设置）
├── ReelAudioApp.kt      # Application 与 AppGraph 依赖容器
├── data/
│   ├── cache/           # NAS 音频缓存
│   ├── db/              # SQLite 电台持久化
│   ├── importer/        # 本地/音频源导入
│   ├── metadata/        # 音频元数据提取
│   ├── prefs/           # 偏好设置、NAS 配置、凭据加密
│   ├── remote/          # radio-browser API、频道导入与分类解析
│   ├── repository/      # StationRepository
│   └── webdav/          # WebDAV 客户端与 XML 解析
├── domain/
│   ├── check/           # 音频链接有效性检查
│   ├── model/           # 数据模型
│   └── playback/        # PlaybackEngine（播放器与播放队列）
├── playback/            # PlaybackService（后台播放服务）
├── ui/
│   ├── adapter/         # 列表适配器
│   ├── agreement/       # 用户协议与隐私声明
│   ├── channels/        # 频道页
│   ├── common/          # 通用控件与工具（Chip、WaveformView 等）
│   ├── detail/          # 正在播放详情页
│   ├── favorites/       # 收藏页
│   ├── local/           # 本地/网络/NAS 音频分类页
│   ├── nas/             # NAS 管理相关对话框与适配器
│   ├── search/          # 频道探索与搜索结果
│   └── settings/        # 设置页
└── util/                # URL、EXTINF、省份、日志等工具
```

## 依赖与注入

- 全局依赖统一在 `AppGraph`（`ReelAudioApp.kt`）中初始化，通过 `AppGraph.xxx` 访问；新增全局服务应在此注册。
- 播放状态由 `PlaybackEngine.getInstance().state`（LiveData）统一暴露，UI 通过 `observe` 监听。
- ViewModel 使用 `SimpleViewModelFactory` 或默认构造创建，业务逻辑尽量放在 ViewModel/Repository，避免在 View 中直接访问数据库或网络。

## 资源与文案

- 所有面向用户的文案放在 `app/src/main/res/values/strings.xml`，代码中通过 `R.string.xxx` 引用，不要硬编码中文。
- 支持深色模式：颜色与主题分别在 `values/colors.xml`、`values/themes.xml` 与 `values-night/` 中维护。
- 页面布局使用 `snake_case` 命名（`fragment_*.xml`、`activity_*.xml`、`item_*.xml`、`dialog_*.xml`），ID 使用 `camelCase`。
- 适配器、对话框、Fragment 命名遵循现有 `*Adapter`、`*Dialogs`、`*Fragment` 约定。

## 版本与构建

- 版本号定义在 `app/build.gradle.kts` 的 `defaultConfig`：`versionCode = 1`、`versionName = "1.0"`。设置页显示的版本号通过 PackageManager 读取 `versionName`，只需修改此处。
- 构建调试包：`.\gradlew.bat assembleDebug`，输出位于 `app/build/outputs/apk/debug/`。
- 运行单元测试：`.\gradlew.bat testDebugUnitTest`。已有测试覆盖 `RadioBrowserApi`、`ChannelCategoryResolver`、`ExtinfUtil`、`ProvinceUtil`，修改相关逻辑时请同步更新或新增测试。
- 签名配置通过 `local.properties` 中的 `CERTIFICATE_STORE_FILE`、`CERTIFICATE_STORE_PASSWORD`、`CERTIFICATE_KEY_ALIAS`、`CERTIFICATE_KEY_PASSWORD` 提供，均为本地配置，禁止提交 `local.properties` 或证书文件。
- 网络电台数据依赖 radio-browser.info；网络相关改动需考虑超时、离线与错误场景。

## 文档与截图

- `README.md` 为英文文档，`README.zh-CN.md` 为中文文档，两者内容与截图需保持同步，并在顶部互相提供语言切换链接。
- 关键界面截图存放在 `docs/ui/`，README 中通过相对路径引用；界面发生明显变化时应重新截图并替换同名文件。
- 在 Windows PowerShell 中保存 adb 截图时不要使用 `>` 重定向（会被转码为 UTF-16 导致 PNG 损坏），应使用 `adb shell screencap -p /sdcard/s.png` 后 `adb pull` 到本地。
- 更新功能或界面时，同步检查中英文 README 的功能说明是否需要调整。

## 提交规范

提交修改时，commit message 中必须列出本次修改的内容。

格式要求：

- 第一行为本次修改内容的汇总。
- 后续每个修改点单独一行，使用 `1.`、`2.` 等编号。

示例：

```text
修复搜索结果页相关交互
1. 搜索结果按播放量从高到低排序
2. 修复已收藏内容再次点击收藏图标无法取消收藏的问题
```
