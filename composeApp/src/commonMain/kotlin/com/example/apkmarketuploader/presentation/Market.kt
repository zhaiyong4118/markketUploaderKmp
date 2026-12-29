package com.example.apkmarketuploader.presentation

data class CredentialField(val key: String, val label: String, val secret: Boolean = false)
enum class Market(val storageKey: String, val title: String, val fields: List<CredentialField>) {
    Huawei("huawei", "华为", listOf(CredentialField("clientId", "Client ID"), CredentialField("clientSecret", "Client Secret", true), CredentialField("appId", "App ID"))),
    Xiaomi("xiaomi", "小米", listOf(CredentialField("userName", "小米账号（邮箱）"), CredentialField("publicKey", "公钥"), CredentialField("privateKey", "访问密码 / 私钥", true))),
    Oppo("oppo", "OPPO", listOf(CredentialField("clientId", "Client ID"), CredentialField("clientSecret", "Client Secret", true))),
    Vivo("vivo", "vivo", listOf(CredentialField("accessKey", "Access Key"), CredentialField("accessSecret", "Access Secret", true))),
    Honor("honor", "荣耀", listOf(CredentialField("clientId", "Client ID"), CredentialField("clientSecret", "Client Secret", true))),
    GooglePlay("googlePlay", "Google Play", listOf(CredentialField("serviceAccountJson", "服务账号 JSON", true)));

    fun configured(values: Map<String, String>) = fields.all { !values[it.key].isNullOrBlank() }
    fun status(values: Map<String, String>) = when {
        configured(values) -> "已配置"
        values.values.any { it.isNotBlank() } -> "待完善"
        else -> "未配置"
    }
}
data class CredentialEditor(val market: Market, val fields: Map<String, String>, val visible: Set<String> = emptySet())

val Market.guideUrl: String get() = when (this) {
    Market.Huawei -> "https://developer.huawei.com/consumer/cn/doc/appgallery-connect-guides/agcapi-getstarted-0000001111845114"
    Market.Xiaomi -> "https://dev.mi.com/xiaomihyperos/documentation/detail?pId=1134"
    Market.Oppo -> "https://open.oppomobile.com/new/developmentDoc/info?id=10998"
    Market.Vivo -> "https://dev.vivo.com.cn/documentCenter/doc/326"
    Market.Honor -> "https://developer.honor.com/cn/doc/guides/101359"
    Market.GooglePlay -> "https://developers.google.com/android-publisher/getting_started"
}
val Market.guide: String get() = when (this) {
    Market.Huawei -> "在 AppGallery Connect 创建开发者级 API 客户端，项目保持 N/A，角色包含管理员或 APP 管理员；填写应用的 App ID。运营角色可能返回 403。"
    Market.Xiaomi -> "账号填写邮箱；导入平台提供的 RSA 公钥或证书，访问密码填写平台对应密钥。-20014 时核对账号、访问密码与公钥是否属于同一开发者。"
    Market.Oppo -> "在开放平台获取 Client ID 和 Client Secret。Client ID 通常为 19 位，Client Secret 通常为 64 位；需提前在后台创建应用。"
    Market.Vivo -> "在开发者后台获取 Access Key 和 Access Secret。请先创建应用并绑定包名；查询接口有限频。"
    Market.Honor -> "在荣耀开发者后台创建 API 凭证，获取 Client ID 与 Client Secret；应用需预先创建并绑定当前包名。"
    Market.GooglePlay -> "启用 Google Play Android Developer API，创建服务账号并下载 JSON；在 Play Console 用户和权限中邀请 JSON 的 client_email，为目标应用授予发布权限。403 时检查邀请状态、目标应用权限与 Cloud API 是否启用。"
}
