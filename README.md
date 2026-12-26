# reading-platform-android

读书网 P0 安卓阅读端：书城、EPUB 阅读、书架、书签、私有笔记、离线下载。原生 APK，扫码直装。

## 下载与线上环境

三条下载通道，按网络情况任选：

| 通道 | 地址 | 说明 |
|---|---|---|
| 安卓下载页（国内推荐） | https://www.nohub.site/reading/app/ | 页面自动探测 APK 是否已上传 |
| GitHub Release | https://github.com/smallanorak/reading-platform-android/releases/latest | 每次发版附签名 APK、版本号与 SHA-256 |
| APK 直链 | https://github.com/smallanorak/reading-platform-android/releases/latest/download/reading-platform.apk | 扫码即下，`latest` 永远指向最新版本 |

| 自有下载页 | GitHub 直链 |
|---|---|
| ![安卓版下载二维码](docs/download-qrcode.png) | ![GitHub 直链二维码](docs/download-qrcode-github.png) |

国内网络优先扫左边的自有下载页；右边的 GitHub 直链给海外访问与留档用，二维码内容固定为 `releases/latest/download/reading-platform.apk`，后续发新版本不用换码。

| 用途 | 地址 |
|---|---|
| 安卓下载页 | https://www.nohub.site/reading/app/ |
| APP 接口 | https://www.nohub.site/reading/api/app/** |
| 管理后台 | https://www.nohub.site/reading/ |

APK 命名固定为 `reading-platform.apk`，服务器上实际对外提供下载的是 `/var/www/reading-files/reading-platform.apk`（nginx 里 `/reading/app/reading-platform.apk` 单独 alias 到它），换包时两个目录一起换，避免下载页拿到旧包。GitHub Release 的资产名同样是 `reading-platform.apk`，两处对应同一份签名包。

## 状态

当前 `versionCode 19 / 1.8.1`，已上线。底部三个 Tab（书城 / 书架 / 我），书城分「图书 | 原创」双频道，笔记与书签收进「我」；原创与图书共用一套阅读进度。

GitHub Release `v1.8.1` 已发布签名包：`reading-platform.apk`，6.07 MB，SHA-256 `5efc1bafe2df166b4604cda23b9e99f48cbd0e60da52cdf927e3c87bb5eab93b`，与服务器下载页用的是同一份包。

![应用图标](docs/app-icon.png)

## 界面预览

全部截图见 [docs/界面截图.md](docs/界面截图.md)（版本 1.8.1 实际运行截图，共 16 张）。

| 书城（图书 / 原创） | 书架 | 阅读器 | 我的 |
|---|---|---|---|
| ![书城图书频道](docs/screenshots/v180-01-store-books.png) | ![书架](docs/screenshots/v180-03-shelf.png) | ![阅读器](docs/screenshots/v180-11-reader.png) | ![我的](docs/screenshots/v180-04-mine.png) |

| 图书详情 | 原创详情 | 创作中心 | 我要投稿 |
|---|---|---|---|
| ![图书详情](docs/screenshots/v180-10-detail.png) | ![原创详情](docs/screenshots/v180-13-story-detail.png) | ![创作中心](docs/screenshots/v180-07-create-center.png) | ![我要投稿](docs/screenshots/v180-16-upload-book.png) |

### 1.8.1 修掉「我的」里两个入口闪退

- 补注册 `NotesActivity`、`SearchActivity`：「我 → 笔记与书签」和书城搜索框进入搜索页不再抛 `ActivityNotFoundException`；
- 版本升到 `1.8.1 / versionCode 19`，下载页 `reading-platform.apk` 同步换成这个包。

### 1.8.0 内容体系与移动端信息架构

- 底部导航从四 Tab 收成三个：书城 / 书架 / 我，笔记不再是独立 Tab，入口改到「我 → 我的阅读 → 笔记与书签」；
- 书城顶部加「图书 | 原创」双频道：图书频道保留分类筛选与分区首屏，原创频道按连载中 / 已完结筛选作品；
- 搜索改成跨类型：一个入口同时给出「图书 N / 原创 N」两栏结果，不再只搜图书；
- 书架改成单一列表，图书与原创混排：有进度的按最近阅读倒序在前，仅收藏的按收藏时间在后，上限 200 条，卡片直接写「第 3 章 · 42%」「更新至第 9 章」或「已读完」；
- 三层标识落地：位置（频道 / 书架 / 搜索分栏）、角标（原创暖棕实心、用户上传灰蓝描边、官方图书无标）、形态（图书卡片写作者，原创写体裁与章数；详情页两套版式；阅读器一个显示页码、一个显示「第 N 章 / 共 M 章」）；
- 原创阅读器开始记录阅读进度（服务端按章节数折算百分比），书架与「继续阅读」都能接着上次的章节；
- 创作中心加状态分栏（全部 / 连载中 / 已完结 / 草稿），「我的投稿」正名为「我的上传」，只管上传整本电子书，与写作投稿分开；
- 书评支持长按修改评分与正文（一人一书一条，改完覆盖）。


