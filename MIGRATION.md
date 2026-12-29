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
