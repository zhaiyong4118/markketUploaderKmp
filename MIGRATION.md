# KMP 迁移记录

当前目标为 macOS；Windows 延后。需求依据为源项目 SPEC.md（2026-12-29 读取）。

## MVI

UI → AppIntent → AppStore → reduce(previousState, intent) → StateFlow<AppState> → UI；一次性通知由 AppEffect Channel 交付。
AppState 是不可变快照，reducer 为纯函数。后续文件与网络操作由 Store 执行，再派发结果 Intent；界面不直接调用业务服务。

## 进度

- 已建立：Compose 桌面工程、MVI 状态/意图/reducer、应用配置新增与选择的会话内界面、国内/Google Play Tab。
- 待移植：配置与凭证持久化、导入导出、文件交互、APK/AAB 四项解析、市场客户端、日志、发布编排。
- 当前新增配置只保留在内存，尚未达到源 SPEC 的重启恢复要求。
- 第一阶段包含 KMP SPEC、Store/Effect 和受 State 管理的配置弹窗；保存校验失败保留输入。

## 最新源契约

- 华为绑定包为 PUT app-file-info，校验 ret（对象/JSON 字符串、数字/字符串 code）；提审遇 204144735 每 15 秒重试，上限约两分钟；更新说明字段为 newFeatures。
- 小米 updateVersion=false 映射审核中；显示线上版本并提示后台核实审核版本。
- 国内及 Google Play 更新说明均按包名持久化。

基线已由用户提交：a542c0f。后续阶段交付提交命令，由用户执行。

阶段一验证：执行离线 Kotlin JVM 编译；未运行测试、未打包。

## 阶段二进行中

已接通配置仓库接口、IO 线程文件读写、启动恢复、当前包名记忆、删除确认，以及 Store 意图队列。文件写入使用临时文件替换；两个文件不承诺跨文件事务。

尚未完成市场凭证、导入导出与文件对话框；本阶段未交付，不应将当前状态视为阶段二完成。编译复查因沙盒无法写入全局 Gradle Wrapper 锁文件而阻塞。

已只读核对用户提供的 Flutter JSON 示例：version=1；顶层 profile 包含 packageName/displayName/markets；六个市场以原 storageKey 为键，各自包裹 fields。未复制真实凭证至仓库，未在输出中显示字段值。

## 阶段二配置管理基础交付

- 已接通六市场字段、凭证完整性/小米邮箱/服务账号授权地址校验、敏感字段显隐、公钥或证书文件导入；配置与敏感字段分别保存到 app_profiles.json / market_credentials.json。
- 配置新增、删除、选择、重启恢复；Store 串行处理意图，保存失败保留旧状态，读取失败阻止后续写入。
- Flutter version=1 单包格式导入导出、未知市场与字段过滤、覆盖确认、明文凭证导出提示、导出回读校验；用户示例仅用于只读结构核对。
- 使用 JDK 原生 FileDialog，首次实现未引入 FileKit；文件对话框 Main dispatcher，文件 I/O 使用 IO dispatcher。
- 编译受全局 Gradle 缓存目录锁文件权限阻塞，未完成编译验证、运行测试或打包。

待补齐的 SPEC 边界：导出目录当前仅会话记忆，尚未重启恢复；小米 PKCS#1 公钥与残缺 PEM 容错未实现；凭证获取指引/官方文档/服务账号邮箱展示、公钥拖拽尚待后续接入。暂不修改目标 SPEC。

## 配置兼容补充

用户已执行编译成功并提交 c67dcbc；上次“编译阻塞”记录仅指 Agent 执行环境。
本轮补充导出/导入目录跨重启记忆、PKCS#1 RSA 公钥导入、六市场凭证获取说明与平台链接、Google Play 服务账号邮箱展示。尚未验证任意残缺 PEM 容错；公钥拖拽随文件拖拽阶段接入。

## 阶段三进行中

已添加 APK AXML 与 AAB protobuf 两套最小 Manifest 读取器，以及文件选择、更换、移除、文件大小与包名/版本展示。解析异常转为告警；ZIP Manifest 读取限制为 16 MiB。国内与 Google Play 文件状态独立保存，显式切换配置清空文件。

尚未实现图标资源表解析与拖拽；不能视为阶段三完成。未编译验证。

阶段三增量：接入文件拖拽（根据当前可见 Tab 接收 APK/AAB，首个匹配文件优先）、Skia 图标解码与常见 launcher 位图兜底（按密度优先，限制单张 4 MiB）。当前图标仅为文件名兜底，未实现 Manifest 引用到资源表的精准解析与 adaptive-icon 合成，不满足完整图标验收。编译检查仍受 Wrapper 锁文件权限限制。

阶段三后续：用户确认上一增量编译通过。APK 图标新增读取 application:icon 与 ARSC 简单条目，支持资源别名、稀疏编码、offset16 和密度排序；精确路径失败再回退常见文件名。AAB 资源表与自适应图标仍待实现。

AAB 图标新增 application:icon 编译引用 → resources.pb Package/Type/Entry/ConfigValue → 文件路径，支持 ID/名称引用与密度优先。资源表或精准读取失败仍回退；自适应图标 XML 前景/背景合成尚未完成。本轮未运行编译（Agent 全局 Gradle 写入权限仍受限）。