### 1.7.8 题字收进纸面

- 书页题字改三列排版（左页「子曰：学而 / 时习之， / 不亦说乎」，右页「天行健， / 君子自 / 强不息」），不再有长列顶到页边；
- 排字前先按纸面色值生成纸面蒙版，逐列取该列真实的纸面上下界，再按上下各留 7%~12% 页边摆放，字数最多的那列决定字号，全书统一 71px；
- 两页题字块在各自纸面内垂直居中，朱印移到右页左下空白处，不再压字；
- 三种遮罩（圆角 / 圆形 / 方圆）下逐字核对，题字全部落在纸面内。

### 1.7.7 书页题字

- 图标书页上补了竖排题字：左页「子曰：学而时习之，不亦说乎」，右页「天行健，君子自强不息」，楷体墨色、两列一组自右向左排；
- 右页落款处加一枚朱红「读」印，标签里那句「读书」的意思就落在印上；
- 字形用系统楷体（`simkai.ttf`）在 1536 画布上排版后按页面倾斜旋转、按页面多边形蒙版裁切，避免压到书脊和卷边。

### 1.7.6 开卷图标

- 图标主体换成一本翻开的古书：古黄书页（`#E3C583 → #F2E2B8`）做旧纹理、深褐布面封面、书脊垂暗红丝带；
- 背景从宣纸改为暖墨褐渐变（`#3A2D22 → #2B2119 → #1C1610`），黄纸书页对比更强；
- 书做大：自适应前景层按包围盒占画布 58%（可视区约 87%），圆形 / 方圆 / 圆角三种遮罩下都只留一圈窄边；
- 主题图标剪影改为「翻开的书 + 书签」。

### 1.7.5 古风线装书图标

- 桌面图标改成古风方向：宣纸底（`#F7F0DF → #E7DAC0`）+ 靛蓝布面线装古籍，白棉线装订、米白题签、朱红丝带与朱红小印；
- 仍走自适应图标：背景层是宣纸渐变矢量，前景层按高度占画布 55% 留足安全区，圆形 / 方圆 / 水滴裁切都不切边；
- Android 13 主题图标的单色剪影改为「线装书 + 装线 + 书签 + 朱印」轮廓。

### 1.7.4 自适应图标

- 桌面图标从单一矢量改为自适应图标（adaptive icon），多密度 `mipmap` 与主题图标（monochrome）一并提供；
- `AndroidManifest` 改为 `@mipmap/ic_launcher` 并补 `roundIcon`，旧的 `drawable/ic_launcher.xml` 矢量图删除。

### 1.7.3 继续阅读与分类口径

- 「继续阅读」精确恢复到章节 + 章内页码（`c{章节}#o{偏移}`），书架/书城/详情页三个入口统一走恢复，游客与弱网走本机兜底；
- 书城分类改两级（一级 + 子分类），父分类查询包含子分类，分类树只统计上架书，数字与列表一致。

### 1.6.1

- 深链 / 书架切到另一本书时清空上一本的章节列表，修复标题与底部分页错位（`1 / 83` 这类串号）；
- 阅读设置面板改为递归整棵视图树着色，修复夜间主题下标题与标签颜色过暗。

### 1.6.0

- 内置 PDF 阅读器（`PdfPageView` + `PdfReaderActivity`）：双指缩放、双击放大、点两侧翻页、页码跳转、记住上次页码，夜间只降亮度不反色；
- 本地解析 MOBI / TXT（`LocalBookParser`）：PalmDOC 解压、GBK 解码；
- 阅读设置升级为四套背景（纸张 / 白色 / 护眼 / 夜间）+ 字号 + 行距 + 宋体 + 首行缩进，改动即时生效。

### 1.3.0 原创故事

