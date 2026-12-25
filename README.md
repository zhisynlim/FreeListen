# 随心听书 FreeListening

> 听你想听，随心而听。

**当前正式版本：v0.2.0**

随心听书（FreeListening）是一款安卓原生（Kotlin + Jetpack Compose）的播客 / 听书应用。界面遵循 **Material You（M3 / M3 Expressive）** 设计规范，支持动态取色，以图标和精简文字为核心，聚合喜马拉雅、哔哩哔哩与 RSS / OPML / 插件内容源，提供从发现、收藏、播放到离线下载与跨设备同步的完整收听体验。

![应用图标](icon_ref/default.png)

## 功能特性

### 内容与发现

- **多内容源**：支持喜马拉雅、哔哩哔哩，以及通过 RSS / Atom、OPML、JSON 插件导入的「其他来源」，在发现页直接切换。
- **发现与搜索**：热播榜、分类筛选、关键词搜索、专辑 / 合集详情与完整分集列表。
- **统一详情页**：封面按原始比例展示，提供合集信息、简介、章节列表、正倒序切换、分段筛选与快速定位当前集。

### 书架与资料

- **四标签书架**：书架 / 最近播放 / 书签 / 已下载，支持左右滑动切换与搜索。
- **书架管理**：自定义分组、分组排序与分配、长按编辑书名 / 移动分组 / 移出书架。
- **书签**：单集时间点书签、合集全部书签、书签备注与一键跳转。
- **最近播放**：按书籍聚合展示，保留上次收听章节与进度，可清空记录。
- **已下载**：按书籍聚合展示离线章节，支持单集与批量管理。

### 播放体验

- **全屏播放页 + 迷你播放条**：封面、来源、标题、进度条与主控按键层次清晰，布局固定不跳动。
- **Material 3 Expressive 波浪进度条**：播放时波动、暂停时静止，末端无圆点。
- **逐集独立断点续播**：每一集单独记录播放进度，点击列表任意章节按该集进度继续；当前集暂停后从实时位置继续。
- **播放控制**：上一集 / 快退 / 播放暂停 / 快进 / 下一集；倍速 0.5x–3.0x；四种播放模式（顺序 / 列表循环 / 单曲循环 / 随机）。
- **滑动手势**：左右滑动封面切换上下集，带封面飞出 / 飞入动画；支持安卓原生预测性返回手势。
- **节目列表**：自动定位当前章节，支持搜索、正倒序、自定义分段范围；章节行内提供下载按钮与下载状态；当前播放章节显示动态音频柱，暂停时静止。
- **定时关闭**：支持按时间自定义倒计时、按集数倒计时与播完本集停止。
- **片头片尾跳过**：按书独立记忆跳过片头 / 片尾开关与秒数，±1 秒微调。
- **环形音量**：按书独立记忆音量，环中显示当前值，支持 ±5% 调整与静音。
- **播放页快捷操作**：加入 / 移出书架、查看节目列表与合集详情、添加书签、单集与批量下载、查看简介。
- **后台播放**：Media3 播放内核与 MediaSessionService，支持锁屏、通知栏、耳机与蓝牙媒体控制，支持播放时不息屏。

### 离线下载与缓存

- 单集下载、整本批量下载、按区间选择章节下载，最多 2 集并发。
- 已下载章节优先本地播放；支持取消、删除、全部清空。
- 播放时自动预缓存后续章节：可配置预缓存集数、首次延迟、仅 Wi-Fi、仅书架作品、保留策略与最大缓存上限。
- 取消或删除下载会立即中断网络读取并清理本地文件，不残留半成品。

### 账号与同步

- **喜马拉雅**：账号密码、短信验证码、扫码登录，支持听时查询与听时奖励领取。
- **哔哩哔哩**：扫码登录，支持账号状态管理与退出登录。
- **坚果云 WebDAV**：手动备份与恢复账号、书架、收听进度、书签与订阅源，换机可恢复数据；同步文件仅保存在用户自己的坚果云空间。

