# reading-platform-android

读书网 P0 安卓阅读端：书城、EPUB 阅读、书架、书签、私有笔记、离线下载。原生 APK，扫码直装。

## 下载与线上环境

三条下载通道，按网络情况任选：

| 通道 | 地址 | 说明 |
|---|---|---|
| 安卓下载页（国内推荐） | https://www.nohub.site/reading/app/ | 页面自动探测 APK 是否已上传 |
| GitHub Release | https://github.com/smallanorak/reading-platform-android/releases/latest | 每次发版附签名 APK 与校验值 |
| APK 直链 | https://github.com/smallanorak/reading-platform-android/releases/latest/download/reading-platform.apk | 扫码即下，`latest` 永远指向最新版本 |

| 自有下载页 | GitHub 直链 |
|---|---|
| ![安卓版下载二维码](docs/download-qrcode.png) | ![GitHub 直链二维码](docs/download-qrcode-github.png) |

国内网络优先扫左边的自有下载页；右边的 GitHub 直链给海外访问用，发新版本不用换码。

| 用途 | 地址 |
|---|---|
| 安卓下载页 | https://www.nohub.site/reading/app/ |
| APP 接口 | https://www.nohub.site/reading/api/app/** |
| 管理后台 | https://www.nohub.site/reading/ |

APK 命名固定为 `reading-platform.apk`，GitHub Release 与自有下载页提供同一份签名包，覆盖安装不会因签名不一致被系统拦下。

## 安装

- 系统要求：Android 8.0 及以上（minSdk 26）
- 安装包 6.10 MB，扫码或直接下载后安装
- 首次安装需允许「安装未知来源应用」
- 覆盖旧版要求同一签名（同一 keystore 打的包），跨签名请先卸载
- 首次打开以游客身份进入书城，注册后可同步书架与阅读进度

## 界面预览

![应用图标](docs/app-icon.png)

全部截图见 [docs/界面截图.md](docs/界面截图.md)（1.9.3、1.9.2、1.9.1 与 1.8.x 实际运行截图，共 36 张）。

1.9.3 原创与图书同一套书架语义（模拟器实拍）：

| 原创网格「已在书架」 | 详情「已在书架」 | 书架含原创 |
|---|---|---|
| ![原创网格](docs/screenshots/v193-02-origin-grid-inshelf.png) | ![详情已在书架](docs/screenshots/v193-03-story-detail-inshelf.png) | ![书架](docs/screenshots/v193-05-shelf-with-story.png) |

| 长按菜单 | 移出确认 | 我的页无原创收藏 |
|---|---|---|
| ![长按菜单](docs/screenshots/v193-06-shelf-longpress.png) | ![移出确认](docs/screenshots/v193-07-shelf-remove-confirm.png) | ![我的页](docs/screenshots/v193-09-mine-no-favorite.png) |

1.9.2 书架排序、搜索与账号（模拟器实拍）：

| 书架三档排序 | 搜索结果分段 | 退出登录 |
|---|---|---|
| ![书架排序](docs/screenshots/v192-01-shelf-sort.png) | ![搜索结果](docs/screenshots/v192-02-search.png) | ![退出登录](docs/screenshots/v192-04-logout.png) |

1.9.1 书城首屏与详情页（模拟器实拍）：

| 书城首屏（结果优先） | 展开「为你精选」 | 详情页继续阅读 |
|---|---|---|
| ![书城首屏](docs/screenshots/v191-01-store.png) | ![展开精选](docs/screenshots/v191-02-promo.png) | ![详情页进度](docs/screenshots/v191-03-detail.png) |

| 书城（图书 / 原创） | 书架 | 阅读器 | 我的 |
|---|---|---|---|
| ![书城图书频道](docs/screenshots/v180-01-store-books.png) | ![书架](docs/screenshots/v180-03-shelf.png) | ![阅读器](docs/screenshots/v180-11-reader.png) | ![我的](docs/screenshots/v180-04-mine.png) |

| 图书详情 | 原创详情 | 创作中心 | 我要投稿 |
|---|---|---|---|
| ![图书详情](docs/screenshots/v180-10-detail.png) | ![原创详情](docs/screenshots/v180-13-story-detail.png) | ![创作中心](docs/screenshots/v180-07-create-center.png) | ![我要投稿](docs/screenshots/v180-16-upload-book.png) |

## 版本

