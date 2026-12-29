package com.example.apkmarketuploader.presentation

/** Immutable UI snapshot. Widgets render state and dispatch intents only. */
data class AppState(
    val tab: MarketTab = MarketTab.Domestic,
    val profiles: List<AppProfile> = emptyList(),
    val selectedPackage: String? = null,
    val error: String? = null,
    val play: PlayState = PlayState(),
    val uploadMode: UploadMode = UploadMode.UploadAndSubmit,
    val selectedMarkets: Set<Market> = emptySet(),
    val domesticNotes: Map<String, String> = emptyMap(),
    val googleNotes: Map<String, String> = emptyMap(),
    val tasks: Map<Market, UploadTask> = emptyMap(),
    val publishing: Boolean = false,
    val statuses: Map<Market, MarketStatus> = emptyMap(),
    val apk: PackageInfo? = null,
    val aab: PackageInfo? = null,
    val credentialEditor: CredentialEditor? = null,
    val pendingImport: AppProfile? = null,
    val confirmExport: Boolean = false,
    val busy: Boolean = true,
    val profileEditor: ProfileEditor? = null,
)

data class ProfileEditor(val packageName: String = "", val displayName: String = "")

enum class MarketTab { Domestic, GooglePlay }
data class AppProfile(val packageName: String, val displayName: String = "", val markets: Map<Market, Map<String, String>> = emptyMap())

