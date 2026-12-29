# KMP APK 发布台 — SPEC

## 规格状态与迁移范围

本规格以 Flutter 源项目 2026-12-29 的产品契约为基线。下方继承章节描述目标行为，不表示已全部实现；实际进度见 MIGRATION.md。当前交付平台为 macOS，Windows 实现及安装包验证延后。

## KMP 技术与架构约束（优先于继承章节的 Flutter 实现说明）

- Kotlin Multiplatform + Compose Multiplatform Desktop，桌面使用 JVM；共享 UI 与业务契约置于 commonMain，文件、系统交互和 JVM 库适配置于 jvmMain。
- UI 使用 MVI：View 派发 Intent → Store 顺序接收 → 纯 reducer 生成不可变 State → View 渲染。一次性通知通过 Effect 交付；文件和网络由 Store 协调服务执行，结果再进入状态流。
- 页面业务状态由 Store 持有；Tab 切换不销毁国内和 Google Play 发布上下文。弹窗输入也通过 Intent 更新，保存失败保留输入。
- 网络使用 Ktor Client，JSON 使用 kotlinx.serialization；Google Play 可采用官方 Java API 和授权库。市场签名使用成熟 JCA/库实现。
- APK/AAB 只解析包名、versionCode、versionName 和 Icon；ZIP 读取使用 JDK ZipFile，分别移植 APK AXML/ARSC 与 AAB protobuf 精简解析，不要求 Android SDK。
- 文件选择/保存通过平台适配层提供原生对话框；文件拖拽使用 Compose 拖拽 API。业务层只接收路径和结果。
- 持久化在独立 KMP 应用数据目录中保持原 JSON 字段/市场标识及导入导出格式，不直接修改 Flutter 应用的数据。首选项由 KMP 文件存储替代 shared_preferences；更新说明仍按包名隔离并持久化。
- 原 SPEC 的产品行为、市场协议、敏感字段分离及明文存储约束继续有效；Flutter/Dart 依赖、目录和测试命令仅为来源说明，不适用于本工程。
- 开发按阶段进行，必要时编译与针对性测试，日常不打安装包；线上发布操作需用户明确授权。每阶段交付后由用户执行提交。

## 阶段验收顺序

1. KMP 规格与 MVI 基础：State / Intent / Store / Effect，配置会话界面。
2. 配置与凭证：增删切换、持久化、校验、JSON 导入导出、文件对话框。
3. 文件拖拽与 APK/AAB 四项解析。
4. 国内市场状态查询、卡片、冷却与后台跳转。
5. 国内发布编排、任务进度、配置锁和说明持久化。
6. Google Play 独立查询与发布及不确定提交保护。
7. 实时日志卫星窗口、凭证指引、布局复刻与整体收尾。

---

## 继承的产品行为与市场契约

---
id: apk-market-requirements
type: goal-and-requirements
title: APK 应用市场上传工具需求与现有契约
status: draft
---

# APK 应用市场上传工具 — SPEC

> 目标平台:**仅 macOS**(Flutter desktop)。
> 用途:把 Android APK 上传/提交审核到 **华为、小米、OPPO、vivo、荣耀**，并通过独立 AAB 发布栏向 **Google Play** 保存草稿或提交发布；**应用宝**无可用 API，仅作为后台入口（不配置凭证、不可勾选，点击「后台」打开开发者后台）；按包名管理各市场凭证。

> 本文保留原有需求与接口契约，并按本次源码核查修正已发现的差异；不表示已验证市场线上 API。新增图谱结构及修订内容待人工审阅。架构入口：[apk-market-architecture](architecture.md)。

---

## 1. 范围与非目标

- **支持**:macOS 桌面应用；五个国内安卓市场（APK）及 Google Play（本工具仅接收 AAB）；腾讯应用宝仅提供后台入口（无 API，不配置凭证、不可勾选上传）。
- **不支持**:iOS / 魅族 / 应用宝自动发布（官方暂未开放 API）；Google Play 创建应用、商店资料管理以及已有发布的晋级、暂停、恢复不在工具范围内。
- **前置约束**:工具只负责"查询状态 / 传包 / 提审",不负责创建应用。**各市场均需先在对应网页后台手动创建应用并绑定包名**(vivo 官方有 API 创建应用能力,但本工具未接入)。首次使用某个包名前,用户需在各市场后台建好同名包名的应用。

---

## 2. 五大市场 API 能力矩阵