- 入口两处：书城顶部「原创故事 · 看连载，也写自己的」；我的页「我的故事 / 故事收藏」。
- 列表按状态展示（草稿 / 连载中 / 已完结 / 已下架），meta 拼接分类·章数·字数·阅读·收藏·更新日期；草稿点进去直接是写作页。
- 写作：新建故事（标题 + 一句话简介）→ 章节编辑器纯文本，停止输入 3 秒自动存草稿，顶栏实时显示「编辑中 / 保存中 / 已保存 / 已发布」；正文去空白 < 50 字不允许发布。
- 发布：命中外部链接或导流语直接弹回命中项；命中其他风险词转人工审核，提示「审核中」。
- 故事详情：作者、简介、章数、字数、阅读、收藏、目录，支持收藏 / 取消收藏；阅读器支持上一章 / 下一章、沿用字号与宋体偏好。
- 作者管理：改简介、标记完结、长按删除章节（二次确认）。

截图：`docs/screenshots/v130-*`。
### 1.2.0 用户投稿

- 我的页新增「我的投稿」入口，列表按待审核 / 已通过 / 已驳回 / 已撤回区分，卡片展示分类·格式·大小·章数与提交时间。
- 投稿表单：系统文件选择器选 EPUB / TXT（≤100MB）→ 书名、作者、末级分类下拉、简介、联系方式 → 勾选版权承诺 → 提交；上传带进度弹窗。PDF 仅为历史存量书籍在 App 内阅读，不进入新投稿格式。
- 卡片操作：待审可撤回，驳回可看原因并「重新投稿」（复用原文件与元信息，改完直接重提），通过可「去看看」直达书籍详情。
- 状态配色：待审 warn、通过 success、驳回 danger，各带浅底 chip。

截图：`docs/screenshots/v120-*`。

### 1.0.1 视觉改版

- 统一语义色与字阶：品牌蓝 `#1E5AA8`、页面底 `#F7F7F5`、正文 `#1F2328`，覆盖 Material 3 默认紫色；顶栏统一白底、底部导航白底 + 细分隔。
- 书城：大标题 + 浅灰胶囊搜索框，分类 chip 改「浅蓝选中 / 白底描边」，卡片改 3:4 封面 + 细描边；无封面书籍按书名生成稳定深色渐变 + 首字占位。
- 详情页：主按钮（开始阅读/下载阅读）+ 次操作（加入书架/下载到本地）两行层级；章节标题为 Unknown 时兜底为「第 N 章」。
- 阅读器：首行缩进 2em、两端对齐、行距可调（1.4–2.2）、宋体/黑体切换；折叠 docx 导入产生的空段落；夜间模式顶底栏与状态栏同步变暗。
- 书架 / 笔记 / 我的：补页面标题与空态文案，我的页头像改圆形、操作区收敛为卡片。

改版前后截图见 `docs/screenshots/`（`v101-*` 为新版）。

### 1.1.0 书城分区 + 书评

- 书城首屏分区：继续阅读（按最近阅读时间）、猜你喜欢（按阅读量）、各一级分类精选，横滑书架 + 三列网格，搜索或筛选分类时自动收起分区。
- 书评 / 读书心得：详情页展示评分均值与最新 3 条，支持打分（1-5 星）+ 2000 字内正文发布，每人每本一条（重复提交即更新），可删除自己的书评；「查看全部书评」进入列表页。
- 我的书评：我的页新增入口，展示本人全部书评，点卡片回到书籍详情。
- 章节标题兜底与后端解析同步修复（Unknown / Untitled / 无标题 一律回退为「第 N 章」）。

截图：`docs/screenshots/v110-*`。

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

产物：`app/build/outputs/apk/release/app-release.apk`（约 5.6MB）。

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
| [docs/读书网P0安卓端技术方案.md](docs/读书网P0安卓端技术方案.md) | 渲染方案、模块能力、离线策略 |
| [docs/工程结构与模块设计.md](docs/工程结构与模块设计.md) | 早期目标架构设计稿（历史记录）；包结构、JS 桥协议、锚点算法可参考，其中多 Module / Hilt / Room 未落地 |

接口口径以 `../reading-platform-server/docs/API接口契约.md` 为准。实际实现与早期契约有差异：
`GET /api/app/books/{id}/chapters` 直接返回数组；`GET /api/app/books/{id}/download` 返回 `{bookId,fileName,format,size,url,expireSeconds}`；`/app/downloads` 组返回下载台账任务项；详情无 `inShelf` 字段。

## 关联项目

- `../reading-platform-server` — 后端服务
- `../reading-platform-admin` — 管理后台
