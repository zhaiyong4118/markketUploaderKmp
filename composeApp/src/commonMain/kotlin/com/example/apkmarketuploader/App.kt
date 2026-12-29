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
    PublisherTheme {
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
    DesktopHome(state, dispatch, onOpenLogs, onDetail = { detail = it })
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
                    label = { Text(field.label) }, modifier = Modifier.fillMaxWidth().then(
                        if (editor.market == Market.Xiaomi && field.key == "publicKey") Modifier.packageDropTarget {
                            dispatch(AppIntent.DropCredentialFile(it))
                        } else Modifier),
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