| 维度 | 华为 (Huawei AGC) | 小米 (Xiaomi) | OPPO | vivo | 荣耀 (Honor) |
|---|---|---|---|---|---|
| 官方文档 | AppGallery Connect Publishing API | 应用自动发布接口 | API 传包能力接入 | API 传包 | 荣耀应用市场 API 传包服务 |
| 鉴权方式 | clientId + clientSecret → OAuth2 access_token(`grant_type=client_credentials`) | userName(邮箱) + 公钥 + 私钥,生成 SIG(参数 MD5 → RSA 公钥加密,分段后转十六进制) | clientId + clientSecret → access_token(48h 有效,到期前 60s 刷新);业务请求带公共参数与 `api_sign`(HMAC-SHA256) | accessKey + accessSecret,HMAC-SHA256 `sign`(公共参数+业务参数按 ascii 排序拼串) | clientId + clientSecret → Bearer access_token |
| API 域名 | `https://connect-api.cloud.huawei.com/api` | `https://api.developer.xiaomi.com/devupload` | `https://oop-openapi-cn.heytapmobi.com` | `https://developer-api.vivo.com.cn/router/rest` | 鉴权 `https://iam.developer.honor.com`;业务 `https://appmarket-openapi-drcn.cloud.honor.com/openapi/v1/publish` |
| 每包名所需凭证 | clientId, clientSecret, appId | userName(邮箱), publicKey, privateKey(私钥/访问密码) | clientId(19 位), clientSecret(64 位) | accessKey, accessSecret | clientId, clientSecret |
| 是否需提前建应用 | 是 | 是 | 是(必须) | 是(工具未接入 API 创建) | 是(按包名查 appId) |
| **状态查询** | ✅ `app-info`(版本/审核状态/审核意见/更新时间/更新说明) | ◐ `dev/query` 仅返回线上版本;顶层 `updateVersion=false` 作为审核中信号;无审核意见、更新时间、更新说明 | ✅ `app/info`(版本/审核状态/审核意见/更新时间/更新说明) | ✅ `app.query.details`(版本/审核状态/审核意见/更新说明;时间字段接口常不返回) | ✅ `get-app-current-release`(版本/审核状态/审核意见)+ `get-app-detail`(补发布时间/版本特性) |
| **只上传不提审** | ✅ 传包与 `app-submit` 分离 | ❌ `/dev/push` 调用即进入更新流程 | ✅ 文件上传与 `app/upd` 发布提交分离 | ✅ `app.upload.apk.app` 返回流水号,`app.sync.update.app` 再提交 | ✅ 上传绑定与 `submit-audit` 分离 |
| 更新说明字段 | `app-language-info` 的 `newFeatures`(读取时取 `app-info` 的 `languages[].newFeatures`) | `appInfo.desc` | `update_desc` | `updateDesc`(5~200 字符,由接口校验) | `update-language-info` 的 `languageInfoList[].newFeature` |
| 更新时间来源 | `appInfo.updateTime` / `releaseTime` | 无(显示"更新时间未知") | `update_time`(中文日期格式,展示时统一格式) | 无稳定字段(`updateTime`/`scheOnlineTime`,常缺失) | `get-app-detail` 的 `publishInfo.releaseTime`(ISO 带时区) |
| 已知限制 | 需开发者级凭证,运营角色 403 | 不支持仅上传;不开放审核中版本/状态查询,仅能由 `updateVersion` 间接判断审核中,无审核中版本号 | 提交需先读取线上已有资料再替换 | 查询接口约 3 次/分钟限频;传包 ≤ 50 次/天 | 详情接口失败不影响主状态查询 |
| 网页后台跳转 | `https://developer.huawei.com/consumer/cn/service/josp/agc/index.html` | `https://dev.mi.com/` | `https://open.oppomobile.com/` | `https://dev.vivo.com.cn/` | `https://developer.honor.com/cn/` |

> 说明:凭证名称、接口路径以各市场官方最新文档为准;实现已按实测可用接口调整。

### 2.1 关键流程摘要

- **华为**:`oauth2/v1/token` 取 token → 查询 `publish/v2/app-info`;上传:`publish/v2/upload-url/for-obs`(带 appId/fileName/contentLength/sha256/releaseType=1)取 `urlInfo.url` + `urlInfo.objectId` + `urlInfo.headers` → `PUT` 上传(携带返回的 headers，显式设置 Content-Length 并将 Content-Type 设为 application/octet-stream)→ `PUT publish/v2/app-file-info`(body `{"fileType":5,"files":[{"fileName","fileDestUrl":objectId}]}` 绑定软件包;方法必须 PUT，用 POST 会 404，并校验返回 `ret.code`);提审:有更新说明时先 `PUT publish/v2/app-language-info`(body `{"lang":"zh-CN","newFeatures":更新说明}`) → `POST publish/v2/app-submit`(遇返回码 204144735 文件安全检测中时每 15 秒重试，上限约 2 分钟)。返回的 `ret` 可能是对象或 JSON 字符串、`code` 可能是数字或字符串，解析需兼容。未调用编译状态接口。
- **小米**:`/dev/query`:`RequestData`(userName/packageName)+ `SIG` 表单 POST 查询线上版本;有 `packageInfo` 且 `updateVersion!=false` 时为已上架，`updateVersion=false` 时映射为审核中（审核期间不允许再次更新版本）；官方 FAQ 明确不开放审核中版本/状态查询，因此无审核中版本号、审核意见、更新时间、更新说明;`/dev/push`:`RequestData`(userName/appInfo/synchroType=1,更新说明放 appInfo.desc)+ `apk` 附件 + `SIG`,响应 `result=0` 视为成功(非 0 为失败并透出 `message`),调用即提交审核。SIG 明文超过单块上限时按密钥长度分段(1024 位 117 字节 / 2048 位 245 字节)RSA PKCS#1 v1.5 加密后拼接;`submitReview` 为空操作直接返回成功。
- **OPPO**:`developer/v1/token` 取 token → `resource/v1/app/info` 查询;上传:`resource/v1/upload/get-upload-url` 取 upload_url + 一次性 sign → `multipart`(type=apk/sign/file)上传得 fileUrl;提交:`resource/v1/app/upd`(先从 app/info 拷贝线上已有资料字段,再替换 version_code/apk_url/update_desc 等,表单提交并带 api_sign)。
- **vivo**:统一网关以表单方式 POST,公共参数 method/access_key/timestamp/format/v=1.0/sign_method=hmac/target_app_key=developer,响应为纯文本需手动解码 JSON;查询 `app.query.details`;上传 `app.upload.apk.app`(multipart,`file` 不参与签名)返回 serialnumber;提交 `app.sync.update.app`(apk=流水号,fileMd5,versionCode,onlineType=1,updateDesc)。
- **荣耀**:`iam.developer.honor.com/auth/token` 取 token → `get-app-id?pkgName=` 查 appId → `get-app-current-release` 查当前版本与审核状态 → `get-app-detail` 补充 `publishInfo.releaseTime` 与 `languageInfo`(优先 zh-CN)的 `newFeature`(失败吞掉);上传:`get-file-upload-url`(fileName/fileType=100/fileSize/fileSha256)取 objectId → `file-upload` multipart → `update-file-info` 绑定;提审:先 `get-app-detail` 后局部更新 `update-language-info` 写 newFeature(仅当填写更新说明)→ `submit-audit`(releaseType=1)。

