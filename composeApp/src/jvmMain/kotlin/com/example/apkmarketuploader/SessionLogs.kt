package com.example.apkmarketuploader

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalTime
import java.time.format.DateTimeFormatter

internal data class LogEntry(val id: Long, val time: String, val category: String, val message: String)

/** Bounded process-memory log. Callers provide safe summaries, never raw credentials/payloads. */
internal object SessionLogs {
    private val mutableEntries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries = mutableEntries.asStateFlow()
    private var sequence = 0L
    @Synchronized fun record(category: String, message: String) {
        val safe = message.replace(Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"), "***")
            .replace(Regex("(?<!\\d)1[3-9]\\d{9}(?!\\d)"), "***").take(2000)
        mutableEntries.value = (mutableEntries.value + LogEntry(++sequence,
            LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")), category, safe)).takeLast(2000)
    }
    @Synchronized fun clear() { mutableEntries.value = emptyList() }
}
