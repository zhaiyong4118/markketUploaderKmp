package com.example.apkmarketuploader

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.apkmarketuploader.presentation.*

@Composable
fun App() {
    var state by remember { mutableStateOf(AppState()) }
    val dispatch: (AppIntent) -> Unit = { state = reduce(state, it) }
    MaterialTheme {
        AppScreen(state, dispatch)
    }
}

@Composable
private fun AppScreen(state: AppState, dispatch: (AppIntent) -> Unit) {
    var showAdd by remember { mutableStateOf(false) }
    var packageName by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("APK 发布台", style = MaterialTheme.typography.headlineMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MarketTab.entries.forEach { tab ->
                    FilterChip(selected = state.tab == tab,
                        onClick = { dispatch(AppIntent.SelectTab(tab)) },
                        label = { Text(if (tab == MarketTab.Domestic) "国内市场" else "Google Play") })
                }
            }
            if (state.profiles.isEmpty()) Text("还没有应用配置")
            state.profiles.forEach { profile ->
                FilterChip(selected = profile.packageName == state.selectedPackage,
                    onClick = { dispatch(AppIntent.SelectProfile(profile.packageName)) },
                    label = { Text("${profile.displayName.ifBlank { profile.packageName }} · ${profile.packageName}") })
            }
            Button(onClick = { showAdd = true }) { Text("新增配置") }
            Text("配置持久化与市场发布功能正在移植。", style = MaterialTheme.typography.bodySmall)
        }
    }
    if (showAdd) AlertDialog(onDismissRequest = { showAdd = false }, title = { Text("新增应用配置") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(packageName, { packageName = it }, label = { Text("包名") }, singleLine = true)
            OutlinedTextField(displayName, { displayName = it }, label = { Text("应用名（选填）") }, singleLine = true)
        } }, confirmButton = { TextButton(onClick = {
            dispatch(AppIntent.AddProfile(packageName, displayName))
            showAdd = false
        }) { Text("保存") } }, dismissButton = { TextButton(onClick = { showAdd = false }) { Text("取消") } })
    state.error?.let { error -> AlertDialog(onDismissRequest = { dispatch(AppIntent.DismissError) },
        title = { Text("提示") }, text = { Text(error) }, confirmButton = {
            TextButton(onClick = { dispatch(AppIntent.DismissError) }) { Text("确定") }
        }) }
}
