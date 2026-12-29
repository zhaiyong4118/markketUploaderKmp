package com.example.apkmarketuploader

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.apkmarketuploader.presentation.*

@Composable
internal fun DesktopHome(state: AppState, dispatch: (AppIntent) -> Unit, onLogs: () -> Unit, onDetail: (String) -> Unit) {
    val profile = state.profiles.firstOrNull { it.packageName == state.selectedPackage }
    val locked = state.publishing || state.play.publishing
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val domesticScroll = rememberScrollState()
    val playScroll = rememberScrollState()
    val domesticStatusScroll = rememberScrollState()
    val playStatusScroll = rememberScrollState()
    Column(Modifier.fillMaxSize().background(PageBackground)) {
        Surface(color = Color.White) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Surface(color = MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(6.dp)) {
                    Text("↑", Modifier.padding(horizontal = 14.dp, vertical = 8.dp), color = Color.White, style = MaterialTheme.typography.headlineSmall)
                }
                Column { Text("APK 发布台", fontWeight = FontWeight.Bold); Text("多应用市场发布工具", color = SecondaryText, style = MaterialTheme.typography.labelSmall) }
                Box(Modifier.weight(1f)) {
                    OutlinedButton(enabled = !state.busy && !locked, onClick = { menu = true }) {
                        Column(horizontalAlignment = Alignment.Start) {
                            Text(profile?.let { it.displayName.ifBlank { it.packageName } } ?: "选择应用配置")
                            profile?.let { Text(it.packageName, style = MaterialTheme.typography.labelSmall, color = SecondaryText) }
                        }
                        Text("  ▾")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        state.profiles.forEach { item -> DropdownMenuItem(text = { Column { Text(item.displayName.ifBlank { item.packageName }); Text(item.packageName, style = MaterialTheme.typography.labelSmall) } },
                            onClick = { menu = false; dispatch(AppIntent.SelectProfile(item.packageName)) }) }
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text("新增应用配置") }, onClick = { menu = false; dispatch(AppIntent.OpenProfileEditor) })
                        if (profile != null) DropdownMenuItem(text = { Text("删除当前配置", color = MaterialTheme.colorScheme.error) }, onClick = { menu = false; confirmDelete = true })
                    }
                }
                profile?.let { Text("${Market.entries.count { market -> market.configured(it.markets[market].orEmpty()) }} / 6 个市场已配置", color = SecondaryText, style = MaterialTheme.typography.labelMedium) }
                OutlinedButton(enabled = !state.busy && !locked, onClick = { dispatch(AppIntent.ImportProfile) }) { ToolIcon("import"); Spacer(Modifier.width(6.dp)); Text("导入") }
                OutlinedButton(enabled = profile != null && !state.busy, onClick = { dispatch(AppIntent.RequestExport) }) { ToolIcon("export"); Spacer(Modifier.width(6.dp)); Text("导出") }
                OutlinedButton(onClick = onLogs) { ToolIcon("logs"); Spacer(Modifier.width(6.dp)); Text("日志") }
            }
        }
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (profile == null) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text("还没有应用配置", style = MaterialTheme.typography.headlineSmall)
                Text("添加应用包名并配置市场凭证，即可查询状态与发布版本。", Modifier.padding(16.dp), color = SecondaryText)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(enabled = !state.busy, onClick = { dispatch(AppIntent.OpenProfileEditor) }) { Text("新增配置") }
                    OutlinedButton(enabled = !state.busy, onClick = { dispatch(AppIntent.ImportProfile) }) { Text("导入配置") }
                }
            }
        } else {
            Surface(color = Color.White) {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MarketTab.entries.forEach { tab ->
                        TextButton(onClick = { dispatch(AppIntent.SelectTab(tab)) }) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(if (tab == MarketTab.Domestic) "国内市场" else "Google Play",
                                    color = if (state.tab == tab) MaterialTheme.colorScheme.primary else SecondaryText,
                                    fontWeight = if (state.tab == tab) FontWeight.Bold else FontWeight.Normal)
                                Spacer(Modifier.height(8.dp))
                                Box(Modifier.width(80.dp).height(3.dp).background(if (state.tab == tab) MaterialTheme.colorScheme.primary else Color.Transparent))
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = BorderColor)
            BoxWithConstraints(Modifier.weight(1f)) {
                val leftWidth = if (maxWidth < 1100.dp) 400.dp else 460.dp
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.width(leftWidth).fillMaxHeight().verticalScroll(if (state.tab == MarketTab.Domestic) domesticStatusScroll else playStatusScroll).padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) { Text("市场状态", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold); Text("点击市场配置凭证", color = SecondaryText, style = MaterialTheme.typography.bodySmall) }
                            OutlinedButton(onClick = {
                                if (state.tab == MarketTab.GooglePlay) dispatch(AppIntent.PlayRefresh())
                                else Market.entries.filter { it != Market.GooglePlay }.forEach { dispatch(AppIntent.RefreshMarket(it)) }
                            }) { ToolIcon("refresh"); Spacer(Modifier.width(5.dp)); Text("刷新") }
                        }
                        Market.entries.filter { (it == Market.GooglePlay) == (state.tab == MarketTab.GooglePlay) }.forEach {
                            MarketCard(it, profile, state, dispatch, onDetail)
                        }
                        if (state.tab == MarketTab.Domestic) TencentCard()
                    }
                    VerticalDivider(color = BorderColor)
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(if (state.tab == MarketTab.Domestic) domesticScroll else playScroll).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        PublishPanel(state, profile, dispatch)
                    }
                }
            }
        }
    }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text("删除应用配置？") },
        text = { Text("${profile?.packageName.orEmpty()}\n该应用的市场凭证也会删除。") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; dispatch(AppIntent.DeleteSelectedProfile) }) { Text("删除") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } })
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, BorderColor), color = Color.White) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(5.dp), content = content)
    }
}

