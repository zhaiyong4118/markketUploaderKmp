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
