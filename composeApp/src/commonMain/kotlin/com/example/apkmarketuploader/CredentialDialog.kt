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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.apkmarketuploader.presentation.*
import kotlinx.serialization.json.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CredentialDialog(editor: CredentialEditor, dispatch: (AppIntent) -> Unit) {
    val uri = LocalUriHandler.current
    var helpTab by remember(editor.market) { mutableStateOf(0) }
    val formScroll = rememberScrollState()
    val stepsScroll = rememberScrollState()
    val pitfallsScroll = rememberScrollState()
    var publicKeyHovered by remember(editor.market) { mutableStateOf(false) }
    val smallShape = RoundedCornerShape(6.dp)
    Dialog(onDismissRequest = { dispatch(AppIntent.CloseCredentials) },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.width(980.dp).heightIn(max = 720.dp), shape = RoundedCornerShape(8.dp),
            color = Color.White, border = BorderStroke(1.dp, BorderColor), shadowElevation = 12.dp) {
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MarketBadge(editor.market)
                    Column(Modifier.weight(1f)) {
                        Text("${editor.market.title} · 凭证配置", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text("按当前应用包名保存，填写完整后即可查询与发布", color = SecondaryText, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { runCatching { uri.openUri(editor.market.guideUrl) } }) { Text("官方文档 ↗") }
                    TextButton(onClick = { dispatch(AppIntent.CloseCredentials) }) { Text("关闭") }
                }
                HorizontalDivider(color = BorderColor)
                Row(Modifier.weight(1f, fill = false).heightIn(min = 350.dp, max = 530.dp)) {
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(formScroll).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("API 凭证", fontWeight = FontWeight.SemiBold)
                        if (editor.market == Market.GooglePlay || editor.market == Market.Xiaomi) {
                            OutlinedButton(onClick = { dispatch(AppIntent.ImportCredentialFile) }, shape = smallShape) {
                                ToolIcon("import"); Spacer(Modifier.width(6.dp))
                                Text(if (editor.market == Market.GooglePlay) "导入服务账号 JSON" else "导入公钥 / 证书")
                            }
                        }
                        editor.market.fields.forEach { field ->
                            val multiline = field.key == "publicKey" || field.key == "serviceAccountJson"
                            val hint = when {
                                field.key == "publicKey" -> "拖入 .cer / .der / .pem 文件，或粘贴完整公钥"
                                field.key == "privateKey" && editor.market == Market.Xiaomi -> "重置过私钥后请填写最新整串，不再使用登录密码"
                                field.key == "userName" -> "开发者站登录邮箱，不是手机号或昵称"
                                field.key == "clientId" && editor.market == Market.Oppo -> "服务端应用分配的 19 位 Client ID，不是移动应用 AppID"
                                field.key == "serviceAccountJson" -> "导入 Google 下载的 JSON，或粘贴完整内容"
                                else -> null
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(field.label + " *", style = MaterialTheme.typography.labelLarge)
                                OutlinedTextField(value = editor.fields[field.key].orEmpty(),
                                    onValueChange = { dispatch(AppIntent.EditCredential(field.key, it)) },
                                    modifier = Modifier.fillMaxWidth().then(if (field.key == "publicKey") Modifier.packageDropTarget(onHover = { publicKeyHovered = it }) {
                                        dispatch(AppIntent.DropCredentialFile(it))
                                    } else Modifier),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        unfocusedContainerColor = if (field.key == "publicKey" && publicKeyHovered) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                        unfocusedBorderColor = if (field.key == "publicKey" && publicKeyHovered) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                                    shape = smallShape, singleLine = !multiline, minLines = if (multiline) 3 else 1,
                                    maxLines = if (multiline) 5 else 1,
                                    textStyle = MaterialTheme.typography.bodySmall,
                                    visualTransformation = if (field.secret && field.key !in editor.visible) PasswordVisualTransformation() else VisualTransformation.None,
                                    trailingIcon = if (field.secret) ({ TextButton(onClick = { dispatch(AppIntent.ToggleCredentialVisibility(field.key)) }) {
                                        Text(if (field.key in editor.visible) "隐藏" else "显示", style = MaterialTheme.typography.labelSmall)
                                    } }) else null)
                                hint?.let { Text(if (field.key == "publicKey" && publicKeyHovered) "松开鼠标，导入公钥文件" else it, color = if (field.key == "publicKey" && publicKeyHovered) MaterialTheme.colorScheme.primary else SecondaryText, style = MaterialTheme.typography.labelSmall) }
                            }
                        }
                        if (editor.market == Market.GooglePlay) {
                            val email = remember(editor.fields) { runCatching {
                                val obj = Json.parseToJsonElement(editor.fields["serviceAccountJson"].orEmpty()).jsonObject
                                if (obj["type"]?.jsonPrimitive?.content == "service_account") obj["client_email"]?.jsonPrimitive?.content else null
                            }.getOrNull() }
                            email?.let {
                                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = smallShape) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("服务账号邮箱", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
                                        androidx.compose.foundation.text.selection.SelectionContainer { Text(it, style = MaterialTheme.typography.bodySmall) }
                                        Text("请在 Play Console 邀请此邮箱，并授予目标应用发布权限。", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                    VerticalDivider(color = BorderColor)
                    Column(Modifier.weight(1f).fillMaxHeight().background(MutedSurface).padding(20.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = helpTab == 0, onClick = { helpTab = 0 }, label = { Text("获取步骤") }, shape = smallShape)
                            FilterChip(selected = helpTab == 1, onClick = { helpTab = 1 }, label = { Text("避坑 / 常见问题") }, shape = smallShape)
                        }
                        Spacer(Modifier.height(12.dp))
                        Column(Modifier.weight(1f).verticalScroll(if (helpTab == 0) stepsScroll else pitfallsScroll),
                            verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            (if (helpTab == 0) editor.market.guideSteps else editor.market.guidePitfalls).forEachIndexed { index, text ->
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Surface(color = if (helpTab == 0) MaterialTheme.colorScheme.primaryContainer else Color(0xFFFFF0D9), shape = RoundedCornerShape(4.dp)) {
                                        Text(if (helpTab == 0) "${index + 1}" else "!", Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                            color = if (helpTab == 0) MaterialTheme.colorScheme.primary else Color(0xFF996317), style = MaterialTheme.typography.labelMedium)
                                    }
                                    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = BorderColor)
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("全部留空保存可清除该市场凭证", color = SecondaryText, style = MaterialTheme.typography.labelMedium)
                        Text("凭证当前未加密存储；导出的配置包含敏感字段。", color = SecondaryText, style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(onClick = { dispatch(AppIntent.CloseCredentials) }, shape = smallShape) { Text("取消") }
                    Button(onClick = { dispatch(AppIntent.SaveCredentials) }, shape = smallShape) { Text("保存配置") }
                }
            }
        }
    }
}
