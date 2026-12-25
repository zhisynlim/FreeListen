# 随心听书 FreeListening 技术设计

> 适用版本：v0.2.0
> 应用包名：`com.freelist.app`
> 关联文档：[产品说明](FreeListening-需求文档.md) · [Android 工程说明](../android/README.md)

## 一、技术基线

| 项目 | 选型 |
| --- | --- |
| 语言 | Kotlin 2.0.21 |
| UI | Jetpack Compose（BOM 2025.06.01）+ Material 3 1.4.0-alpha17（M3 Expressive） |
| 播放内核 | Media3 / ExoPlayer 1.4.1 + MediaSessionService |
| 依赖注入 | Hilt 2.52 |
| 本地存储 | Room 2.6.1（数据库 v8）+ DataStore Preferences 1.1.1 |
| 网络与解析 | OkHttp 4.12.0 · kotlinx.serialization 1.7.3 |
| 图片与二维码 | Coil 2.7.0 · ZXing 3.5.3 |
| 并发 | Kotlin Coroutines 1.9.0 |
| 构建 | AGP 8.7.3 · Gradle 8.9 · JDK 17 · compileSdk / targetSdk 35 · minSdk 26 |

## 二、工程结构

```text
android/
├── app/                    # 应用入口、主题、导航宿主、播放服务声明、桌面图标 alias
├── domain/                 # 领域模型与仓库 / 内容源接口
├── core/
│   ├── common/             # 通用结果与错误模型
│   ├── ui/                 # 预测性返回页面栈等公共 Compose 组件
│   ├── network/            # 喜马拉雅、哔哩哔哩接口客户端、签名与加密工具
│   ├── database/           # Room 数据库、实体、DAO、迁移、Hilt 模块
│   └── player/             # PlayerController、ExoPlayerController、PlayerService
├── data/                   # 仓库实现、下载、同步、设置、账号凭据、内容源适配
└── feature/
    ├── home/               # 预留模块（未挂入导航）
    ├── library/            # 书架页与 ViewModel
    ├── discover/           # 发现页、详情页与 ViewModel
    ├── player/             # 全屏播放页、迷你播放条、合集详情、节目列表与 ViewModel
    └── profile/            # 设置、账号、外观、播放设置、数据服务、关于
```

依赖方向：`feature:* → domain / core:*`，`data → domain / core:database / core:network`，`app → 各业务模块与 core:player`。`domain` 为纯 Kotlin 模块，不依赖 Android 框架。

## 三、界面与主题设计

- 主题入口 `FreeListenTheme` 由 DataStore 中的 `AppearanceSettings` 驱动：动态取色、主题色种子、字体大小比例。
- 全应用统一 Material 3 / M3 Expressive 组件与角色色，使用 `Surface` / `SurfaceVariant` / `SurfaceContainer` 层级。
- `MainActivity` 使用 `enableEdgeToEdge`，全屏覆盖层播放页通过 `systemBarsPadding()` 避开状态栏与导航栏，背景仍全屏绘制。
- `PredictiveBackStack` / `PredictiveBackPage` 统一页面覆盖与返回动画：手势进度驱动平移、缩放与圆角；播放页根覆盖层与设置覆盖页遵循同一返回逻辑；首屏偏移保持 0 避免空白。
- 播放页封面区域 `PlayerCoverArea` 封装左右滑动切集动画，相邻集封面从对侧飞入，切集后回正。
- 波浪进度条使用 `LinearWavyProgressIndicator(stopSize = 0.dp)`，按播放状态切换 `phase`：播放中无限循环波动，暂停时静止。
- 圆环音量、定时关闭、倍速、片头片尾等面板使用 `ModalBottomSheet`，内部状态保存在 ViewModel / DataStore，不随面板关闭丢失。

## 四、数据层

### 1. Room 数据库（`freelist.db`，版本 8）

主要数据表：

