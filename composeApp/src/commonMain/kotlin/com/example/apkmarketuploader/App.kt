package com.example.apkmarketuploader

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import kotlinx.serialization.json.*
import androidx.compose.ui.unit.dp
import com.example.apkmarketuploader.presentation.*

@Composable
fun App(repository: ProfileRepository, desktop: DesktopServices, queries: MarketQueries, publisher: DomesticPublisher, googlePlay: GooglePlay, onOpenLogs: () -> Unit) {
    val scope = rememberCoroutineScope()
    val store = remember(repository) { AppStore(repository, scope, desktop, queries, publisher, googlePlay) }
    val state by store.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    DisposableEffect(store) { onDispose { store.close() } }
    LaunchedEffect(store) {
        store.effects.collect { effect ->
            when (effect) {
                is AppEffect.Notice -> snackbar.showSnackbar(effect.message)
                is AppEffect.ProfileCreated -> snackbar.showSnackbar("已新增配置：${effect.packageName}")
            }
        }
    }
    MaterialTheme {
        Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
            Box(Modifier.padding(padding)) { AppScreen(state, store::dispatch, onOpenLogs) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppScreen(state: AppState, dispatch: (AppIntent) -> Unit, onOpenLogs: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    var detail by remember { mutableStateOf<String?>(null) }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.padding(24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("APK 发布台", style = MaterialTheme.typography.headlineMedium)
                TextButton(onClick = onOpenLogs) { Text("日志") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MarketTab.entries.forEach { tab ->
                    FilterChip(selected = state.tab == tab,
                        onClick = { dispatch(AppIntent.SelectTab(tab)) },
                        label = { Text(if (tab == MarketTab.Domestic) "国内市场" else "Google Play") })
                }
            }
            if (state.busy) LinearProgressIndicator()
            if (state.profiles.isEmpty()) Text("还没有应用配置")
            state.profiles.forEach { profile ->
                FilterChip(selected = profile.packageName == state.selectedPackage,
                    onClick = { dispatch(AppIntent.SelectProfile(profile.packageName)) },
                    label = { Text("${profile.displayName.ifBlank { profile.packageName }} · ${profile.packageName}") })
            }
            Button(enabled = !state.busy, onClick = { dispatch(AppIntent.OpenProfileEditor) }) { Text("新增配置") }
            if (state.selectedPackage != null) {
                var confirmDelete by remember { mutableStateOf(false) }
                TextButton(onClick = { confirmDelete = true }) { Text("删除当前配置") }
                if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false },
                    title = { Text("删除应用配置？") }, text = { Text(state.selectedPackage.orEmpty()) },
                    confirmButton = { TextButton(onClick = {
                        dispatch(AppIntent.DeleteSelectedProfile); confirmDelete = false
                    }) { Text("删除") } }, dismissButton = {
                        TextButton(onClick = { confirmDelete = false }) { Text("取消") }
                    })
            }
            Row {
                TextButton(enabled = !state.busy, onClick = { dispatch(AppIntent.ImportProfile) }) { Text("导入配置") }
                TextButton(enabled = !state.busy && state.selectedPackage != null,
                    onClick = { dispatch(AppIntent.RequestExport) }) { Text("导出配置") }
            }
            state.profiles.firstOrNull { it.packageName == state.selectedPackage }?.let { profile ->
                val isAab = state.tab == MarketTab.GooglePlay
                val info = if (isAab) state.aab else state.apk
                Text(if (isAab) "发布 AAB" else "发布 APK", style = MaterialTheme.typography.titleLarge)
                Box(Modifier.fillMaxWidth().heightIn(min = 100.dp)
                    .packageDropTarget { dispatch(AppIntent.DropPackage(it, isAab)) }.padding(16.dp)) {
                    Column {
                        Text(if (isAab) "拖入 AAB 文件" else "拖入 APK 文件")
                        Button(onClick = { dispatch(AppIntent.ChoosePackage(isAab)) }) { Text(if (info == null) "选择文件" else "更换文件") }
                    }
                }
                info?.let {
                    val icon = remember(it.path, it.iconBytes) { it.iconBytes?.let(::decodePackageIcon) }
                    if (icon != null) Image(icon, contentDescription = "应用图标", modifier = Modifier.size(64.dp))
                    else Text("应用图标")
                    Text("${it.fileName} · ${it.size} 字节")
                    Text("包名：${it.packageName ?: "未知"}\n版本名：${it.versionName ?: "未知"} · 版本号：${it.versionCode ?: "未知"}")
                    if (it.parseFailed) Text("Manifest 解析失败，请手动核对包名与版本信息", color = MaterialTheme.colorScheme.error)
                    else if (it.packageName != profile.packageName) Text("文件包名与当前配置不一致，请核对", color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { dispatch(AppIntent.PackageSelected(isAab, null)) }) { Text("移除文件") }
                }
                OutlinedTextField(value = (if (isAab) state.googleNotes else state.domesticNotes)[profile.packageName].orEmpty(),
                    onValueChange = { dispatch(AppIntent.EditReleaseNotes(it, isAab)) },
                    label = { Text("更新说明（选填）") }, modifier = Modifier.fillMaxWidth(), minLines = 3,
                    enabled = !state.publishing)
                if (isAab) {
                    Text("正式版 production · 更新说明 zh-CN · 全量发布")
                    Row {
                        Checkbox(checked = state.play.uploadOnly, enabled = !state.play.publishing,
                            onCheckedChange = { dispatch(AppIntent.PlaySetUploadOnly(it)) })
                        Text("仅上传，保存正式版草稿")
                    }
                    TextButton(enabled = !state.play.loading && !state.play.publishing,
                        onClick = { dispatch(AppIntent.PlayRefresh()) }) { Text("刷新 Google Play") }
                    if (state.play.loading) LinearProgressIndicator()
                    state.play.releases.forEach { release -> Text("${release.name.orEmpty()} · ${release.versionCodes.joinToString()} · ${release.status}") }
                    state.play.message?.let { Text(it) }
                    Button(enabled = !state.play.publishing && !state.play.retryLocked && info != null &&
                        Market.GooglePlay.configured(profile.markets[Market.GooglePlay].orEmpty()),
                        onClick = { dispatch(AppIntent.PlayRequestPublish) }) {
                        Text(if (state.play.publishing) "发布进行中…" else if (state.play.uploadOnly) "保存草稿" else "提交正式版发布")
                    }
                    if (state.play.retryLocked) TextButton(onClick = { dispatch(AppIntent.PlayRequestUnlock) }) { Text("已在 Console 核实，解除重试锁") }
                }
                if (!isAab) {
                    Row {
                        FilterChip(selected = state.uploadMode == UploadMode.UploadAndSubmit,
                            onClick = { dispatch(AppIntent.SetUploadMode(UploadMode.UploadAndSubmit)) }, label = { Text("上传并提交审核") })
                        FilterChip(selected = state.uploadMode == UploadMode.UploadOnly,
                            onClick = { dispatch(AppIntent.SetUploadMode(UploadMode.UploadOnly)) }, label = { Text("仅上传不提审") })
                    }
                    Row {
                        TextButton(onClick = { dispatch(AppIntent.SelectAllMarkets) }) { Text("全选") }
                        TextButton(onClick = { dispatch(AppIntent.InvertMarkets) }) { Text("反选") }
                    }
                    Market.entries.filter { it != Market.GooglePlay }.forEach { market ->
                        Row {
                            Checkbox(checked = market in state.selectedMarkets, enabled = market in state.selectableMarkets && !state.publishing,
                                onCheckedChange = { dispatch(AppIntent.ToggleMarket(market)) })
                            Text(market.title + if (market == Market.Xiaomi && state.uploadMode == UploadMode.UploadOnly) "（不支持仅上传）" else "")
                        }
                    }
                    Button(enabled = !state.publishing && info != null && state.selectedMarkets.intersect(state.selectableMarkets).isNotEmpty(),
                        onClick = { dispatch(AppIntent.PublishDomestic) }) {
                        Text(if (state.publishing) "发布进行中…" else if (state.uploadMode == UploadMode.UploadOnly) "仅上传" else "上传并提交审核")
                    }
                    state.tasks.forEach { (market, task) -> Text("${market.title} · ${task.message}",
                        color = if (task.phase == UploadPhase.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) }
                }
                if (state.tab == MarketTab.Domestic) TextButton(onClick = {
                    Market.entries.filter { it != Market.GooglePlay }.forEach { dispatch(AppIntent.RefreshMarket(it)) }
                }) { Text("刷新全部市场") }
                Text("${Market.entries.count { it.configured(profile.markets[it].orEmpty()) }} / 6 个市场已配置")
                Market.entries.filter { (it == Market.GooglePlay) == (state.tab == MarketTab.GooglePlay) }.forEach { market ->
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("${market.title} · ${market.status(profile.markets[market].orEmpty())}")
                        TextButton(onClick = { dispatch(AppIntent.OpenCredentials(market)) }) { Text("配置") }
                        TextButton(onClick = { runCatching { uriHandler.openUri(market.consoleUrl) } }) { Text("后台") }
                        if (market != Market.GooglePlay) TextButton(onClick = { dispatch(AppIntent.RefreshMarket(market)) },
                            enabled = market.configured(profile.markets[market].orEmpty()) && state.statuses[market]?.loading != true) { Text("刷新") }
                    }
                    state.statuses[market]?.let { status ->
                        if (status.loading) LinearProgressIndicator() else {
                            Text(status.error ?: "${if (market == Market.Xiaomi && status.warning != null) "线上版本：" else "当前版本："}${status.versionName ?: "未知版本"} (${status.versionCode ?: "未知"}) · ${status.status}")
                            status.warning?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            if (status.error == null) Text(formatMarketTime(status.updatedAt))
                            status.error?.let { error -> TextButton(onClick = { detail = error }) { Text("查看错误详情") } }
                            status.notes?.let { text -> TextButton(onClick = { detail = text }) { Text("更新说明：$text", maxLines = 2) } }
                            status.opinion?.let { text -> TextButton(onClick = { detail = text }) { Text("审核意见：$text", maxLines = 2) } }
                        }
                    }
                }
            }
        }
    }
    detail?.let { text -> AlertDialog(onDismissRequest = { detail = null }, title = { Text("详情") },
        text = { Text(text, modifier = Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { clipboard.setText(AnnotatedString(text)) }) { Text("一键复制") } },
        dismissButton = { TextButton(onClick = { detail = null }) { Text("关闭") } }) }
    state.profileEditor?.let { editor -> AlertDialog(onDismissRequest = { dispatch(AppIntent.CloseProfileEditor) }, title = { Text("新增应用配置") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(editor.packageName, { dispatch(AppIntent.EditPackageName(it)) }, label = { Text("包名") }, singleLine = true)
            OutlinedTextField(editor.displayName, { dispatch(AppIntent.EditDisplayName(it)) }, label = { Text("应用名（选填）") }, singleLine = true)
        } }, confirmButton = { TextButton(onClick = {
            dispatch(AppIntent.SaveProfileEditor)
        }) { Text("保存") } }, dismissButton = { TextButton(onClick = { dispatch(AppIntent.CloseProfileEditor) }) { Text("取消") } })
    }
    if (state.play.confirmPublish) AlertDialog(onDismissRequest = { dispatch(AppIntent.PlayCancelPublish) },
        title = { Text(if (state.play.uploadOnly) "确认保存正式版草稿" else "确认提交正式版全量发布") },
        text = { Text("包名：${state.selectedPackage}\n文件：${state.aab?.fileName}\n轨道：production\n可能一并提交 Console 中的其他待审变更。操作期间请勿在其他客户端修改应用。") },
        confirmButton = { TextButton(onClick = { dispatch(AppIntent.PlayConfirmPublish) }) { Text("确认") } },
        dismissButton = { TextButton(onClick = { dispatch(AppIntent.PlayCancelPublish) }) { Text("取消") } })
    if (state.play.confirmUnlock) AlertDialog(onDismissRequest = { dispatch(AppIntent.PlayCancelUnlock) },
        title = { Text("确认已核实发布结果") }, text = { Text("请先在 Play Console 核实上次提交是否成功，确认可重试后再解除锁定。") },
        confirmButton = { TextButton(onClick = { dispatch(AppIntent.PlayConfirmUnlock) }) { Text("已核实，解除锁定") } },
        dismissButton = { TextButton(onClick = { dispatch(AppIntent.PlayCancelUnlock) }) { Text("取消") } })
    if (state.confirmExport) AlertDialog(onDismissRequest = { dispatch(AppIntent.CancelExport) },
        title = { Text("导出包含明文凭证") }, text = { Text("请妥善保管导出的 JSON 文件，避免公开分享。") },
        confirmButton = { TextButton(onClick = { dispatch(AppIntent.ExportProfile) }) { Text("继续导出") } },
        dismissButton = { TextButton(onClick = { dispatch(AppIntent.CancelExport) }) { Text("取消") } })
    state.pendingImport?.let { profile -> AlertDialog(onDismissRequest = { dispatch(AppIntent.CancelImport) },
        title = { Text("覆盖已有配置？") }, text = { Text(profile.packageName) },
        confirmButton = { TextButton(onClick = { dispatch(AppIntent.ConfirmImport) }) { Text("覆盖") } },
        dismissButton = { TextButton(onClick = { dispatch(AppIntent.CancelImport) }) { Text("取消") } }) }
    state.credentialEditor?.let { editor -> AlertDialog(onDismissRequest = { dispatch(AppIntent.CloseCredentials) },
        title = { Text("${editor.market.title}凭证") },
        text = { Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            editor.market.fields.forEach { field ->
                OutlinedTextField(value = editor.fields[field.key].orEmpty(),
                    onValueChange = { dispatch(AppIntent.EditCredential(field.key, it)) },
                    label = { Text(field.label) }, modifier = Modifier.fillMaxWidth(),
                    visualTransformation = if (field.secret && field.key !in editor.visible) PasswordVisualTransformation() else VisualTransformation.None,
                    trailingIcon = if (field.secret) ({ TextButton(onClick = { dispatch(AppIntent.ToggleCredentialVisibility(field.key)) }) {
                        Text(if (field.key in editor.visible) "隐藏" else "显示") } }) else null)
            }
            if (editor.market == Market.Xiaomi || editor.market == Market.GooglePlay)
                TextButton(onClick = { dispatch(AppIntent.ImportCredentialFile) }) {
                    Text(if (editor.market == Market.GooglePlay) "导入服务账号 JSON" else "导入公钥 / 证书") }
            if (editor.market == Market.GooglePlay) {
                val email = remember(editor.fields) { runCatching {
                    val obj = Json.parseToJsonElement(editor.fields["serviceAccountJson"].orEmpty()).jsonObject
                    if (obj["type"]?.jsonPrimitive?.content == "service_account") obj["client_email"]?.jsonPrimitive?.content else null
                }.getOrNull() }
                email?.let { Text("服务账号：$it\n请在 Play Console 邀请此邮箱并授予目标应用权限。") }
            }
            Text(editor.market.guide)
            TextButton(onClick = { runCatching { uriHandler.openUri(editor.market.guideUrl) } }) { Text("官方文档 / 开发者平台") }
            Text("全部留空保存可清除该市场凭证。")
        } },
        confirmButton = { TextButton(onClick = { dispatch(AppIntent.SaveCredentials) }) { Text("保存") } },
        dismissButton = { TextButton(onClick = { dispatch(AppIntent.CloseCredentials) }) { Text("取消") } }) }
    state.error?.let { error -> AlertDialog(onDismissRequest = { dispatch(AppIntent.DismissError) },
        title = { Text("提示") }, text = { Text(error) }, confirmButton = {
            TextButton(onClick = { dispatch(AppIntent.DismissError) }) { Text("确定") }
        }) }
}
