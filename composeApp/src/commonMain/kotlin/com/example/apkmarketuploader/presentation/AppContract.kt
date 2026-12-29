package com.example.apkmarketuploader.presentation

/** Immutable UI snapshot. Widgets render state and dispatch intents only. */
data class AppState(
    val tab: MarketTab = MarketTab.Domestic,
    val profiles: List<AppProfile> = emptyList(),
    val selectedPackage: String? = null,
    val error: String? = null,
    val profileEditor: ProfileEditor? = null,
)

data class ProfileEditor(val packageName: String = "", val displayName: String = "")

enum class MarketTab { Domestic, GooglePlay }
data class AppProfile(val packageName: String, val displayName: String = "")

sealed interface AppIntent {
    data class SelectTab(val tab: MarketTab) : AppIntent
    data class AddProfile(val packageName: String, val displayName: String) : AppIntent
    data class SelectProfile(val packageName: String) : AppIntent
    data object OpenProfileEditor : AppIntent
    data object CloseProfileEditor : AppIntent
    data class EditPackageName(val value: String) : AppIntent
    data class EditDisplayName(val value: String) : AppIntent
    data object SaveProfileEditor : AppIntent
    data object DismissError : AppIntent
}

/** Pure reducer: state transitions have no file or network side effects. */
fun reduce(state: AppState, intent: AppIntent): AppState = when (intent) {
    is AppIntent.SelectTab -> state.copy(tab = intent.tab)
    is AppIntent.SelectProfile -> if (state.profiles.any { it.packageName == intent.packageName })
        state.copy(selectedPackage = intent.packageName) else state
    is AppIntent.AddProfile -> {
        val name = intent.packageName.trim()
        when {
            !Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+").matches(name) ->
                state.copy(error = "请输入有效包名")
            state.profiles.any { it.packageName == name } -> state.copy(error = "该包名已存在")
            else -> state.copy(profiles = state.profiles + AppProfile(name, intent.displayName.trim()),
                selectedPackage = name, error = null)
        }
    }
    AppIntent.OpenProfileEditor -> state.copy(profileEditor = ProfileEditor())
    AppIntent.CloseProfileEditor -> state.copy(profileEditor = null)
    is AppIntent.EditPackageName -> state.copy(profileEditor = state.profileEditor?.copy(packageName = intent.value))
    is AppIntent.EditDisplayName -> state.copy(profileEditor = state.profileEditor?.copy(displayName = intent.value))
    AppIntent.SaveProfileEditor -> state.profileEditor?.let { editor ->
        val next = reduce(state, AppIntent.AddProfile(editor.packageName, editor.displayName))
        if (next.error == null) next.copy(profileEditor = null) else next
    } ?: state
    AppIntent.DismissError -> state.copy(error = null)
}
