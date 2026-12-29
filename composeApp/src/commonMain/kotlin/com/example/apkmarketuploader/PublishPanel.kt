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
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import com.example.apkmarketuploader.presentation.*

@Composable
internal fun PublishPanel(state: AppState, profile: AppProfile, dispatch: (AppIntent) -> Unit) {
    val isAab = state.tab == MarketTab.GooglePlay
    val info = if (isAab) state.aab else state.apk
    val running = if (isAab) state.play.publishing else state.publishing
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(if (isAab) "发布 AAB" else "发布 APK", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    Text(if (isAab) "发布到 Google Play 正式版轨道" else "上传安装包，一次发布至多个应用市场", color = SecondaryText, style = MaterialTheme.typography.bodySmall)
    }
    var dropHovered by remember(isAab, running) { mutableStateOf(false) }
    val dropModifier = if (running) Modifier else Modifier.packageDropTarget(onHover = { dropHovered = it }) {
        dispatch(AppIntent.DropPackage(it, isAab))
    }
    Surface(shape = RoundedCornerShape(8.dp),
        color = if (dropHovered) MaterialTheme.colorScheme.primaryContainer else Color.White,
        border = BorderStroke(if (dropHovered) 2.dp else 1.dp, if (dropHovered) MaterialTheme.colorScheme.primary else BorderColor)) {
        Column(Modifier.fillMaxWidth().height(180.dp).then(dropModifier).padding(horizontal = 20.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterVertically)) {
            if (info == null) {
                Text("↑", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                Text(if (dropHovered) "松开鼠标，读取文件" else if (isAab) "拖拽 AAB 文件到这里" else "拖拽 APK 文件到这里", fontWeight = FontWeight.Bold)
                Text(if (isAab) "仅支持 .aab 文件" else "仅支持 .apk 文件", color = SecondaryText, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(enabled = !running, onClick = { dispatch(AppIntent.ChoosePackage(isAab)) }) { Text("选择文件") }
            } else {
                if (dropHovered) Text("松开鼠标，替换当前文件", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    val icon = remember(info.path, info.iconBytes) { info.iconBytes?.let(::decodePackageIcon) }
                    if (icon != null) Image(icon, contentDescription = "应用图标", modifier = Modifier.size(64.dp))
                    else Surface(color = MutedSurface, shape = RoundedCornerShape(12.dp)) { Text("APK", Modifier.padding(16.dp), color = SecondaryText) }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(info.fileName, fontWeight = FontWeight.Bold)
                        Text("${formatSize(info.size)} · ${info.versionName ?: "未知版本"} (${info.versionCode ?: "未知"})", color = SecondaryText)
                        Text(info.packageName ?: "包名未知", color = SecondaryText, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(enabled = !running, onClick = { dispatch(AppIntent.ChoosePackage(isAab)) }) { Text("更换") }
                    TextButton(enabled = !running, onClick = { dispatch(AppIntent.PackageSelected(isAab, null)) }) { Text("移除") }
                }
                if (info.parseFailed) Text("Manifest 解析失败，请手动核对包名与版本信息", color = Color(0xFFD97706))
                else if (info.packageName != profile.packageName) Text("文件包名与当前配置不一致，发布目标仍为当前配置，请核对。", color = Color(0xFFD97706))
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text("更新说明", fontWeight = FontWeight.SemiBold)
    val savedNotes = (if (isAab) state.googleNotes else state.domesticNotes)[profile.packageName].orEmpty()
    // TextFieldValue owns immediate IME composition and selection; disk acknowledgements must not rewind them.
    var notesEditor by remember(profile.packageName, isAab) {
        mutableStateOf(TextFieldValue(savedNotes, selection = TextRange(savedNotes.length)))
    }
    OutlinedTextField(value = notesEditor,
        onValueChange = { value ->
            val textChanged = notesEditor.text != value.text
            notesEditor = value
            if (textChanged) dispatch(AppIntent.EditReleaseNotes(value.text, isAab))
        }, placeholder = { Text("填写本次更新内容（选填）") },
        modifier = Modifier.fillMaxWidth(), minLines = 3, enabled = !running, shape = RoundedCornerShape(6.dp))
    Text(if (notesEditor.text == savedNotes) "已保存到本地" else "正在保存…", color = SecondaryText,
        style = MaterialTheme.typography.labelSmall)
    }
    if (isAab) {
        Text("正式版 production · zh-CN · 全量发布", color = SecondaryText, style = MaterialTheme.typography.bodySmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = state.play.uploadOnly, enabled = !running, onCheckedChange = { dispatch(AppIntent.PlaySetUploadOnly(it)) })
            Column { Text("仅上传，保存正式版草稿"); Text("关闭后提交正式版全量发布", color = SecondaryText, style = MaterialTheme.typography.bodySmall) }
        }
        state.play.message?.let { Text(it, color = if (state.play.retryLocked) MaterialTheme.colorScheme.error else SecondaryText) }
        Button(enabled = !running && !state.play.retryLocked && info != null && Market.GooglePlay.configured(profile.markets[Market.GooglePlay].orEmpty()),
            onClick = { dispatch(AppIntent.PlayRequestPublish) }, modifier = Modifier.fillMaxWidth().height(40.dp), shape = RoundedCornerShape(6.dp)) {
            Text(if (running) "发布进行中…" else if (state.play.uploadOnly) "保存正式版草稿" else "提交正式版发布")
        }
        if (state.play.retryLocked) TextButton(onClick = { dispatch(AppIntent.PlayRequestUnlock) }) { Text("已在 Console 核实，解除重试锁") }
    } else {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("发布市场", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            val allSelected = state.selectableMarkets.isNotEmpty() && state.selectedMarkets.containsAll(state.selectableMarkets)
            TextButton(enabled = !running && state.selectableMarkets.isNotEmpty(), onClick = {
                dispatch(if (allSelected) AppIntent.InvertMarkets else AppIntent.SelectAllMarkets)
            }) { Text(if (allSelected) "反选" else "全选") }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Market.entries.filter { it != Market.GooglePlay }.forEach { market ->
                val selected = market in state.selectedMarkets
                val enabled = market in state.selectableMarkets && !running
                SelectionItem(selected, enabled, Role.Checkbox, onClick = { dispatch(AppIntent.ToggleMarket(market)) }) {
                    MarketBadge(market)
                    Text(market.title, style = MaterialTheme.typography.bodyMedium)
                    if (market == Market.Xiaomi && state.uploadMode == UploadMode.UploadOnly)
                        Text("不支持仅上传", color = SecondaryText, style = MaterialTheme.typography.labelSmall)
                    else if (market !in state.selectableMarkets)
                        Text("未配置", color = SecondaryText, style = MaterialTheme.typography.labelSmall)
                }
            }

        }

        Spacer(Modifier.height(48.dp))
        HorizontalDivider(Modifier.fillMaxWidth())

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(color = Color(0xFFE9EDF3), shape = RoundedCornerShape(7.dp)) {
                Row(Modifier.padding(3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    PublishModeSegment("上传并提交审核", state.uploadMode == UploadMode.UploadAndSubmit, !running) {
                        dispatch(AppIntent.SetUploadMode(UploadMode.UploadAndSubmit))
                    }
                    PublishModeSegment("仅上传不提审", state.uploadMode == UploadMode.UploadOnly, !running) {
                        dispatch(AppIntent.SetUploadMode(UploadMode.UploadOnly))
                    }
                }
            }
            Spacer(Modifier.weight(1F))
            Button(enabled = !running && info != null && state.selectedMarkets.intersect(state.selectableMarkets).isNotEmpty(),
                onClick = { dispatch(AppIntent.PublishDomestic) }, modifier = Modifier.height(38.dp), shape = RoundedCornerShape(6.dp),
                contentPadding = PaddingValues(horizontal = 18.dp)) {
                Text(if (running) "发布进行中…" else "开始发布")
            }
        }
        state.tasks.forEach { (market, task) ->
            Surface(shape = RoundedCornerShape(6.dp), color = Color.White, border = BorderStroke(1.dp, BorderColor)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MarketBadge(market)
                    Text(market.title, fontWeight = FontWeight.Bold)
                    Text(task.message, color = if (task.phase == UploadPhase.Failed) MaterialTheme.colorScheme.error else SecondaryText,
                        modifier = Modifier.weight(1f))
                    if (task.phase in setOf(UploadPhase.Uploading, UploadPhase.Submitting)) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                }
            }
        }
    }
}

private fun formatSize(bytes: Long): String = if (bytes >= 1024 * 1024) "${bytes / (1024 * 1024)} MB" else "${bytes / 1024} KB"

@Composable
private fun SelectionItem(selected: Boolean, enabled: Boolean, role: Role, onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    Surface(shape = RoundedCornerShape(6.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else if (enabled) Color.White else MutedSurface,
        border = BorderStroke(1.dp, if (selected) primary.copy(alpha = 0.4f) else BorderColor),
        contentColor = if (!enabled) SecondaryText else if (selected) primary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.selectable(selected = selected, enabled = enabled, role = role, onClick = onClick)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun PublishModeSegment(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Surface(shape = RoundedCornerShape(5.dp),
        color = if (selected) Color.White else Color.Transparent,
        shadowElevation = if (selected) 1.dp else 0.dp,
        contentColor = if (!enabled) SecondaryText.copy(alpha = 0.6f)
            else if (selected) MaterialTheme.colorScheme.onSurface else SecondaryText,
        modifier = Modifier.selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)) {
        Text(label, Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}