### 外观与个性

- **动态取色**：Android 12+ 跟随壁纸生成 Material You ColorScheme；关闭后可选择主题色种子色。
- **字体大小**：全局文字比例实时调整与预览。
- **应用图标**：多套耳机 + 书本图标样式与背景色可选，桌面图标随之切换。
- **启动页**：图标、应用名与标语「听你想听 · 随心而听」，可自定义背景色、时长与显示开关。
- **默认页面与底栏**：自定义启动默认 Tab、书架默认分组、发现默认内容源；调整底栏顺序与显隐。
- **播放设置**：快退 / 快进秒数、节目列表分段集数（5–500 集）、预缓存与缓存管理。

## 界面与设计

- 全应用统一采用 **Material Design 3 / M3 Expressive**：Material You 动态取色、角色色、M3 Typography、圆角与 Surface Container 层级。
- 图标优先、文字精简；底栏为 **书架 / 发现 / 设置**，迷你播放条常驻底栏上方。
- 全应用返回统一回到上一级页面，配合 Android 原生预测性返回动画。

## 技术栈

- Kotlin 2.0 · Jetpack Compose · Material 3（含 M3 Expressive 组件）
- Media3 / ExoPlayer 1.4 · MediaSessionService
- Hilt · Room（数据库 v8）· DataStore Preferences
- OkHttp · kotlinx.serialization · Coil · ZXing
- 多模块工程：`app` / `domain` / `core:*` / `data` / `feature:*`
- minSdk 26（Android 8.0+）· targetSdk 35 · JDK 17 · Gradle 8.9

## 下载安装

- **正式版 APK**：前往 [Releases](https://github.com/zhisynlim/FreeListening/releases/latest) 下载 `FreeListening-v0.2.0.apk`。
- **自动构建**：推送代码或发起 Pull Request 到 `main` 会自动触发 GitHub Actions 构建 release APK；在 Actions 最新成功记录中下载 `FreeListening-release-apk`。
- 调试与发布构建共用项目固定签名 `android/keystore/freelist.jks`，后续版本可直接覆盖安装并保留本地数据；如需上架应用商店，请替换为自己的私有发布签名。

## 构建

环境要求：JDK 17、Android SDK 35、Gradle 8.9 或 Android Studio（支持 AGP 8.7）。

```bash
cd android
gradle :app:assembleRelease
```

产物位于 `android/app/build/outputs/apk/release/app-release.apk`。构建已开启 R8 代码压缩、资源裁剪与固定签名配置，无需额外手动步骤。

## 工程结构

```text
.
├── android/               # Android 多模块工程（详见 android/README.md）
│   ├── app/               # 应用入口、主题、导航宿主、Manifest
│   ├── domain/            # 领域模型与仓库接口
│   ├── core/              # common / ui / network / database / player
│   ├── data/              # 仓库实现、内容源适配、下载、同步、账号
│   └── feature/           # home（预留）/ library / discover / player / profile
├── docs/                  # 当前版本需求说明与技术设计
├── icon_ref/              # 应用图标
├── .github/workflows/     # GitHub Actions 自动构建 release APK
└── README.md
```

## 文档

- [docs/FreeListening-需求文档.md](docs/FreeListening-需求文档.md)：当前版本产品定位、页面结构与功能说明
- [docs/FreeListening-技术设计文档.md](docs/FreeListening-技术设计文档.md)：当前版本架构、数据层、播放链路与构建说明
- [android/README.md](android/README.md)：Android 工程模块与构建说明

## 说明

- 应用包名：`com.freelist.app`；中文名：**随心听书**；英文名：**FreeListening**；启动标语：**听你想听 · 随心而听**。
- 喜马拉雅、哔哩哔哩内容来自各自公开接口，本项目是非官方客户端，仅供个人学习与收听使用；部分能力依赖真实账号与官方服务。
- 账号凭据与 WebDAV 配置仅保存在本机，同步内容仅写入用户自己的云端空间。