---

### 2.2 Google Play

- 使用 Google Play Android Developer API v3，通过服务账号 JSON 授权；需在 Google Cloud 启用 API，在 Play Console 授予相应应用/轨道权限，完成必要应用资料和首次发布准备。
- 固定发布到正式版 `production`，不提供轨道、更新说明语言（固定 `zh-CN`）或分阶段发布方式选择；本工具用于应用资料已就绪后的发布提效。
- Google Play 栏独立选择 AAB、填写更新说明和选择模式。仅上传会保存正式版草稿；发布提交正式版全量版本，提交前确认包名、文件与轨道。发布版本名称默认取本地解析的 AAB 版本名（缺失时用上传返回的 versionCode），不提供单独输入。
- 草稿发布可被新上传替换；已有进行中或暂停发布时拒绝自动覆盖；已有变更正在审核时拒绝取消原审核。提交结果不明时锁定再次发布，须先在 Console 核实并显式解除锁定；不自动重试或改为跳过审核。
- 状态卡片展示正式版轨道的原始 release 状态，不把 `completed` 等同审核通过/已上架，也不把 `inProgress` 等同审核中；存在草稿/进行中/暂停发布时优先展示该发布的信息。缺少时间/审核结论时不编造，实际可用情况以 Play Console 为准。
- 选择 AAB 后在本地解析并展示应用图标、文件名、大小、包名、versionName、versionCode；解析失败或包名与当前配置不一致时告警（不阻断）。解析基于 AAB 的 protobuf manifest 与 `base/resources.pb`，详见 §6.2。上传前仍只校验扩展名及基础 ZIP 结构，包名与版本最终由 Google 校验，轨道使用上传返回的 versionCode；该校验不等于验证签名或任意 AAB 的完整有效性。
- API commit 可能一并送审 Console 中待审的其他变更；操作期间勿在其他客户端或 Console 修改应用。后台入口为 `https://play.google.com/console/`，接入文档为 `https://developers.google.com/android-publisher/getting_started`。

## 3. 功能需求映射

### a. 配置式(按包名管理凭证)
- 以 **包名(packageName)** 为顶层维度,一个包名下挂载 6 个支持 API 的市场各自的凭证字段(见 §2 凭证列);应用宝无凭证字段。另有可选的应用名(displayName)便于识别。
- **无显式启用开关**:按必填字段完整性自动判定状态——`未配置`(全空)/ `待完善`(部分填写)/ `已配置`(必填齐全);仅"已配置"的市场可勾选上传。
- 凭证本地持久化;标题栏下拉菜单切换应用配置、新增配置、删除配置。
- 每张市场卡片右上角「配置」打开凭证弹窗:字段表单(密钥类掩码可切换显示)、内嵌"官方文档"链接、凭证获取步骤、避坑提示;留空保存即清除该市场凭证。
- 字段校验与清洗:
  - 小米「小米账号」必须为邮箱格式(非手机号);
  - 小米「公钥」支持直接拖入 `.cer`/DER/PEM 文件自动解析,保存前统一规范化为标准 PEM(容错头尾残缺/粘连/base64 容错);粘贴内容非法时保存前报错;
  - 小米「私钥」保存前去除误粘贴的换行/制表符;
  - Google Play「服务账号 JSON」保存前校验为 `service_account` 类型、含邮箱与私钥且未篡改授权地址;配置弹窗内可直接导入 JSON 文件，解析有效时展示其中的 `client_email` 及到 Play Console 邀请授权的提示;
  - 存在已填写字段但必填不全时禁止保存并提示缺失项。
- **配置导入/导出**:单包 JSON 文件(导出写 `version: 1`,含 `profile.packageName/displayName/markets.<market>.fields`),含各市场敏感字段(明文,导出提示妥善保管);导入时忽略未知市场/未知字段，同名包已存在时询问是否覆盖。导出保存窗口默认定位上次导出目录，写入后回读校验内容，校验不一致时报错而非提示成功。当前解码器不检查版本值，具体接受边界见 [apk-market-storage](lib/storage/SPEC.md)。
- **安全说明**:敏感字段当前落在本机沙盒 support 目录的独立文件(`market_credentials.json`),与明文 `app_profiles.json` 分离存放,但**未加密**。原因:内部工具未做正式开发者签名,macOS App Sandbox 下 Keychain 直接报 -34018;`pubspec.yaml` 中保留了 `flutter_secure_storage` 依赖,后续正式签名后可切回 Keychain。

