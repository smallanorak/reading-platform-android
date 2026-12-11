# reading-platform-android

读书网 P0 安卓阅读端：书城、EPUB 阅读、书架、书签、私有笔记、离线下载。原生 APK，扫码直装。

## 下载与线上环境

安装包发布地址：<http://www.nohub.site/reading/app/>（页面自动探测 APK 是否已上传）

| 用途 | 地址 |
|---|---|
| 安卓下载页 | http://www.nohub.site/reading/app/ |
| APP 接口 | http://www.nohub.site/reading/api/app/** |
| 管理后台 | http://www.nohub.site/reading/ |

**手机扫码下载安卓版：**

![安卓版下载二维码](docs/download-qrcode.png)

APK 命名固定为 `reading-platform.apk`，放到服务器 `/var/www/reading-app/` 下即可被下载页识别，无需改页面。

## 状态

P0 设计完成，代码待开工。

## 技术栈

Kotlin 1.9 / minSdk 26 / targetSdk 34 / MVVM + View 体系 / Hilt / Room / Retrofit / Coil / WorkManager

## 文档

| 文档 | 内容 |
|---|---|
| [docs/读书网P0安卓端技术方案.md](docs/读书网P0安卓端技术方案.md) | 渲染方案、模块能力、离线策略 |
| [docs/工程结构与模块设计.md](docs/工程结构与模块设计.md) | Gradle 模块、包结构逐文件、JS 桥协议、锚点算法、Room 表 |

接口口径以 `../reading-platform-server/docs/API接口契约.md` 为准。

## 模块

```
app               壳工程与装配
core-common       常量、会话、设置、埋点、路由契约
core-network      Retrofit 与 DTO
core-database     Room
core-ui           通用视图
feature-home      书城 / 详情 / 试读
feature-shelf     书架 / 下载管理
feature-reader    阅读器（WebView、批注、进度）
feature-note      笔记
feature-mine      我的 / 注册 / 设置
```

## 构建

```bash
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease   # 需 local.properties 配置签名
```

## 关联项目

- `../reading-platform-server` — 后端服务
- `../reading-platform-admin` — 管理后台