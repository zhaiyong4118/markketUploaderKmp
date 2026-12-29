package com.example.apkmarketuploader.presentation

data class MarketStatus(val loading: Boolean = false, val warning: String? = null, val versionName: String? = null,
    val versionCode: String? = null, val status: String = "未知", val updatedAt: String? = null,
    val notes: String? = null, val opinion: String? = null, val error: String? = null)

interface MarketQueries {
    suspend fun query(market: Market, profile: AppProfile): MarketStatus
    fun close()
}

val Market.consoleUrl: String get() = when (this) {
    Market.Huawei -> "https://developer.huawei.com/consumer/cn/service/josp/agc/index.html"
    Market.GooglePlay -> "https://play.google.com/console/"
    Market.Xiaomi -> "https://dev.mi.com/"
    Market.Oppo -> "https://open.oppomobile.com/"
    Market.Vivo -> "https://dev.vivo.com.cn/"
    Market.Honor -> "https://developer.honor.com/cn/"
}
