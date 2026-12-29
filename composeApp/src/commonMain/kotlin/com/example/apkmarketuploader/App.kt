package com.example.apkmarketuploader

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.apkmarketuploader.presentation.*

@Composable
fun App() {
    val store = remember { AppStore() }
    val state by store.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    DisposableEffect(store) { onDispose { store.close() } }
    LaunchedEffect(store) {
        store.effects.collect { effect ->
            when (effect) {
                is AppEffect.ProfileCreated -> snackbar.showSnackbar("已新增配置：${effect.packageName}")
            }
        }
    }
    MaterialTheme {
        Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
            Box(Modifier.padding(padding)) { AppScreen(state, store::dispatch) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppScreen(state: AppState, dispatch: (AppIntent) -> Unit) {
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
            Button(onClick = { dispatch(AppIntent.OpenProfileEditor) }) { Text("新增配置") }
            Text("配置持久化与市场发布功能正在移植。", style = MaterialTheme.typography.bodySmall)
        }
    }
    state.profileEditor?.let { editor -> AlertDialog(onDismissRequest = { dispatch(AppIntent.CloseProfileEditor) }, title = { Text("新增应用配置") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(editor.packageName, { dispatch(AppIntent.EditPackageName(it)) }, label = { Text("包名") }, singleLine = true)
            OutlinedTextField(editor.displayName, { dispatch(AppIntent.EditDisplayName(it)) }, label = { Text("应用名（选填）") }, singleLine = true)
        } }, confirmButton = { TextButton(onClick = {
            dispatch(AppIntent.SaveProfileEditor)
        }) { Text("保存") } }, dismissButton = { TextButton(onClick = { dispatch(AppIntent.CloseProfileEditor) }) { Text("取消") } })
    }
    state.error?.let { error -> AlertDialog(onDismissRequest = { dispatch(AppIntent.DismissError) },
        title = { Text("提示") }, text = { Text(error) }, confirmButton = {
            TextButton(onClick = { dispatch(AppIntent.DismissError) }) { Text("确定") }
        }) }
}