自适应图标增量：APK AXML 与 AAB protobuf adaptive-icon 的 foreground/background 读取；支持位图前景、位图或颜色背景，合成为 192×192 PNG；颜色资源引用有循环/深度限制。向量 drawable 前景和更复杂 drawable 嵌套尚不支持，会继续尝试位图候选和文件名兜底。用户确认上次资源表增量编译通过；本轮未编译。

## 阶段四进行中

新增 Ktor CIO 网络层、华为鉴权与查询、ret 字符串/对象兼容、403 指引、状态映射与更新说明展示。刷新冷却五秒；请求结果按配置快照和代际丢弃，切换/修改配置清理状态并刷新华为。所有市场提供后台入口。其余市场查询、时间格式化、详情复制和全局刷新仍待实现。本轮未编译、未线上请求。

阶段四增量：接入荣耀、OPPO、vivo、小米查询，使用 JCA HMAC/RSA 实现既有签名协议；荣耀详情失败回退，vivo 文本 JSON 解码，小米 updateVersion=false 展示线上版本警告。启动和配置变更刷新五市场；全局/逐市场刷新冷却、更新时间格式化、详情复制已接入。未执行线上请求，本轮未编译。OPPO 查询会话每次创建，不持久缓存 token；线上业务错误当前仅显示安全摘要，不输出原始鉴权载荷。完整脱敏日志仍属于后续阶段。

## 阶段五进行中

用户确认阶段四查询代码编译通过。本轮新增独立发布 State/Intent、模式切换、市场全选/反选、小米仅上传禁选、国内/Google Play 按包名更新说明、publish_preferences.json 持久化。APK 选择后默认勾选可用市场；切回提审不自动恢复小米；发布配置锁守卫已建立。

尚未实现上传/提审客户端和执行按钮，publishing/tasks 只定义契约，不宣称已可发布。本轮未编译、未发出发布请求。

## 阶段五国内发布接入

用户确认发布表单增量编译通过。本轮补齐五市场上传/提审客户端、流式上传、统一 MD5/SHA256 准备、市场间并发与逐市场错误隔离、任务回调、finally 释放配置锁、结束自动刷新。小米仅上传从服务入口拒绝；华为安全检测 15 秒重试最多 9 次；荣耀绑定与资料局部更新；OPPO 读取并复制源实现字段；vivo 流水号提交。

尚未线上请求。发布错误采用安全摘要；传输异常提示先核对后台，避免误认为服务器未处理。关闭应用中止请求无法撤回服务器已发生的操作。日志与线上联调属于后续阶段。

## 阶段六 Google Play 接入

用户确认国内发布代码编译通过。本轮使用官方 Google Java Auth 获取授权，Ktor 调用 Android Publisher v3；仅传递白名单身份/密钥字段，禁止导入授权地址与 universe 覆盖。查询与发布共用 edit 互斥锁；查询清理 edit，发布校验已有进行中/暂停发布，上传 AAB 使用服务端 versionCode，固定 production/zh-CN，草稿或 completed 全量状态；commit 指定 ERROR_IF_IN_REVIEW，不自动重试。commit 传输/超时/5xx 结果不明时锁定并要求 Console 核实后显式解除。

独立 Google Play MVI 状态与确认弹窗，两页发布共享配置锁、文件和模式各自隔离。未运行真实查询或发布。本轮未编译；无需打包。Google Play HTTP 不输出凭证或原始认证异常。

## 阶段七实时日志

用户确认 Google Play 代码编译通过。按新需求修订 SPEC：日志仅进程内存，通过独立 Compose Window 实时展示，最多 2000 条，支持跟随/暂停跟随、选择复制、清空；不落盘、不导出。接入查询、国内发布阶段与 Google Play 安全操作摘要，不记录原始 HTTP 与凭证。关闭卫星窗口不终止主应用任务。
本轮未编译、未打包、未线上操作；整体布局整理与遗漏行为核对继续待办。

## 运行时白屏修复

用户运行堆栈显示 Scaffold 的系统 Insets 调用 NoSuchMethodError。核对缓存发布元数据：原 Material3 1.5.0 依赖 Foundation/Runtime/UI 1.5.0，与工程直接声明的 1.13.0 混用；Material3 1.13.0 元数据依赖对应 1.13.0 模块。已将 Material3 版本改为共享 compose-multiplatform 引用，消除这一版本混用。静态检查通过，需重新编译并启动验证；之前编译通过不构成运行验证。

## 界面复刻与收尾增量

用户运行验证白屏修复后，按 Flutter theme/home_page 完成浅灰背景、白色工具栏、蓝色主按钮、配置下拉及配置计数、双 Tab、400/460dp 状态侧栏、独立滚动发布主栏、圆角市场卡片与状态 pill。复用源项目五市场 SVG（与源项目一致），补应用宝无 API 入口和禁选项、发布期间按钮禁用、APK/AAB 信息卡与警告、任务卡、Google Play 轨道状态展示；主窗口默认 1280×840。

补小米公钥文件拖拽、导入配置时清空 APK/AAB。日志保持独立窗口会话内存设计。本轮未编译，未线上操作；未宣称完整像素一致或线上联调通过。
