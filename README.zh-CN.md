# 锐音 (Reel Audio)

[English](README.md) | 简体中文

锐音是一款 Android 音频播放器，支持播放本地音频、自定义网络音频流、网络电台，以及通过 NAS 存储的音频。应用将轻量的本地音频库与来自 [radio-browser.info](https://www.radio-browser.info/) 的内置电台目录相结合，可在一个应用中完成音频的管理、发现与播放。

## 功能特性

### 播放
- 基于 Media3 / ExoPlayer 的后台播放，提供媒体通知与锁屏控制。
- 支持 MP3、AAC、HLS 流以及其他 ExoPlayer 支持的格式。
- 播放 / 暂停、上一首 / 下一首、进度拖动，以及正在播放页面的实时波形显示。
- 支持顺序与随机两种播放次序。
- 展示电台元数据，如国家/地区、编码、码率、格式、专辑与直播状态。
- 对离线或不可用的电台提供完善的错误处理。

### 电台频道
- 一键导入某个国家/地区的全部电台，并按省份/州自动归类。
- 按分类浏览频道，并可直接在列表中播放任意电台。
- 收藏电台，便于快速访问。
- 多选模式，可批量收藏、加入分类或分享频道。
- 将当前频道列表导出为 EXTINF 文本到剪贴板，或分享到其他应用。

### 频道探索
- 一键添加国家/地区频道。
- 按名称、国家、语言与标签搜索电台，四个条件可任意组合。
- 按点击热度查看当前最受欢迎的电台。
- 长按频道或通过右上角菜单进入多选模式，可一次性将多个电台加入收藏或分类。

### 本地与网络音频
- 从设备添加本地音频文件，并导入标题、艺术家、专辑、封面等元数据。
- 通过名称和 URL 添加自定义网络音频（MP3 文件直链或流地址）。
- 通过 WebDAV 添加 NAS 音频，支持浏览目录与多选文件。
- 使用自定义分类整理音频。
- 检查已保存音频的链接有效性，并批量删除无效条目。
- 导入文件时自动检测重复项。

### NAS 集成
- 通过 WebDAV 管理多个 NAS 服务器（如群晖、Nextcloud 及其他兼容 WebDAV 的服务）。
- 账号信息仅保存在本地，密码使用 Android Keystore 加密。
- 可选“允许不安全 SSL”，以支持自签名证书。
- 保存服务器前自动检测连接。
- NAS 音频会缓存到应用私有缓存目录，播放更流畅。

### 设置与隐私
- 应用内置用户协议与隐私声明。
- 不收集、不上传任何个人数据；音频记录、收藏、分类与服务器设置均保存在设备本地。
- 意见反馈 / 举报邮箱：reelapps@163.com

## 应用截图

| 收藏 | 频道 |
| --- | --- |
| ![收藏](docs/ui/favorites.png) | ![频道](docs/ui/channels.png) |

| 频道探索 | 热门电台 |
| --- | --- |
| ![频道探索](docs/ui/discover.png) | ![热门电台](docs/ui/discover-popular.png) |

| 正在播放 | 添加音频 |
| --- | --- |
| ![正在播放](docs/ui/detail.png) | ![添加音频](docs/ui/local-add-dialog.png) |

| NAS 管理 | 设置 |
| --- | --- |
| ![NAS 管理](docs/ui/nas-manage.png) | ![设置](docs/ui/settings.png) |

## 技术栈

- Kotlin、Android Views / ViewBinding
- AndroidX AppCompat、Material Components、RecyclerView、Lifecycle（ViewModel / LiveData）
- Media3 ExoPlayer、Media3 Session、Media3 HLS
- 基于 SQLite 的轻量级电台持久化存储
- 自研 WebDAV 客户端与 XML 解析器
- 电台目录接口：radio-browser.info

## 项目结构

```
app/src/main/java/com/ron/reelaudio/
├── data/          # 本地数据库、偏好设置、NAS/WebDAV 客户端、导入器、电台接口
├── domain/        # 数据模型、播放引擎、音频链接有效性检查
├── playback/      # 后台播放服务
├── ui/            # Activity、Fragment、适配器、对话框
└── util/          # URL、EXTINF、省份、日志等工具类
```

## 构建

环境要求：
- Android SDK（compileSdk 37，minSdk 28）
- JDK 11+

```powershell
.\gradlew.bat assembleDebug
```

APK 生成于 `app/build/outputs/apk/debug/` 目录。

签名功能为可选项，通过 `local.properties` 中的 `CERTIFICATE_*` 配置启用。

## 说明

- 网络电台数据来自公共的 radio-browser.info 服务，不对单个电台的可用性作出保证。
- 电台发现与在线播放需要网络权限；通知权限用于显示播放控制通知。