| 表 | 用途 |
| --- | --- |
| `podcast` / `episode` | 喜马拉雅、哔哩哔哩及外部来源书架合集与分集 |
| `book` / `chapter` | 本地书籍与章节 |
| `playback_progress` | 按条目保存的续播进度（位置、时长、更新时间） |
| `playback_history` | 播放历史记录 |
| `recent_book` | 最近播放书籍快照（合集信息 + 上次条目 + 位置） |
| `favorite` | 收藏关系 |
| `download_record` | 下载 / 预缓存记录（状态、进度、文件路径、是否预缓存、标题封面） |
| `queue_item` | 播放队列 |
| `bookmark` | 单集时间点书签与用户备注 |
| `subscription_group` | 书架自定义分组与排序 |
| `external_source` / `source_mapping` | 外部内容源与条目映射 |
| `rss_feed` / `rss_item` | RSS / OPML / 插件导入的「其他来源」订阅与条目 |

- `DatabaseModule` 提供数据库、DAO 与 Hilt 注入，`MIGRATION_1_2` 至 `MIGRATION_7_8` 覆盖历史结构演进，不使用 destructive fallback。
- `FreeListenDatabase` 的 Room 实体与 DAO 均在 `com.freelist.database` 包内，R8 规则整包保留以保证反射加载稳定。

### 2. DataStore 偏好

- `AppSettingsRepositoryImpl` 持久化：外观设置、播放偏好（快退 / 快进秒数、列表分段、预缓存策略）、按书跳过片头片尾、按书音量、默认页面、底栏顺序与显隐、同步配置等。
- 仓库将常用配置以 `Flow` 暴露给各 ViewModel 与播放控制器，界面与内核共享同一配置源。

### 3. 仓库与内容源

- `LibraryRepositoryImpl`：书架合集、章节、最近播放、书签、进度、分组。
  - `observeAllProgress()` 与下载列表等全局流使用 `shareIn(WhileSubscribed)`，多页面共享查询结果，减少重复查询与对象分配。
- `XimalayaRepositoryImpl` / `BilibiliRepositoryImpl`：平台发现、搜索、详情、分集、取流与登录能力；`SourceProviderRegistry` 按来源路由。
- `OtherSourcesRepositoryImpl` / `FeedParser`：RSS / Atom 解析、OPML 与 JSON 插件导入。
- `SyncRepositoryImpl`：坚果云 WebDAV 目录解析、备份上传与恢复，备份文件采用 JSON 组织账号、书架、进度、书签与订阅源。
- `AccountRepositoryImpl` 与各凭据存储：管理喜马拉雅 / 哔哩哔哩登录态与账号元数据，仅保存在本机。

## 五、播放内核设计

### 1. 控制器与状态

- `PlayerController` 为领域接口，`ExoPlayerController` 为单例实现，构造时创建 `ExoPlayer`；`PlayerModule` 绑定实现。
- 对外状态 `PlayerUiState`：播放状态机（IDLE / LOADING / BUFFERING / PLAYING / PAUSED / COMPLETED / ERROR）、当前条目、播放列表、当前索引、队列、位置、缓冲位置、时长、倍速、音量、播放模式、定时器、错误信息。
- `snapshot()` 统一汇总播放器状态并更新 `StateFlow`；暂停、空闲、播完时不运行位置轮询，只在实际播放或缓冲时每 500ms 同步进度并驱动自动跳过、定时逻辑。

### 2. 播放链路与缓冲策略

- `DefaultHttpDataSource` 配置自定义 UA、跨协议重定向与 15s / 20s 超时；`ResolvingDataSource` 负责 `freelist-lazy://` 惰性地址解析。
- 缺直链或平台条目登记到 `pendingItems`，真正开播时调用 `PlayUrlResolver` 现取地址，并做 5 分钟内存缓存；本地 `file://` / `content://` 直接播放。
- 哔哩哔哩 CDN 请求附加网页 UA 与 Referer 请求头。
- `DefaultLoadControl` 音频优化：最小缓冲 20s、最大缓冲 50s、起播阈值 1.5s、重缓冲阈值 3s，兼顾起播速度、弱网稳定性与内存占用。
- `setWakeMode(C.WAKE_MODE_LOCAL)` 在后台息屏播放期间持有局部唤醒锁，暂停或释放时自动归还。
- 音频属性使用 `USAGE_MEDIA` / `AUDIO_CONTENT_TYPE_SPEECH`，开启音频焦点自动处理与拔耳机自动暂停。

### 3. 播放列表、续播与模式

