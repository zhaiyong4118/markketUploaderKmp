# KMP 迁移记录

当前目标为 macOS；Windows 延后。需求依据为源项目 SPEC.md（2026-12-29 读取）。

## MVI

UI → AppIntent → reduce(previousState, intent) → AppState → UI。
AppState 是不可变快照，reducer 为纯函数。后续文件与网络操作由 Store 执行，再派发结果 Intent；界面不直接调用业务服务。

## 进度

- 已建立：Compose 桌面工程、MVI 状态/意图/reducer、应用配置新增与选择的会话内界面、国内/Google Play Tab。
- 待移植：配置与凭证持久化、导入导出、文件交互、APK/AAB 四项解析、市场客户端、日志、发布编排。
- 当前新增配置只保留在内存，尚未达到源 SPEC 的重启恢复要求。
- 尚未进行本阶段编译、测试或打包。

## 最新源契约

- 华为绑定包为 PUT app-file-info，校验 ret（对象/JSON 字符串、数字/字符串 code）；提审遇 204144735 每 15 秒重试，上限约两分钟；更新说明字段为 newFeatures。
- 小米 updateVersion=false 映射审核中；显示线上版本并提示后台核实审核版本。
- 国内及 Google Play 更新说明均按包名持久化。

Git 初始化受到环境权限阻止：创建 .git 返回 Operation not permitted，尚无提交。
