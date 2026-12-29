package com.example.apkmarketuploader.presentation

val Market.guideSteps: List<String> get() = when (this) {
    Market.Huawei -> listOf("登录 HarmonyOS 开发者中心 → 开发者管理 →「ID、证书和Profile → 凭证 → 开发者级凭证 → API客户端凭证 → 创建」。",
        "项目保持 N/A（团队级），角色选「管理员」或「APP管理员」；创建后列表中的「客户端ID/凭证ID」即 Client ID，「密钥」即 Client Secret。",
        "在「我的应用」中打开对应应用，于应用信息页查看并复制 APP ID。")
    Market.Xiaomi -> listOf("登录小米开放平台（dev.mi.com）→ 右上角「管理中心」→ 左侧菜单「应用服务 → 自动发布接口」。",
        "获取公钥：在页面「版本状态 → 获取公钥」点击「下载公钥文件」，将 .cer 文件直接拖入配置弹窗的「公钥」输入框即可自动解析；也可用文本编辑器打开复制内容粘贴。",
        "获取私钥：在「获取私钥」处点击「重置私钥」生成私钥字符串填入「私钥」；未重置过私钥时也可填开发者的登录密码。",
        "「小米账号」填写登录小米开发者站的邮箱（不是手机号/昵称）。")
    Market.Oppo -> listOf("用主账号（非子账号）登录 OPPO 开放平台 → 管理中心 → 顶部「产品」→「我的 API」。",
        "进入「客户端应用」（部分账号显示为「API 服务」），弹出「选择应用」窗口后切到「服务端应用」页签，点左下角「新建应用」并关联已有应用。",
        "复制服务端应用分配的 Client ID（19位）与 Client Secret（64位）。")
    Market.Vivo -> listOf("登录 vivo 开放平台，进入「管理中心 → 账号管理 → API 管理」。",
        "点击「立即开通」API 传包服务。",
        "复制平台分配的 access_key 与 access_secret。")
    Market.Honor -> listOf("登录荣耀开发者服务平台，进入「管理中心 → 开放能力 → 凭证」。",
        "点击「申请凭证」，获取 client_id 与密钥（Client Secret）。",
        "需先在平台创建安卓应用并绑定包名；仅能操作当前账号下的应用。")
    Market.GooglePlay -> listOf("启用 API：打开 Google Cloud Console（console.cloud.google.com），左上角选中项目，进入「API 和服务 → 库」，搜索并启用「Google Play Android Developer API」（即 Android Publisher API）。",
        "创建服务账号：左侧「IAM 和管理 → 服务账号」→「创建服务账号」，名称随意（如 play-publisher），点「创建并继续」，角色可留空，直接点「完成」。",
        "下载 JSON 密钥：在服务账号列表点进刚创建的账号 →「密钥」页签 →「添加密钥 → 创建新密钥」，类型选「JSON」后点「创建」，浏览器下载的 .json 文件就是服务账号密钥（只能下载一次，妥善保存）。",
        "关联 Cloud 项目：打开 Play Console →「设置 → API 访问权限」，确认已关联第 1 步启用 API 的同一个 Google Cloud 项目；未关联时按页面提示链接。",
        "授权服务账号：Play Console →「用户和权限 → 邀请新用户」，邮箱填写 JSON 中的 client_email；在「应用权限」选择目标应用（或所有应用），勾选「查看应用信息」及「管理测试轨道/管理生产轨道/管理应用」等发布权限，保存邀请。",
        "回到本工具点击「导入服务账号 JSON」选择下载的 JSON，保存后即可刷新正式版状态并在右侧 Google Play 栏上传 AAB。")
}

val Market.guidePitfalls: List<String> get() = when (this) {
    Market.Huawei -> listOf("凭证类型选「开发者级凭证」：不要用「项目级凭证」——项目级凭证创建时项目只能选「云测试」、无法关联到 APP 对应项目，调用接口会报 HTTP 403。",
        "角色仅选「开发」也会 403，必须选「管理员」或「APP管理员」。",
        "Client ID 填凭证列表里的「客户端ID/凭证ID」，不是 APP ID；APP ID 在「我的应用」应用信息页单独获取。")
    Market.Xiaomi -> listOf("「自动发布接口」在管理中心左侧「应用服务」菜单下，不在应用管理或推送页。",
        "公钥不要手动改写：直接把下载的 .cer 文件拖入输入框即可；若手动复制，注意保留完整的 PEM 标记，标记缺空格或与内容粘连会导致解析失败。",
        "重置私钥后旧私钥立即失效，且作用于名下所有应用。",
        "报 -20014 密码错误时依次排查：①「小米账号」填的是否为开发者站登录邮箱（不要填手机号）；②「私钥」是否为最近一次「重置私钥」生成的整串（重置后旧私钥和登录密码都会失效）；③粘贴内容不要带空格、换行或引号。",
        "小米上传即提交审核，不支持仅上传；状态查询只能拿到线上最新版本，官方未开放审核中版本/审核状态接口。")
    Market.Oppo -> listOf("必须用主账号/团队管理员登录，子账号可能没有入口或权限不足。",
        "「移动应用」页签那行的 id（如 8 位数字）是应用 AppID，ac 开头的是应用密钥，都不是 API 凭证；填了会报「Client Id应该包含19个字符」。",
        "Client ID 为19位字符串、Client Secret 为64位；同一套服务端应用凭证可关联多个应用复用。")
    Market.Vivo -> listOf("需先点「立即开通」API 传包服务，未开通时没有凭证。",
        "Access Key / Access Secret 用 API 管理页分配的这组，不是开发者账号或应用 ID。",
        "查询接口有频率限制（约每分钟不超过 3 次），频繁刷新可能报错。")
    Market.Honor -> listOf("荣耀不需要 App ID，只需 Client ID 与 Client Secret。",
        "未在平台创建应用并绑定包名时，无法上传或查询。")
    Market.GooglePlay -> listOf("在 Google Cloud Console「API 和服务 → 库」中要搜并启用的是「Google Play Android Developer API」（即 Android Publisher API，服务名 androidpublisher.googleapis.com），名称不是 Android Publisher API；启用后可在「已启用的 API 和服务」中核对，并在左上角确认选中了正确的项目。搜错名称、启用错项目或未启用都会导致 403。",
        "报「Google Play 权限不足」时依次检查：① JSON 中的 client_email 是否已在 Play Console「用户和权限」被邀请并授权对应应用；② 第 1 步启用 API 的 Google Cloud 项目是否就是 Play Console「API 访问权限」里关联的项目；③ 是否授予了该应用的测试/生产轨道或应用管理权限。服务账号无需在 Google Cloud IAM 里分配角色。",
        "只启用了 API 但没有在 Play Console 邀请服务账号、或邀请时未勾选目标应用权限，都会返回 403；邀请后权限生效可能有几分钟延迟。",
        "先在 Play Console 创建应用并完成必要的应用资料与首次发布准备，否则上传会因应用未就绪被拒绝。",
        "换用其它 Google Cloud 项目或重新创建服务账号后，需重新下载对应的 JSON 并在 Play Console 授权新邮箱，不要混用旧项目密钥。",
        "本工具 Google Play 栏仅接收 AAB 并固定发布到正式版（production），与国内市场 APK 发布相互独立；轨道状态不等于审核结果，审核、托管发布和实际可用情况以 Play Console 为准。",
        "密钥当前未加密存储，导出的应用配置包含密钥，请妥善保管。不要导入不可信的 JSON。")
}