- 播放列表保留全部条目（包括暂缺直链的章节），映射为 Media3 `MediaItem`，元数据包含标题、作者与封面。
- 支持四种播放模式：顺序、列表循环、单曲循环、随机；`playAt(index, resumePositionMs)` 从指定位置起播。
- 逐集续播：`PlayerViewModel.playAt(index)` 对非当前集读取 `progressMap[track.id].positionMs` 作为起播位置；当前集播放中不重复操作、暂停则继续、异常则重试。
- 进度保存：播放中每 2 秒节流落盘；暂停、播完立即落盘（播完记为 0）；`MainActivity.onStop` 使用 `NonCancellable` 写入最后位置，避免 Activity 销毁导致丢失。
- 上一集 / 下一集遵循播放模式边界：顺序播放首尾回开头，循环 / 随机模式可跨首尾。

### 4. 自动跳过与定时关闭

- 当前集的跳过片头 / 片尾策略取自该内容所属合集独立配置。
- 片头在位置仍处于片头时长内且剩余时长充足时跳过一次；片尾进入片尾时长后按播放模式切下一集或停止。
- 定时关闭支持时间倒计时、按集数倒计时、播完本集停止；时间倒计时由独立协程每 500ms 更新剩余时间，到点暂停并清空定时。

### 5. 后台媒体服务

- `PlayerService` 为 `MediaSessionService`，复用 `ExoPlayerController` 的 `ExoPlayer` 构建 `MediaSession`，并通过 `addSession` 挂载到服务通知管理器。
- 使用高重要度自建通知通道 `freelist_player_channel_v2`，承载通知栏 / 锁屏 / 耳机 / 蓝牙控制。
- 监听 `onForegroundServiceStartNotAllowedException`，在 Android 12+ 后台启动受限时降级发布普通通知。
- 服务销毁时只释放 `MediaSession`，不释放单例播放器；应用退出 / 释放时统一清理协程、播放器、队列与解析缓存。

## 六、下载与预缓存

- `DownloadRepositoryImpl` 使用 OkHttp 流式下载到应用外部文件目录 `audio/`，下载进度按 300ms 节流写入 `download_record`。
- 并发控制：`Semaphore(2)` 限制同时下载 2 集，其余保持 PENDING。
- 取消与删除：协程取消时通过 `invokeOnCompletion` 调用 `call.cancel()` 中断阻塞网络读取，并在读写循环与提交前检查协程活性；调用方使用 `cancelAndJoin()` 等待任务退出后再删文件，避免旧任务回写记录或误删新文件。
- 任务表使用 `ConcurrentHashMap`，结束后按 Job 引用精确移除；启动时清理 5 分钟前的 `.part` 残留文件。
- 全局下载列表由多个页面共享一份 `combine` 查询与映射结果；`enforceCacheLimit()` 只清理预缓存，不影响手动下载。

## 七、构建、签名与发布

- `app/build.gradle.kts` 中 debug 与 release 均开启 `isMinifyEnabled` 与 `isShrinkResources`，共用 `app/proguard-rules.pro`。
- 固定签名：`android/keystore/freelist.jks`，`signingConfigs.stable` 同时用于 debug 与 release；保证覆盖安装不丢数据。上架应用商店前需替换为私有发布签名。
- R8 规则保留 Room 数据库包、注解与调试行号信息；Hilt、Media3、OkHttp、Coil 使用官方 consumer 规则。
- GitHub Actions 工作流 `.github/workflows/android-build.yml`：推送 `main` 或 PR 时执行 `:app:assembleRelease`，上传 `FreeListening-release-apk` 产物。
- 正式版本通过 GitHub Release 附上签名后的 `app-release.apk`，供直接下载安装与覆盖升级。

## 八、性能与稳定性约定

- 无真实播放 / 缓冲时停止 500ms 位置轮询，降低后台唤醒与状态计算。
- 播放状态只在实际变化时向下游扩散；书架、发现、迷你播放条只订阅合集 / 条目 / 播放状态变化，避免进度刷新导致整页无意义重组。
- 多消费者全局数据流使用共享 Flow，减少数据库重复查询与大对象构建。
- 下载取消后不产生幽灵文件与错误已完成记录；启动清理异常退出残留。
- 退出应用与切后台时可靠保存播放进度，播完条目重置进度。