### b. 读取展示(分市场最新状态)
- 对当前包名,并发查询各市场(凭证齐全才查询);状态为:版本号、更新时间、审核状态、更新说明、审核意见、错误信息;分卡片展示。
- 卡片首行「当前版本 + versionName(versionCode) + 状态 pill(右对齐)」(小米审核中时版本标签改为「线上版本」);第二行更新时间;更新时间统一格式化为 `yyyy-MM-dd HH:mm:ss`(兼容 ISO 带时区与 OPPO 中文日期),缺失时显示"更新时间未知";更新说明/审核意见最多两行展示,点击弹窗查看全文并支持"一键复制"。
- 查询失败时展示错误摘要(最多 3 行),点击弹窗查看完整错误并"一键复制"。
- **刷新策略**:全局刷新按钮 + 单卡片刷新按钮;单市场/全部刷新有 5 秒冷却(期间提示"刷新过于频繁，请 5 秒后再试");切换配置、保存配置、导入、删除配置后自动强制刷新全部。
- 国内市场状态映射为统一枚举 `ReviewStatus`:unknown / notFound / reviewing / approved / rejected / published / draft。
- 各市场差异:
  - **小米**:通过 `/dev/query` 查询线上版本,有 `packageInfo` 显示"已上架";`updateVersion=false` 映射为"审核中";否则"未上架/未创建";无更新时间、无更新说明/审核意见。审核中时卡片版本标签显示"线上版本",并在时间行下方以警告色提示"小米接口不返回审核中版本，此版本号为线上版本，审核版本请到后台手动核实"。
  - **vivo/小米**:无更新时间接口字段,显示"更新时间未知";
  - **荣耀**:时间与更新说明由 `get-app-detail` 补充;
  - 若某市场官方不支持查询时回退显示"不支持 API 查询,请前往后台"(当前五市场均开启查询)。

### c. 上传并审核
- 拖拽 APK 文件到窗口指定区域(也支持点击选择);已有 APK 时可再次拖入替换，文件选择器记住上次选择目录。此栏仅支持 `.apk`，拖拽优先选首个 APK；没有 APK 时提示 AAB 使用下方 Google Play 栏，不传给国内市场。
- 解析并展示:图标、文件名、大小、versionName、versionCode、包名;解析失败或包名与当前配置不一致时给出告警(不阻断上传)。
- 更新说明输入框(选填,多行,不限制长度,由各市场接口校验);输入即按包名持久化到 `shared_preferences`，切换应用或重启后自动回显。
- 市场多选:仅凭证齐全且符合当前模式的市场可选;提供一个动态「全选 / 反选」按钮：未全选时执行全选，已全选时执行反选；默认勾选全部已配置市场(仅上传模式过滤小米)。
- 模式切换「上传并提交审核 / 仅上传不提审」(记住上次选择);点击主按钮并发执行各市场流程,逐市场展示上传/提交进度与最终结果,完成后自动刷新状态。

### d. 只上传、不提交审核
- 模式切换为"仅上传不提审"(开关状态持久化到 shared_preferences)。
- 支持市场:华为、OPPO、vivo、荣耀(接口层面上传与提审分离)。
- **不支持市场:小米** → 该模式下小米卡片置灰并提示"该市场不支持仅上传",已勾选的小米会被自动移除。
- 用途:一键把包装进各市场后台草稿,用户再手动补充资质/资料后自行提审。

### e. 每市场跳转 Web
- 每张市场卡片右上角提供「后台」按钮,用 `url_launcher` 打开对应管理页面(见 §2 跳转列);应用宝后台地址为 `https://app.open.qq.com/`。
- 凭证弹窗提供「官方文档」按钮打开该市场凭证获取文档。

### f. 会话内实时日志（KMP 修订）

- 标题栏「日志」打开独立卫星窗口；关闭窗口不影响主窗口和正在运行的任务，再次打开显示当前会话日志。
- 日志仅保留在进程内存，最多 2000 条，每条摘要最多 2000 字符；退出应用清除，不落盘、不提供 ZIP 或文件导出。
- 窗口实时更新，支持跟随最新、暂停跟随、文本选择复制和清空。
- 记录国内市场查询开始/结果、上传与提审阶段、Google Play 轨道/模式/versionCode/安全结果摘要。不得记录服务账号 JSON、私钥、token、签名、认证断言或完整 HTTP 请求/响应载荷；邮箱和手机号附加遮蔽。
- 继承章节中关于日志文件、日志导出、日志目录首选项与 Dart logger 的描述由本节替代。

---

## 4. 数据模型

```
AppProfile {
  packageName: String        // 唯一键
  displayName: String        // 应用名(可空,便于识别)
  markets: Map<MarketType, MarketCredential>
}

MarketCredential {
  type: MarketType
  fields: Map<String, String>   // 加载时已合并明文与敏感字段
  // 派生属性: isConfigured(必填齐全) / isIncomplete(部分填写)
  //           / missingRequiredLabels / hasAnyValue
  //  华为: clientId, clientSecret, appId
  //  小米: userName, publicKey, privateKey
  //  OPPO: clientId, clientSecret
  //  vivo: accessKey, accessSecret
  //  荣耀: clientId, clientSecret
  //  Google Play: serviceAccountJson（完整敏感 JSON）
}

MarketInfo / CredentialFieldSpec {   // 各市场元信息
  displayName, fields(key/label/required/secret/multiline/fileDrop/email/hint),
  supportsStatusQuery, supportsUploadOnly, consoleUrlBuilder,
  guideUrl, guideSteps, guidePitfalls
}

MarketType { huawei, xiaomi, oppo, vivo, honor, googlePlay }

ApkInfo { filePath, fileName, size,
          packageName, versionCode, versionName,
          md5, sha256, parseFailed,
          iconBytes, iconBackgroundColor }

ApkStatus { market, ok, versionName, versionCode,
            status: ReviewStatus?, rawStatus, updatedAt, auditOpinion,
            updateDesc, error }

ReviewStatus { unknown, notFound, reviewing, approved, rejected, published, draft }

UploadTask { market, state: idle|uploading|uploaded|submitting|success|failed,
             message, progress }
UploadMode { uploadAndSubmit, uploadOnly }

UploadResult { ok, refId, extra: Map<String,String>, error }
SubmitResult { ok, error }
```

---

## 5. 持久化方案