@Composable
private fun StatusPill(text: String) {
    val color = when (text) { "已上架", "审核通过", "已配置" -> Color(0xFF15A34A); "审核中", "待完善" -> Color(0xFFD97706); "审核不通过" -> Color(0xFFDC2626); else -> SecondaryText }
    Surface(color = color.copy(alpha = 0.09f), shape = RoundedCornerShape(6.dp)) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), color = color, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun MarketCard(market: Market, profile: AppProfile, state: AppState, dispatch: (AppIntent) -> Unit, onDetail: (String) -> Unit) {
    val uri = LocalUriHandler.current
    val configured = market.configured(profile.markets[market].orEmpty())
    val locked = state.publishing || state.play.publishing
    Panel {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            MarketBadge(market)
            Text(market.title, Modifier.weight(1f).padding(start = 8.dp), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            TextButton(enabled = !locked, onClick = { dispatch(AppIntent.OpenCredentials(market)) }, contentPadding = PaddingValues(5.dp)) { Text("配置") }
            TextButton(onClick = { runCatching { uri.openUri(market.consoleUrl) } }, contentPadding = PaddingValues(5.dp)) { Text("后台") }
            if (market != Market.GooglePlay) TextButton(enabled = configured && state.statuses[market]?.loading != true,
                onClick = { dispatch(AppIntent.RefreshMarket(market)) }, contentPadding = PaddingValues(5.dp)) { Text("刷新") }
        }
        HorizontalDivider(color = BorderColor)
        if (!configured) {
            StatusPill(market.status(profile.markets[market].orEmpty()))
            Text("配置完整凭证后可查询状态与发布", color = SecondaryText, style = MaterialTheme.typography.bodySmall)
        } else if (market == Market.GooglePlay) {
            if (state.play.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (state.play.releases.isEmpty() && !state.play.loading) Text("暂无正式版轨道信息", color = SecondaryText)
            state.play.releases.forEach { release ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(release.name ?: release.versionCodes.joinToString(), Modifier.weight(1f))
                    StatusPill(release.status)
                }
                Text("版本号 ${release.versionCodes.joinToString()}", color = SecondaryText, style = MaterialTheme.typography.bodySmall)
                release.notes?.let { TextButton(onClick = { onDetail(it) }) { Text(it, maxLines = 2) } }
            }
            Text("审核与上架情况请以 Play Console 为准", color = SecondaryText, style = MaterialTheme.typography.bodySmall)
        } else {
            val status = state.statuses[market]
            when {
                status == null -> Text("待刷新", color = SecondaryText)
                status.loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                status.error != null -> Text(status.error, color = MaterialTheme.colorScheme.error, maxLines = 3,
                    modifier = Modifier.clickable { onDetail(status.error) })
                else -> {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("${if (status.warning != null) "线上版本" else "当前版本"}  ${status.versionName ?: "未知"} (${status.versionCode ?: "未知"})",
                            Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        StatusPill(status.status)
                    }
                    Text(formatMarketTime(status.updatedAt), color = SecondaryText, style = MaterialTheme.typography.bodySmall)
                    status.warning?.let { Text(it, color = Color(0xFFD97706), style = MaterialTheme.typography.bodySmall) }
                    status.notes?.let { Text("更新说明：$it", maxLines = 2, color = SecondaryText,
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.clickable { onDetail(it) }) }
                    status.opinion?.let { Text("审核意见：$it", maxLines = 2, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.clickable { onDetail(it) }) }
                }
            }
        }
    }
}

@Composable
private fun TencentCard() {
    val uri = LocalUriHandler.current
    var guide by remember { mutableStateOf(false) }
    Panel {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("应用宝", Modifier.weight(1f), fontWeight = FontWeight.Bold)
            TextButton(onClick = { guide = true }) { Text("配置") }
            TextButton(onClick = { uri.openUri("https://app.open.qq.com/") }) { Text("后台") }
        }
        StatusPill("仅支持后台")
        Text("应用宝暂无可用自动发布 API，请前往开发者后台操作。", color = SecondaryText, style = MaterialTheme.typography.bodySmall)
    }
    if (guide) AlertDialog(onDismissRequest = { guide = false }, title = { Text("应用宝") },
        text = { Text("仅提供开发者后台入口，不配置凭证、不参与自动查询或发布。") },
        confirmButton = { TextButton(onClick = { uri.openUri("https://app.open.qq.com/") }) { Text("打开后台") } },
        dismissButton = { TextButton(onClick = { guide = false }) { Text("关闭") } })
}

@Composable
internal fun MarketBadge(market: Market) {
    val color = when (market) { Market.Huawei -> Color(0xFFE32636); Market.Xiaomi -> Color(0xFFFF6900); Market.Oppo -> Color(0xFF008A45); Market.Vivo -> Color(0xFF415FFF); Market.Honor -> Color(0xFF171A22); Market.GooglePlay -> Color(0xFF168E63) }
    Surface(color = color, shape = RoundedCornerShape(4.dp), modifier = Modifier.size(20.dp)) {
        Box(contentAlignment = Alignment.Center) {
            val logo = marketLogo(market)
            if (logo != null) Image(logo, contentDescription = market.title, modifier = Modifier.size(14.dp))
            else Text("▶", color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}