sealed interface AppIntent {
    data class PlayRefresh(val force: Boolean = false) : AppIntent
    data class PlayQueryFinished(val profile: AppProfile, val generation: Long, val releases: List<PlayRelease>, val error: String?) : AppIntent
    data class PlaySetUploadOnly(val value: Boolean) : AppIntent
    data object PlayRequestPublish : AppIntent
    data object PlayCancelPublish : AppIntent
    data object PlayConfirmPublish : AppIntent
    data class PlayPublishFinished(val result: PlayResult) : AppIntent
    data object PlayRequestUnlock : AppIntent
    data object PlayConfirmUnlock : AppIntent
    data object PlayCancelUnlock : AppIntent
    data object PublishDomestic : AppIntent
    data class PublishTaskChanged(val market: Market, val task: UploadTask) : AppIntent
    data class PublishDomesticFinished(val error: String? = null) : AppIntent
    data class SetUploadMode(val mode: UploadMode) : AppIntent
    data class ToggleMarket(val market: Market) : AppIntent
    data object SelectAllMarkets : AppIntent
    data object InvertMarkets : AppIntent
    data class EditReleaseNotes(val text: String, val google: Boolean) : AppIntent
    data class RestorePublishPreferences(val preferences: PublishPreferences) : AppIntent
    data object RefreshAllMarkets : AppIntent
    data class RefreshMarket(val market: Market, val force: Boolean = false) : AppIntent
    data class QueryFinished(val market: Market, val profile: AppProfile, val generation: Long, val result: MarketStatus) : AppIntent
    data class MarketLoading(val market: Market) : AppIntent
    data class DropPackage(val paths: List<String>, val aab: Boolean) : AppIntent
    data class ChoosePackage(val aab: Boolean) : AppIntent
    data class PackageSelected(val aab: Boolean, val info: PackageInfo?) : AppIntent
    data class OpenCredentials(val market: Market) : AppIntent
    data class EditCredential(val key: String, val value: String) : AppIntent
    data class ToggleCredentialVisibility(val key: String) : AppIntent
    data object CloseCredentials : AppIntent
    data object SaveCredentials : AppIntent
    data class CredentialsValidated(val fields: Map<String, String>) : AppIntent
    data object ImportProfile : AppIntent
    data class ProfileImported(val profile: AppProfile) : AppIntent
    data object ConfirmImport : AppIntent
    data object CancelImport : AppIntent
    data object RequestExport : AppIntent
    data object ExportProfile : AppIntent
    data object CancelExport : AppIntent
    data class DropCredentialFile(val paths: List<String>) : AppIntent
    data object ImportCredentialFile : AppIntent
    data class Restore(val profiles: List<AppProfile>, val selectedPackage: String?) : AppIntent
    data class PersistenceFailed(val message: String) : AppIntent
    data class DeleteProfile(val packageName: String) : AppIntent
    data object DeleteSelectedProfile : AppIntent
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
    is AppIntent.PlayRefresh -> state.copy(play = state.play.copy(loading = true))
    is AppIntent.PlayQueryFinished -> state.copy(play = state.play.copy(loading = false, releases = intent.releases, message = intent.error ?: state.play.message))
    is AppIntent.PlaySetUploadOnly -> state.copy(play = state.play.copy(uploadOnly = intent.value))
    AppIntent.PlayRequestPublish -> state.copy(play = state.play.copy(confirmPublish = true))
    AppIntent.PlayCancelPublish -> state.copy(play = state.play.copy(confirmPublish = false))
    AppIntent.PlayConfirmPublish -> state.copy(play = state.play.copy(publishing = true, confirmPublish = false, message = "正在上传与提交…"))
    is AppIntent.PlayPublishFinished -> state.copy(play = state.play.copy(publishing = false, message = intent.result.message,
        retryLocked = state.play.retryLocked || intent.result.uncertain))
    AppIntent.PlayRequestUnlock -> state.copy(play = state.play.copy(confirmUnlock = true))
    AppIntent.PlayCancelUnlock -> state.copy(play = state.play.copy(confirmUnlock = false))
    AppIntent.PlayConfirmUnlock -> state.copy(play = state.play.copy(retryLocked = false, confirmUnlock = false))
    AppIntent.PublishDomestic -> state.copy(publishing = true, tasks = emptyMap())
    is AppIntent.PublishTaskChanged -> state.copy(tasks = state.tasks + (intent.market to intent.task))
    is AppIntent.PublishDomesticFinished -> state.copy(publishing = false, error = intent.error ?: state.error)
    is AppIntent.SetUploadMode -> {
        val changed = state.copy(uploadMode = intent.mode)
        changed.copy(selectedMarkets = changed.selectedMarkets.intersect(changed.selectableMarkets))
    }
    is AppIntent.ToggleMarket -> if (intent.market !in state.selectableMarkets) state else state.copy(
        selectedMarkets = if (intent.market in state.selectedMarkets) state.selectedMarkets - intent.market else state.selectedMarkets + intent.market)
    AppIntent.SelectAllMarkets -> state.copy(selectedMarkets = state.selectableMarkets)
    AppIntent.InvertMarkets -> state.copy(selectedMarkets = state.selectableMarkets - state.selectedMarkets)
    is AppIntent.EditReleaseNotes -> state.selectedPackage?.let { name ->
        if (intent.google) state.copy(googleNotes = state.googleNotes + (name to intent.text))
        else state.copy(domesticNotes = state.domesticNotes + (name to intent.text))
    } ?: state
    is AppIntent.RestorePublishPreferences -> state.copy(uploadMode = intent.preferences.mode,
        domesticNotes = intent.preferences.domesticNotes, googleNotes = intent.preferences.googleNotes)
    is AppIntent.QueryFinished -> state.copy(statuses = state.statuses + (intent.market to intent.result))
    is AppIntent.MarketLoading -> state.copy(statuses = state.statuses + (intent.market to (state.statuses[intent.market] ?: MarketStatus()).copy(loading = true)))
    AppIntent.RefreshAllMarkets, is AppIntent.RefreshMarket -> state
    is AppIntent.DropPackage, is AppIntent.ChoosePackage -> state
    is AppIntent.PackageSelected -> if (intent.aab) state.copy(aab = intent.info) else state.copy(apk = intent.info, selectedMarkets = state.selectableMarkets, tasks = emptyMap())
    is AppIntent.OpenCredentials -> state.copy(credentialEditor = CredentialEditor(intent.market,
        state.profiles.firstOrNull { it.packageName == state.selectedPackage }?.markets?.get(intent.market).orEmpty()))
    is AppIntent.EditCredential -> state.copy(credentialEditor = state.credentialEditor?.let {
        it.copy(fields = it.fields + (intent.key to intent.value)) })
    is AppIntent.ToggleCredentialVisibility -> state.copy(credentialEditor = state.credentialEditor?.let {
        it.copy(visible = if (intent.key in it.visible) it.visible - intent.key else it.visible + intent.key) })
    AppIntent.CloseCredentials -> state.copy(credentialEditor = null)
    is AppIntent.CredentialsValidated -> state.credentialEditor?.let { editor ->
        state.copy(profiles = state.profiles.map { profile ->
            if (profile.packageName != state.selectedPackage) profile else profile.copy(markets =
                if (intent.fields.isEmpty()) profile.markets - editor.market
                else profile.markets + (editor.market to intent.fields))
        }, credentialEditor = null)
    } ?: state
    is AppIntent.ProfileImported -> if (state.profiles.any { it.packageName == intent.profile.packageName })
        state.copy(pendingImport = intent.profile) else state.copy(profiles = state.profiles + intent.profile,
            selectedPackage = intent.profile.packageName, apk = null, aab = null)
    AppIntent.ConfirmImport -> state.pendingImport?.let { profile -> state.copy(
        profiles = state.profiles.filterNot { it.packageName == profile.packageName } + profile,
        selectedPackage = profile.packageName, pendingImport = null, apk = null, aab = null) } ?: state
    AppIntent.CancelImport -> state.copy(pendingImport = null)
    AppIntent.RequestExport -> state.copy(confirmExport = state.selectedPackage != null)
    AppIntent.CancelExport, AppIntent.ExportProfile -> state.copy(confirmExport = false)
    AppIntent.ImportProfile, AppIntent.SaveCredentials, AppIntent.ImportCredentialFile, is AppIntent.DropCredentialFile -> state
    is AppIntent.Restore -> state.copy(profiles = intent.profiles,
        selectedPackage = intent.selectedPackage?.takeIf { name -> intent.profiles.any { it.packageName == name } }
            ?: intent.profiles.firstOrNull()?.packageName, busy = false)
    is AppIntent.PersistenceFailed -> state.copy(error = intent.message, busy = false)
    is AppIntent.DeleteProfile -> {
        val remaining = state.profiles.filterNot { it.packageName == intent.packageName }
        state.copy(profiles = remaining, selectedPackage = if (state.selectedPackage == intent.packageName)
            remaining.firstOrNull()?.packageName else state.selectedPackage)
    }
    AppIntent.DeleteSelectedProfile -> {
        val remaining = state.profiles.filterNot { it.packageName == state.selectedPackage }
        state.copy(profiles = remaining, selectedPackage = remaining.firstOrNull()?.packageName)
    }
    is AppIntent.SelectTab -> state.copy(tab = intent.tab)
    is AppIntent.SelectProfile -> if (state.profiles.any { it.packageName == intent.packageName })
        state.copy(selectedPackage = intent.packageName, apk = null, aab = null) else state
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