- **配置(非敏感)**:`path_provider` 定位 macOS Application Support 目录,存 JSON(`app_profiles.json`),记录包名列表、应用名与各市场非敏感字段。
- **敏感凭证**:独立文件 `market_credentials.json`(同在 Application Support 目录,按包名/市场组织),首次加载时与明文字段合并;**当前为明文存储,未走 Keychain**(原因见 §3.a 安全说明)。配置文件导入/导出为单独的单包 JSON,格式见 §3.a。
- **轻量首选项**:`shared_preferences` 存 `last_selected_package`、国内市场 `upload_only`、`last_apk_dir`、Google Play 独立的 `last_aab_dir`、导出目录 `last_export_dir` 与 `last_log_export_dir`、按包名的更新说明 `update_desc_<packageName>`（国内）与 `google_play_notes_<packageName>`（Google Play）；不持久化文件与 Google Play 上传模式。
- **运行日志**:仅会话内存，使用独立实时日志窗口，不落盘、不导出。

---

## 6. 技术栈与依赖(Flutter / Dart)

| 能力 | 依赖 |
|---|---|
| HTTP 请求 | `dio`(connect 20s / receive 120s;拦截器挂日志脱敏,便于各市场签名/token 注入) |
| 状态管理 | `flutter_riverpod`(StateNotifier) |
| 文件拖放(桌面) | `desktop_drop`(macOS 独立拖拽 APK/AAB；配置弹窗拖入小米公钥文件) |
| 文件选择/保存 | `file_picker`(选择 APK/AAB、导入服务账号与应用配置 JSON、导出配置/日志) |
| 打开网页 | `url_launcher`(后台与官方文档) |
| 路径/配置存储 | `path_provider` + 手写 JSON |
| 轻量首选项 | `shared_preferences` |
| 敏感凭证存储 | 当前自定义 `SecretStore` 写独立 JSON 文件;`flutter_secure_storage` 已引入未启用(待正式签名后切回 Keychain) |
| 哈希(MD5 / SHA256) | `crypto` |
| RSA 公钥解析与加密(小米) | `pointycastle`(RSA/NONE/PKCS1Padding)+ `asn1lib` |
| 压缩/解压 | `archive`(APK 解 zip、日志 zip 打包) |
| APK 元信息解析 | **纯 Dart 自研**:`archive` 打开 APK → 解析二进制 `AndroidManifest.xml`(最小 AXML reader),详见 §6.1 |
| AAB 元信息解析 | **纯 Dart 自研**:`archive` 打开 AAB → 解析 protobuf `base/manifest/AndroidManifest.xml` 与 `base/resources.pb`,详见 §6.1 |
| 包格式 | 国内市场仅 APK；Google Play 独立栏仅 AAB |
| Google Play | `googleapis` + `googleapis_auth` + `http`（官方 Dart SDK 与服务账号授权） |
| UI | Flutter Material + 自定义主题/组件(`theme.dart`/`widgets.dart`);`pubspec.yaml` 中的 `material_ui` 未实际使用 |
| 市场 Logo | `flutter_svg` 渲染内置白色官方品牌图形(`assets/markets/*.svg`,取自 simple-icons CC0),叠在品牌色圆角方块上 |

### 6.1 APK 解析方案(已定)

- **纯 Dart、无需外部 SDK/命令行工具**:依赖 Dart 包，不依赖 Android SDK / `aapt2` / `apkanalyzer`(内部 macOS 工具不应要求装 SDK)。
- 流程:`archive` 将 APK 当 zip 打开 → 读取 `AndroidManifest.xml`(二进制 AXML)→ 自研最小 AXML 解析器,只取 `<manifest>` 根节点三属性:
  - `package`(字符串池 index)
  - `android:versionCode`(`TYPE_INT_DEC` 内联 4 字节)
  - `android:versionName`(字符串池 index)
- **图标解析**:`axml_reader` 兼取 `<application android:icon>` 引用 → `arsc_resolver` 解析 `resources.arsc` 得到各配置下的文件路径 → 取最高密度位图(PNG/WebP/JPEG,支持 adaptive-icon XML 取 foreground 与 background 色);解析失败时回退按常见图标文件名(`ic_launcher` 等)扫描,仍失败则不展示图标(保留默认占位)。
- 这三项均为 manifest 根标签内联值,元信息解析本身无需 `resources.arsc`,仅图标解析依赖资源表,实现有界可靠。
- 文件:`services/axml_reader.dart`(StringPool + 头部 + 元素属性遍历,注意小端字节序)、`services/arsc_resolver.dart`、`services/apk_icon_extractor.dart`。
- **兜底**:解析失败置 `parseFailed=true`,卡片提示"AndroidManifest 解析失败，请手动核对包名与版本信息";**手填编辑 UI 暂未实现**。
- 哈希(`crypto`):`md5`(小米/vivo/OPPO 校验用)、`sha256`(华为/荣耀上传地址用),上传前对 APK 文件流式计算(编排器统一预计算一次复用)。

### 6.2 AAB 解析方案

- AAB 同样是 zip，但 `base/manifest/AndroidManifest.xml`、资源 XML（如 adaptive-icon）是 aapt2 的 protobuf `XmlNode`，资源表是 `base/resources.pb`（`ResourceTable` proto），与 APK 的二进制 AXML / `resources.arsc` 完全不同，因此不复用 APK 解析器。
- 自研极简 protobuf wire-format 遍历器，仅解析包体所需字段：manifest 取 `package`、`versionCode`、`versionName`、`<application android:icon>`；`resources.pb` 按资源 ID 或名称解析图标候选文件与颜色；图标选取规则（最高密度位图、adaptive-icon 的 foreground/background，失败后按 `base/res/` 常见图标文件名兜底）与 APK 一致。
- 文件：`services/aab_manifest_reader.dart`、`services/aab_resource_table.dart`、`services/aab_inspector.dart`；解析失败置 `parseFailed=true`（不阻断发布），本地 versionCode 仅用于核对，轨道最终使用 Play 返回的 versionCode。

