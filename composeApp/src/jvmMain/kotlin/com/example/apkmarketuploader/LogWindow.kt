package com.example.apkmarketuploader

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

@Composable
internal fun LogWindowContent() {
    val entries by SessionLogs.entries.collectAsState()
    val list = rememberLazyListState()
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(entries.lastOrNull()?.id, follow) {
        if (follow && entries.isNotEmpty()) list.scrollToItem(entries.lastIndex)
    }
    MaterialTheme {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("实时日志 · ${entries.size} / 2000", style = MaterialTheme.typography.titleMedium)
                    Row {
                        Checkbox(checked = follow, onCheckedChange = { follow = it })
                        Text("跟随最新")
                        TextButton(onClick = { SessionLogs.clear() }) { Text("清空") }
                    }
                }
                Text("仅保留本次运行的日志，退出应用后清除。", style = MaterialTheme.typography.bodySmall)
                if (entries.isEmpty()) Text("暂无日志", Modifier.padding(top = 16.dp))
                SelectionContainer {
                    LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
                        items(entries, key = { it.id }) { entry ->
                            Text("${entry.time} [${entry.category}] ${entry.message}",
                                fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(vertical = 3.dp))
                        }
                    }
                }
            }
        }
    }
}
