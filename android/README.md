# 随心听书（FreeListening）Android 工程

基于 Kotlin + Jetpack Compose + Material 3（M3 Expressive）的安卓原生播客 / 听书应用工程。

- 应用包名：`com.freelist.app`
- 当前版本：`0.2.0`（versionCode 61）
- 启动器名称：随心听书
- 当前版本产品说明：[../docs/FreeListening-需求文档.md](../docs/FreeListening-需求文档.md)
- 当前版本技术设计：[../docs/FreeListening-技术设计文档.md](../docs/FreeListening-技术设计文档.md)

## 环境要求

- JDK 17
- Android SDK 35（compileSdk / targetSdk 35，minSdk 26）
- Gradle 8.9 或 Android Studio（支持 AGP 8.7）
- 本地 `local.properties` 配置 `sdk.dir`（不入库）

## 构建与签名

```bash
# 在 android/ 目录执行
gradle :app:assembleRelease    # 产物：app/build/outputs/apk/release/app-release.apk
gradle :app:assembleDebug      # 本地调试包：app/build/outputs/apk/debug/app-debug.apk
```

- 推送 `main` 分支或发起 Pull Request 时，GitHub Actions 自动执行 `:app:assembleRelease`，并上传 `FreeListening-release-apk` 产物（见根目录 `.github/workflows/android-build.yml`）。
- 项目固定签名位于 `keystore/freelist.jks`，debug 与 release 共用同一签名，保证 CI 与后续正式版 APK 可直接覆盖安装升级并保留本地数据。密钥信息见 `app/build.gradle.kts` 的 `signingConfigs`。
- 该密钥为公开项目签名；如需上架应用商店，请替换为你自己的私有发布签名。
- 两种构建均已开启 R8 代码压缩、资源裁剪与固定 proguard 规则（`app/proguard-rules.pro`）。

## 模块说明

| 模块 | 说明 |
| --- | --- |
| `:app` | Application、MainActivity、Compose 主题、底栏导航宿主、播放页覆盖层、Manifest 与权限、多套桌面图标 alias |
| `:domain` | 领域模型（内容合集、可播放条目、播放偏好、下载、书签、同步、账号）与仓库 / 来源契约接口 |
| `:core:common` | 通用结果封装与错误模型 |
| `:core:ui` | Material 3 公共 UI：预测性返回页面栈 `PredictiveBackStack` 等 |
| `:core:network` | OkHttp 客户端与平台接口：喜马拉雅（发现 / 搜索 / 专辑 / 声音 / 取流 / 登录 / 听时奖励）、哔哩哔哩（发现 / 搜索 / 详情 / 分 P / 取流 / 扫码登录 / WBI 签名） |
| `:core:database` | Room 数据库 v8：播客与分集、书籍与章节、播放进度、最近播放、书签、下载记录、队列、订阅分组、其他来源、账号与同步元数据等表及迁移、DAO |
| `:core:player` | Media3 / ExoPlayer 播放内核与 `PlayerService`：播放列表、四种播放模式、断点续播、倍速、环形音量、定时关闭、自动跳过片头片尾、缓冲与后台唤醒锁优化、惰性地址解析、MediaSession 通知 / 锁屏控制 |
| `:data` | 仓库实现：书架与合集、进度与最近播放、书签、下载与预缓存（并发 2 集、取消中断、缓存上限清理、残留 `.part` 清理）、喜马拉雅 / 哔哩哔哩 / 其他来源适配、账号凭据与元数据、坚果云 WebDAV 同步 |
| `:feature:home` | 预留首页模块（当前未挂入底栏导航） |
| `:feature:library` | 书架页：书架 / 最近播放 / 书签 / 已下载四标签、分组筛选与管理、搜索、书籍卡片、长按菜单 |
| `:feature:discover` | 发现页：喜马拉雅 / 哔哩哔哩 / 其他来源切换、榜单、分类、搜索、专辑与合集详情、RSS / OPML / 插件内容浏览、下载状态 |
| `:feature:player` | 全屏播放页、迷你播放条、合集详情与节目列表：封面滑动切集、波浪进度条、断点续播、环形音量、倍速、定时关闭、片头片尾、书签、单集 / 批量下载、动态播放指示器 |
| `:feature:profile` | 设置页：账号和内容、外观与主题、播放设置、数据服务、关于；包含平台登录、内容源导入、主题与图标、启动页、底栏配置、预缓存设置与 WebDAV 同步 |

## 版本与依赖基线

- Kotlin 2.0.21 · AGP 8.7.3 · Gradle 8.9 · JDK 17
- Compose BOM 2025.06.01 · Material 3 1.4.0-alpha17（M3 Expressive 波浪进度条）
- Media3 1.4.1 · Hilt 2.52 · Room 2.6.1 · DataStore 1.1.1
- OkHttp 4.12.0 · kotlinx.serialization 1.7.3 · Coil 2.7.0 · ZXing 3.5.3