---

## 7. 架构与目录结构

架构决策、模块职责及跨模块依赖见 [apk-market-architecture](architecture.md)；下列目录摘要仅作源码导航。

```
assets/
  markets/                       // 国内五市场官方品牌 Logo SVG；Google Play 使用通用播放图标
lib/
  main.dart                      // 初始化 SharedPreferences + ProviderScope
  app.dart                       // MaterialApp / 主题 / 入口 HomePage
  app_state.dart                 // 全局 UI 状态快照(AppState)
  models/
    app_profile.dart
    market_credential.dart
    market_type.dart             // 各市场元信息；kApkMarkets 与 kAllMarkets 隔离发布目标；supportsApi 标记无 API 市场
    apk_info.dart
    apk_status.dart              // ReviewStatus + ApkStatus
    upload_task.dart             // UploadState / UploadMode / UploadTask
    google_play_release.dart     // Google Play 发布选项/轨道状态/结果模型
  storage/
    profile_repository.dart      // app_profiles.json + 聚合 SecretStore
    secret_store.dart            // market_credentials.json(敏感字段当前明文文件)
    profile_transfer.dart        // 单包配置 JSON 导入/导出编解码
  markets/
    market_client.dart           // 抽象接口 + UploadResult/SubmitResult + 日志拦截器与脱敏
    market_client_factory.dart   // createMarketClient（仅国内市场）
    google_play_publisher.dart   // 独立官方 SDK、edit 生命周期、AAB 发布
    hash_util.dart               // 文件 MD5/SHA256
    huawei_client.dart
    xiaomi_client.dart
    oppo_client.dart
    vivo_client.dart
    honor_client.dart
    signing/
      xiaomi_signer.dart         // SIG 生成、公钥/证书解析规范化、分段 RSA 加密
      vivo_signer.dart           // HMAC-SHA256 签名
  services/
    apk_inspector.dart           // 解析包体(archive + 自研 AXML + 图标)+ 摘要计算
    axml_reader.dart             // 二进制 AndroidManifest.xml / 资源 XML 最小解析
    arsc_resolver.dart           // resources.arsc 最小解析(资源 ID → 文件路径/颜色)
    apk_icon_extractor.dart      // 从 APK 提取 launcher 图标(含 adaptive-icon 与兜底扫描)
    aab_inspector.dart           // AAB 包体解析(protobuf manifest + resources.pb + 图标)
    aab_manifest_reader.dart     // protobuf wire 遍历 + AAB XmlNode/manifest 解析
    aab_resource_table.dart      // AAB resources.pb 最小解析(资源引用 → 文件路径/颜色)
    upload_orchestrator.dart     // 并发编排:上传 -> (可选)提审,逐市场回调
    app_logger.dart              // 按日期分文件日志 + zip 导出
  providers/
    app_controller.dart          // 共享配置 CRUD/配置锁；国内刷新/选择 APK/上传
    google_play_controller.dart  // 独立 AAB 用例；按应用/轨道隔离查询与任务
  ui/
    home_page.dart               // 标题栏 + 无配置空态 + 左右两栏主界面
    upload_panel.dart            // APK 拖拽/信息/更新说明/市场多选/模式/进度
    google_play_panel.dart       // 独立 AAB 文件/更新说明/模式/提交确认（固定 production 与 zh-CN）
    market_status_card.dart      // 单市场状态卡片(版本/pill/时间/详情/错误弹窗)
    market_credential_dialog.dart// 凭证配置弹窗(字段 + 指引 + 避坑 + 官方文档)
    profile_add_dialog.dart      // 新增应用配置弹窗
    profile_transfer_actions.dart// 标题栏 导入/导出 配置
    log_export_action.dart       // 标题栏 日志 导出
    export_file.dart             // 导出目录记忆与写入后回读校验
    theme.dart / widgets.dart    // 颜色/主题/通用组件
test/                            // 单测/组件测；验证边界见 §12
```

### 7.1 国内市场 MarketClient 抽象

```dart
abstract class MarketClient {
  MarketClient(this.credential, {required this.packageName, Dio? dio});

  MarketType get type;
  bool get supportsStatusQuery;      // 当前五市场均为 true(小米仅线上版本)
  bool get supportsUploadOnly;       // 小米=false
  Future<ApkStatus> queryStatus();   // 版本/时间/审核状态/审核意见/更新说明
  Future<UploadResult> uploadApk(ApkInfo apk, {String? updateDesc});
  Future<SubmitResult> submitReview({String? updateDesc, UploadResult? upload});
  String buildWebConsoleUrl();       // 跳转后台(带包名定位)
}
```

- 默认 `Dio` 由基类创建(非测试环境挂脱敏日志拦截器),测试可注入自定义 `dio`。
- 统一接口让"上传并审核 / 仅上传"两条路径复用同一批客户端,差异由 `supportsUploadOnly` 驱动的 UI 与编排器判断(小米不支持仅上传时,其上传流程后仍视为已提交)。
- 各客户端实例按需创建,内部缓存本次会话的 token / appId。

---

## 8. 核心交互流程

### 8.1 上传并审核
```
选择配置(默认上次选中,首次为列表第一个,自动刷新状态)
  -> 拖入/选择 APK -> ApkInspector 解析(packageName/version/图标；摘要在上传前统一补算)
  -> 展示元信息,包名与配置不一致时告警(不阻断)
  -> 默认勾选已配置市场 + 填更新说明(可选)
  -> 上传并提交审核:对每个勾选市场并发 uploadApk -> submitReview
  -> 逐市场展示进度/结果,完成后强制刷新各市场状态
```