当前 **v1.9.7**（2026-12-29）· [更新说明](docs/发版记录.md) · [安装包与下载页](https://www.nohub.site/reading/app/)

## 技术栈

Kotlin 1.9.24 / AGP 8.5.2 / Gradle 8.7 / compileSdk 34 / minSdk 26 / View 体系 + ViewBinding / OkHttp + Gson / Coil / Coroutines / Material 3。
（初版为降低构建风险未引入 Hilt / Room / Retrofit，本地状态走 SharedPreferences，是否需要引入见下方「后续」）

## 工程结构

单 module，`app/src/main/java/com/reading/platform/app/`：

```text
App.kt                 全局初始化（设备号、会话）
data/Session.kt        令牌、设备号、字号/夜间等本地设置
data/Models.kt         接口 DTO（含下载台账任务、本地清单条目）
data/Api.kt            C 端接口封装 + 相对地址补全
data/DownloadStore.kt  本机下载清单（JSON 元数据读写、失效剔除）
data/DownloadBus.kt    下载状态总线（任务态、进度），页面订阅刷新
data/Downloader.kt     离线下载（OkHttp 落盘 + Range 断点续传 + 进度回调）
ui/MainActivity.kt     单 Activity + 四个 Tab
ui/StoreFragment.kt    书城（分区首页、搜索、分类、分页）
ui/ShelfFragment.kt    书架（继续读、进度）
ui/NoteFragment.kt     笔记列表
ui/MineFragment.kt     我的（注册、服务地址、离线书架入口、设置）
ui/BookDetailActivity.kt  详情（简介、书评、目录、加入书架、下载状态闭环）
ui/DownloadService.kt    前台下载服务（通知栏进度、台账回报、退出页面续传）
ui/OfflineBooksActivity.kt 离线书架（已下载书打开/删除、下载中/失败重试）
ui/ReaderActivity.kt      阅读器（WebView 分章、字号、夜间、书签、划线笔记）
ui/Adapters.kt、ui/Ui.kt  列表适配器与通用 UI 工具
```

## 构建

需要 JDK 17、Android SDK（platform 34 / build-tools 34.0.0）。本机开发环境装在 D 盘：

```powershell
$env:JAVA_HOME='D:\Java\jdk-17'
$env:ANDROID_HOME='D:\Android\sdk'
$env:GRADLE_USER_HOME='D:\Android\gradle-home'   # 默认 C 盘缓存会 AccessDenied，必须改到 D 盘
& 'D:\Android\gradle\gradle-8.7\bin\gradle.bat' assembleRelease --no-daemon
```

产物：`app/build/outputs/apk/release/app-release.apk`（约 6.1MB）。

发布签名不写进仓库：在仓库根的 `local.properties`（已被 `.gitignore` 忽略）里配置，或用同名环境变量：

```properties
RELEASE_STORE_FILE=keystore/reading-release.jks
RELEASE_STORE_PASSWORD=***
RELEASE_KEY_ALIAS=reading
RELEASE_KEY_PASSWORD=***
```

缺任一项时 `assembleRelease` 只出未签名包，不会去猜口令。`keystore/` 整目录不入库。

接口基址在 `app/build.gradle.kts` 的 `BuildConfig.API_BASE`，默认 `https://www.nohub.site/reading/api`，可用 `-PapiBase=` 覆盖。

## 发布 APK

1. 把 `app-release.apk` 改名为 `reading-platform.apk` 上传到服务器 `/var/www/reading-app/`；
2. 或放到服务器 `/srv/nohub/reading-platform-android/dist/reading-platform.apk`，执行 `/srv/nohub/build.sh reading` 时由 `deploy_reading_app` 自动拷贝并重算二维码；
3. 下载页按文件是否存在自动亮起下载按钮，无需改页面。

## 自测记录

截图在 `docs/screenshots/`：书城 → 详情 → 阅读器（EPUB 分章、夜间模式）→ 书架 → 书签/笔记 → 注册 → PDF 下载并打开。

- 注册链路：设备游客态升级为 `USER`，后台「C 端用户」可查到；
- PDF 书籍（`chapterCount=0`）详情页按钮改为「下载阅读」，下载后由内置 PDF 阅读器翻页；
- 下载改为应用内 OkHttp 实现：系统 `DownloadManager` 在 http 明文下会静默失败（目录建成、文件为 0 字节）。

## 后续

- 可选：引入 Room 做书架与进度本地缓存，弱网下先读缓存再同步。

## 文档

| 文档 | 内容 |
|---|---|
| [docs/产品设计与改造方案.md](docs/产品设计与改造方案.md) | 产品复盘、用户旅程断点、分优先级改造设计 |
| [docs/方案设计-1.9.1-首页结果优先与阅读进度表达.md](docs/方案设计-1.9.1-首页结果优先与阅读进度表达.md) | 1.9.1 首屏结果优先、继续阅读常驻、进度口径统一、详情状态一致性的方案与验收对照；附录含古籍/近现代分类拆分分析、版本更新提醒功能方案与成本评估 |
| [docs/读书网P0安卓端技术方案.md](docs/读书网P0安卓端技术方案.md) | 渲染方案、模块能力、离线策略 |
| [docs/工程结构与模块设计.md](docs/工程结构与模块设计.md) | 早期目标架构设计稿（历史记录）；包结构、JS 桥协议、锚点算法可参考，其中多 Module / Hilt / Room 未落地 |

接口口径以 `../reading-platform-server/docs/API接口契约.md` 为准。实际实现与早期契约有差异：
`GET /api/app/books/{id}/chapters` 直接返回数组；`GET /api/app/books/{id}/download` 返回 `{bookId,fileName,format,size,url,expireSeconds}`；`/app/downloads` 组返回下载台账任务项；详情无 `inShelf` 字段。

## 关联项目

- `../reading-platform-server` — 后端服务
- `../reading-platform-admin` — 管理后台

## 许可

[MIT](LICENSE)

## 联系与咨询

- 联系邮箱：[cxb_work@aliyun.com](mailto:cxb_work@aliyun.com)
- 可承接：软件定制、运维托管、生产问题排查
- 了解更多：[smallanorak.github.io](https://smallanorak.github.io/)

