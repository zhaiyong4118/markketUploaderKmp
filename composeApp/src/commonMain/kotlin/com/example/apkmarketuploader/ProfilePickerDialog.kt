package com.example.apkmarketuploader

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.apkmarketuploader.presentation.*

@Composable
internal fun ProfilePickerDialog(state: AppState, dispatch: (AppIntent) -> Unit, onClose: () -> Unit) {
    var deleting by remember { mutableStateOf<AppProfile?>(null) }
    val locked = state.publishing || state.play.publishing
    Dialog(onDismissRequest = onClose) {
        Surface(Modifier.width(560.dp), color = Color.White, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, BorderColor)) {
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("应用配置", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text("选择应用，或管理对应配置", style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                    }
                    TextButton(onClick = onClose) { Text("关闭") }
                }
                HorizontalDivider(color = BorderColor)
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.profiles.isEmpty()) Text("暂无应用配置", Modifier.padding(12.dp), color = SecondaryText)
                    state.profiles.forEach { item ->
                        val selected = item.packageName == state.selectedPackage
                        Surface(shape = RoundedCornerShape(6.dp), color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.White,
                            border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else BorderColor)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).clickable(enabled = !locked) { dispatch(AppIntent.SelectProfile(item.packageName)); onClose() }
                                    .padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(item.displayName.ifBlank { item.packageName }, fontWeight = FontWeight.SemiBold)
                                    Text(item.packageName, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
                                    Text("${Market.entries.count { it.configured(item.markets[it].orEmpty()) }} / 6 个市场已配置${if (selected) " · 当前应用" else ""}",
                                        style = MaterialTheme.typography.labelSmall, color = SecondaryText)
                                }
                                TextButton(enabled = !locked, onClick = { deleting = item }, modifier = Modifier.padding(end = 8.dp)) {
                                    Text("删除", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = BorderColor)
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.End) {
                    Button(enabled = !locked, shape = RoundedCornerShape(6.dp), onClick = { onClose(); dispatch(AppIntent.OpenProfileEditor) }) { Text("新增应用配置") }
                }
            }
        }
    }
    deleting?.let { item -> AlertDialog(onDismissRequest = { deleting = null }, shape = RoundedCornerShape(8.dp),
        title = { Text("删除此应用配置？") },
        text = { Text("${item.displayName.ifBlank { item.packageName }}\n${item.packageName}\n该应用的市场凭证也会删除。") },
        confirmButton = { TextButton(enabled = !locked, onClick = { dispatch(AppIntent.DeleteProfile(item.packageName)); deleting = null }) { Text("删除") } },
        dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } }) }
}