### 8.2 仅上传
```
同上,但对每个市场只执行 uploadApk,跳过 submitReview,
结果为"已上传(未提交审核)";
小米在该模式下不可勾选(已勾选会被移除)。
```

### 8.3 上传注意
- 华为/荣耀需先算 APK 的 sha256 再调"获取上传地址";华为 PUT 上传时携带接口返回的 header，但将 `Content-Type` 覆盖为 `application/octet-stream`;华为绑定文件用 `PUT app-file-info`(body `{"fileType":5,"files":[{"fileName","fileDestUrl":objectId}]}`)，提审遇 `app-submit` 返回 204144735 时自动重试。
- 荣耀上传返回 objectId 后需 `update-file-info` 绑定;提审写 newFeature 需先取详情再局部更新。
- OPPO 发布接口要求完整资料,提交前先 `app/info` 读取线上已有资料并拷贝;上传时 multipart 带一次性 sign。
- vivo 上传 `file` 字段不参与签名;提审时 `onlineType` 固定 1(实时上架);各接口响应为纯文本,需手动解码 JSON;vivo 查询限频(约 3 次/分钟)。
- 小米 SIG 明文按密钥长度分段加密;账号为邮箱,私钥/密码错误(-20014)见避坑提示。
- 上传失败返回可读错误;编排器只对抛出异常中包含 `SocketException` / `Failed host` 的文本转换为"网络错误:无法连接市场接口(检查网络/代理)"，客户端返回的失败和其他异常仍保留其错误信息。

---

## 9. UI 布局(macOS)

- **标题栏**:左起品牌标 + 配置切换下拉(展示应用名/包名、`x / 6 个市场已配置`（分母仅统计支持 API 的市场）、`n 个市场待补全` pill;下拉内切换配置、删除配置、新增应用配置) + 右侧「导入」「导出」「日志」按钮。
- **无配置空态**:提示"还没有应用配置",提供「新增配置」「导入配置」。
- **有配置时两栏**(左栏宽 400/460 随窗口宽度):
  - **左栏**:「市场状态」标题 +「刷新」按钮;按当前 Tab 展示市场状态卡片：国内市场为华为/小米/OPPO/vivo/荣耀/应用宝，Google Play 为单独一张卡片。
  - **卡片**:顶部市场标识 + 名称 + 右上角「配置」「后台」「刷新」;内容区显示状态 pill 与详情:
    - 已配置且查询成功:首行当前版本 + 状态 pill(右对齐);第二行更新时间;其下可附更新说明、审核意见(两行截断,点击弹窗复制);
    - 未配置/待完善/待刷新/查询失败各展示对应提示,错误可点击弹窗复制。
    - 无 API 市场(应用宝):顶部保留「配置」「后台」,不展示刷新按钮;内容区显示「仅支持后台」与说明文案,不参与状态查询与刷新。
  - **国内市场 Tab 右栏**:「发布 APK」标题;拖拽/点击选择 APK 区域;APK 信息卡(解析出的应用图标(无则默认图标)/文件名/大小/版本、包名/versionName/versionCode、解析失败与包名不一致告警、更换/移除);更新说明输入框;发布市场选择(整项高亮选中，不显示复选框；全选/反选共用一个动态按钮,凭证不全置灰,仅上传模式下小米置灰并提示,发布市场选择区不展示应用宝（左侧保留后台入口）);模式切换(上传并提交审核 / 仅上传不提审)与主操作按钮;上传进度区(逐市场状态与错误)。
- **配置弹窗（KMP 界面修订）**:使用小圆角双栏弹窗，左侧动态字段表单、右侧获取步骤与避坑说明，底部固定保存/取消；完整继承源项目六市场引导与文档链接。按市场动态渲染字段表单;敏感字段掩码与显隐切换;小米公钥支持拖入文件;底部含官方文档按钮、凭证获取步骤、避坑提示。无 API 市场(应用宝)不展示字段与保存按钮,仅展示说明文案与「打开后台」「关闭」按钮。Google Play 弹窗提供「导入服务账号 JSON」按钮并在解析有效后显示服务账号邮箱提示。

---

应用工具栏下方为「国内市场 / Google Play」顶部 Tab；body 分别展示该组市场的状态配置与发布面板，不再上下堆叠。切换 Tab 保持两页挂载，保留文件、更新说明、市场勾选、上传模式、滚动位置、任务进度与结果，不中断上传。隐藏页不接收拖入文件。任一发布进行中仍允许切换 Tab，但禁止切换、删除或覆盖应用配置；两页可以针对同一固定应用分别执行，不共享发布事务。这是会话内保留，不承诺退出应用后的表单恢复；ruStore 不在当前实现范围内。

## 10. 校验与错误处理

- 国内 APK 包名一致性:解析出的包包名与当前配置不一致时**仅告警**,不阻断上传(仍上传到当前配置的市场);解析失败只提示核对元信息。
- 凭证完整性:必填字段未填 → 卡片显示"未配置/待完善",不可勾选上传;已配置字段不足时保存配置给出缺失项提示;配置不全时查询结果为"缺少凭证：xxx"或"未配置"。
- 更新说明:选填,前端不做长度校验,由各市场接口判定(如 vivo 5~200);失败原因展示在对应市场进度中。
- 刷新冷却:单市场/全部刷新 5 秒防抖,国内市场冷却期内提示用户；Google Play 冷却期内忽略重复请求。
- Token 处理:OPPO token 缓存至过期前 60s 自动重取;华为/荣耀 token 与荣耀 appId 在单客户端实例内缓存(查询/上传过程中复用,重新创建客户端会重新获取)。
- 角色/权限错误:华为 403 明确提示"请确认使用开发者级凭证创建的 API 客户端(项目保持 N/A、角色含管理员/APP管理员)";OPPO Client ID 长度错误回显当前位数并给出获取路径提示;小米 -20014 在配置弹窗避坑提示中给出排查步骤;Google Play 403 提示排查服务账号邀请/应用授权/Cloud 项目关联，配置弹窗避坑提示给出「权限不足」逐步排查与指引。
- 网络代理:华为/荣耀接口可能被公司代理拦截(仅返回 Forbidden),查询失败详情弹窗可一键复制完整错误便于排查。
- 日志:写文件失败静默,不影响主流程;请求/响应载荷按 §3.f 的规则脱敏并截断，不保证所有秘密字段均被识别。

---

## 11. 已知限制

1. **小米状态查询仅线上版本** → 无审核中版本号/审核意见/更新时间/更新说明;`updateVersion=false` 仅作审核中信号,审核中时版本号是线上版本,需到后台手动核实。
2. **vivo 无更新时间字段**(接口常不返回 `updateTime`/`scheOnlineTime`)→ 卡片显示"更新时间未知"。
3. **小米无"只上传不提审"** → 仅上传模式下置灰禁用。
4. **各市场均需先在网页后台建应用并绑定包名** → vivo 虽有官方 API 创建能力,本工具未接入;荣耀未建应用时按包名查 appId 会提示先创建。
5. **敏感凭证明文落盘**(沙盒 support 目录独立文件),因内部构建未正式签名无法使用 Keychain;后续正式签名后可切回 `flutter_secure_storage`。
6. **未实现项**:更新说明前端长度校验、APK 解析失败手填 versionName/versionCode 的 UI、Google Play 多语言更新说明(固定 `zh-CN`;发布面板不提供轨道/语言/分阶段选择)、定时上架(onlineType 固定实时上架)、vivo API 创建应用。
7. 各市场接口路径/字段随平台迭代变化;荣耀已通过 `get-app-detail` 补充发布时间与更新说明。
8. ~~APK 解析选型~~ **已定**:纯 Dart 自研最小 AXML 解析(见 §6.1)。
9. **AAB** 仅由独立 Google Play 发布栏处理，不复用 APK AXML 解析器或国内市场编排器；其本地元信息/图标解析使用独立的 protobuf 解析器（见 §6.2）。

---

## 12. 验证边界

- 测试入口为 `flutter test`；本地模拟测试及编译不等于市场线上联调，不保留历史用例数量/全绿声明作为当前验证结论。
- 现有测试涉及市场查询映射、凭证与配置迁移、组件展示、日志文件/zip、APK 图标与 AAB protobuf 解析等；国内五市场客户端测试主要验证查询，不代表已覆盖完整上传/提审链路。Google Play 模拟 HTTP 测试覆盖 edit 查询/清理、AAB 上传、正式版草稿与全量提交、冲突和不确定提交保护（发布器保留通用轨道/分阶段参数测试）；没有验证真实账号权限、审核或线上上架。日志文件测试也不等于 HTTP 脱敏规则已获验证。
- 文档图谱以 [apk-market-architecture](architecture.md) 为架构入口，各模块记录实际边界和已知实现限制；草稿状态不代表新增产品承诺。


## KMP 界面选中样式补充

市场图标使用 20dp 徽标/14dp 品牌图形，接近标题文字高度；发布市场与国内发布模式均以整项边框和浅色背景表示选中，不显示复选框/单选框控件，保留多选/单选无障碍语义。发布期间禁止更改选项。


## 配置选择与布局补充

配置工具栏打开应用配置 Dialog，逐项展示应用名、包名、配置计数及选中状态；每个条目有独立删除按钮，确认对话框固定对应包名。删除非当前应用不改变当前选择，删除当前应用后选择剩余首项；发布期间禁止配置变更。替代继承章节的配置下拉菜单方案。
布局收紧上下间隔与控件最小高度，空白更新说明/审核意见不展示，右侧包选择和说明区域保持紧凑。


## 发布操作行与视觉层级

国内发布模式与执行按钮位于同一操作行：左侧两项模式高亮选择，右侧「开始发布」按钮；禁用、运行中及模式行为保持一致。沿用现有工具栏/双Tab/两栏布局，使用低饱和蓝灰、浅色选中底与轻边框，统一标题/正文/辅助信息字号及分组间距。


## 文件拖拽反馈

文件悬停在当前可用拖拽目标时，APK/AAB 区域显示浅蓝背景、蓝色边框和松开提示；已有文件时提示替换。小米公钥输入框同样提供悬停反馈。离开、拖拽结束或放下后恢复；发布期间对应包体区域禁用。文件扩展名仍在放下后按既有规则校验。


## 应用品牌

KMP 展示名称与 macOS 安装包名称统一为「APK 发布台」，直接复用 Flutter 的 AppIcon PNG/ICNS，应用窗口、Dock 与工具栏使用相同图标。KMP bundle ID 为 com.example.apkmarketuploader.kmp，与 Flutter 应用区分。


## 后台批量打开与稳定刷新

市场状态标题行在刷新按钮左侧提供「全部后台」：国内页依次打开华为、小米、OPPO、vivo、荣耀及应用宝；Google Play 页打开对应 Console，不自动执行登录或发布操作。卡片配置/后台/刷新增加轻量矢量图标。
APK/AAB 拖拽区域在空态、文件解析完成及悬停时保持180dp固定高度。市场刷新保留已有内容与错误，不插入进度条；加载仅在对应刷新按钮内以固定尺寸指示器呈现，全局刷新按钮显示聚合加载状态。

发布模式视觉采用统一浅灰底分段控件，选中项白底与轻阴影；保留单选语义与发布禁用行为。市场多选项继续沿用浅色底与边框高亮。
