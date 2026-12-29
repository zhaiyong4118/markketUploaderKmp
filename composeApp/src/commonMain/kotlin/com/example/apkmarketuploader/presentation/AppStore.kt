package com.example.apkmarketuploader.presentation

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

sealed interface AppEffect {
    data class Notice(val message: String) : AppEffect
    data class ProfileCreated(val packageName: String) : AppEffect
}

/** Single UI consumer. Channel buffers one-shot effects until the view receives them. */
class AppStore(private val repository: ProfileRepository, private val scope: CoroutineScope, private val desktop: DesktopServices, private val queries: MarketQueries, private val publisher: DomesticPublisher, private val googlePlay: GooglePlay) {
    private var generation = 0L
    private val refreshTimes = mutableMapOf<Market, kotlin.time.TimeMark>()
    private val intents = Channel<AppIntent>(Channel.UNLIMITED)
    private val mutableState = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = mutableState.asStateFlow()
    private val effectChannel = Channel<AppEffect>(Channel.UNLIMITED)
    val effects = effectChannel.receiveAsFlow()

    private var playJob: Job? = null
    private var playRefreshTime: kotlin.time.TimeMark? = null
    private var publishJob: Job? = null
    private val worker = scope.launch {
        try {
            val saved = repository.load()
            mutableState.value = reduce(mutableState.value, AppIntent.Restore(saved.profiles, saved.selectedPackage))
            mutableState.value = reduce(mutableState.value, AppIntent.RestorePublishPreferences(saved.preferences))
            dispatch(AppIntent.PlayRefresh(force = true))
            Market.entries.filter { it != Market.GooglePlay }.forEach { dispatch(AppIntent.RefreshMarket(it, force = true)) }
        } catch (cancelled: CancellationException) { throw cancelled
        } catch (_: Exception) {
            mutableState.value = reduce(mutableState.value, AppIntent.PersistenceFailed("配置读取失败，请检查应用数据目录；未覆盖原文件"))
            mutableState.value = mutableState.value.copy(busy = true)
            for (intent in intents) if (intent == AppIntent.DismissError) mutableState.value = reduce(mutableState.value, intent)
            return@launch
        }
        for (intent in intents) process(intent)
    }

    // Called on the UI dispatcher; asynchronous services must dispatch results there too.
    fun dispatch(intent: AppIntent) { intents.trySend(intent) }

    private suspend fun process(intent: AppIntent) {
        val currentState = mutableState.value
        val configMutation = intent is AppIntent.DeleteProfile || intent is AppIntent.SelectProfile || intent == AppIntent.DeleteSelectedProfile ||
            intent == AppIntent.ImportProfile || intent == AppIntent.ConfirmImport || intent == AppIntent.SaveCredentials ||
            intent == AppIntent.SaveProfileEditor || intent is AppIntent.AddProfile || intent is AppIntent.ProfileImported || intent is AppIntent.CredentialsValidated
        val domesticMutation = intent is AppIntent.SetUploadMode || intent is AppIntent.ToggleMarket ||
            intent == AppIntent.SelectAllMarkets || intent == AppIntent.InvertMarkets ||
            (intent is AppIntent.ChoosePackage && !intent.aab) || (intent is AppIntent.DropPackage && !intent.aab) ||
            (intent is AppIntent.PackageSelected && !intent.aab) || (intent is AppIntent.EditReleaseNotes && !intent.google)
        val playMutation = intent is AppIntent.PlaySetUploadOnly || intent == AppIntent.PlayRequestPublish ||
            (intent is AppIntent.ChoosePackage && intent.aab) || (intent is AppIntent.DropPackage && intent.aab) ||
            (intent is AppIntent.PackageSelected && intent.aab) || (intent is AppIntent.EditReleaseNotes && intent.google)
        if (((currentState.publishing || currentState.play.publishing) && configMutation) ||
            (currentState.publishing && domesticMutation) || (currentState.play.publishing && playMutation)) {
            effectChannel.trySend(AppEffect.Notice("发布期间不能修改对应配置或选项")); return
        }
        try {
            when (intent) {
                AppIntent.RefreshAllMarkets -> {
                    val snapshot = mutableState.value
                    val profile = snapshot.profiles.firstOrNull { it.packageName == snapshot.selectedPackage } ?: return
                    val targets = Market.entries.filter { it != Market.GooglePlay && it.configured(profile.markets[it].orEmpty()) }
                    if (targets.isEmpty() || targets.any { snapshot.statuses[it]?.loading == true }) return
                    if (targets.any { refreshTimes[it]?.elapsedNow()?.inWholeSeconds?.let { seconds -> seconds < 5 } == true }) {
                        effectChannel.trySend(AppEffect.Notice("刷新过于频繁，请 5 秒后再试"))
                        return
                    }
                    targets.forEach { process(AppIntent.RefreshMarket(it, force = true)) }
                    return
                }
                is AppIntent.PlayRefresh -> {
                    val snapshot = mutableState.value
                    if (snapshot.play.publishing || snapshot.play.loading) return
                    val profile = snapshot.profiles.firstOrNull { it.packageName == snapshot.selectedPackage } ?: return
                    if (!Market.GooglePlay.configured(profile.markets[Market.GooglePlay].orEmpty())) return
                    if (!intent.force && playRefreshTime?.elapsedNow()?.inWholeSeconds?.let { it < 5 } == true) return
                    playRefreshTime = kotlin.time.TimeSource.Monotonic.markNow()
                    val requestGeneration = generation
                    mutableState.value = reduce(snapshot, intent)
                    scope.launch {
                        var error: String? = null
                        val releases = try { googlePlay.query(profile) }
                        catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) { error = "Google Play 查询失败，请检查服务账号、应用权限和网络"; emptyList() }
                        dispatch(AppIntent.PlayQueryFinished(profile, requestGeneration, releases, error))
                    }
                    return
                }
                is AppIntent.PlayQueryFinished -> {
                    val profile = mutableState.value.profiles.firstOrNull { it.packageName == mutableState.value.selectedPackage }
                    if (intent.profile != profile || intent.generation != generation) return
                }
                AppIntent.PlayRequestPublish, AppIntent.PlayConfirmPublish -> {
                    val snapshot = mutableState.value
                    val profile = snapshot.profiles.firstOrNull { it.packageName == snapshot.selectedPackage } ?: return
                    val aab = snapshot.aab ?: return
                    if (snapshot.play.publishing || snapshot.play.retryLocked || !Market.GooglePlay.configured(profile.markets[Market.GooglePlay].orEmpty())) return
                    if (intent == AppIntent.PlayRequestPublish) {
                        mutableState.value = reduce(snapshot, intent); return
                    }
                    if (!snapshot.play.confirmPublish) return
                    mutableState.value = reduce(snapshot, intent)
                    playJob = scope.launch {
                        val result = try { googlePlay.publish(profile, aab, snapshot.googleNotes[profile.packageName].orEmpty(), snapshot.play.uploadOnly) }
                        catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) { PlayResult("Google Play 发布失败，请在 Console 核实") }
                        dispatch(AppIntent.PlayPublishFinished(result))
                    }
                    return
                }
                is AppIntent.PlayPublishFinished -> {
                    mutableState.value = reduce(mutableState.value, intent)
                    dispatch(AppIntent.PlayRefresh(force = true)); return
                }
                AppIntent.PublishDomestic -> {
                    val snapshot = mutableState.value
                    if (snapshot.publishing || snapshot.busy) return
                    val profile = snapshot.profiles.firstOrNull { it.packageName == snapshot.selectedPackage } ?: return
                    val apk = snapshot.apk ?: return
                    val targets = snapshot.selectedMarkets.intersect(snapshot.selectableMarkets)
                    if (targets.isEmpty()) return
                    mutableState.value = reduce(snapshot, intent)
                    publishJob = scope.launch {
                        var failure: String? = null
                        try {
                            publisher.publish(profile, apk, targets, snapshot.uploadMode,
                                snapshot.domesticNotes[profile.packageName].orEmpty()) { market, task ->
                                dispatch(AppIntent.PublishTaskChanged(market, task))
                            }
                        } catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) { failure = "发布准备失败，请检查 APK 文件是否存在且可读取" }
                        finally { dispatch(AppIntent.PublishDomesticFinished(failure)) }
                    }
                    return
                }
                is AppIntent.PublishDomesticFinished -> {
                    mutableState.value = reduce(mutableState.value, intent)
                    dispatch(AppIntent.PlayRefresh(force = true))
            Market.entries.filter { it != Market.GooglePlay }.forEach { dispatch(AppIntent.RefreshMarket(it, force = true)) }
                    return
                }
                is AppIntent.RefreshMarket -> {
                    val profile = mutableState.value.profiles.firstOrNull { it.packageName == mutableState.value.selectedPackage } ?: return
                    if (!intent.market.configured(profile.markets[intent.market].orEmpty())) return
                    if (!intent.force && refreshTimes[intent.market]?.elapsedNow()?.inWholeSeconds?.let { it < 5 } == true) {
                        effectChannel.trySend(AppEffect.Notice("刷新过于频繁，请 5 秒后再试")); return
                    }
                    refreshTimes[intent.market] = kotlin.time.TimeSource.Monotonic.markNow()
                    val requestGeneration = generation
                    mutableState.value = reduce(mutableState.value, AppIntent.MarketLoading(intent.market))
                    scope.launch {
                        val result = try { queries.query(intent.market, profile) }
                        catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) { MarketStatus(error = "网络请求失败，请检查网络、代理或凭证") }
                        dispatch(AppIntent.QueryFinished(intent.market, profile, requestGeneration, result))
                    }
                    return
                }
                is AppIntent.QueryFinished -> {
                    val current = mutableState.value.profiles.firstOrNull { it.packageName == mutableState.value.selectedPackage }
                    if (intent.generation != generation || current != intent.profile) return
                }
                is AppIntent.DropPackage -> {
                    val extension = if (intent.aab) ".aab" else ".apk"
                    val path = intent.paths.firstOrNull { it.endsWith(extension, true) }
                    if (path == null) {
                        mutableState.value = mutableState.value.copy(error = if (intent.aab) "请拖入 AAB 文件" else "请拖入 APK 文件；AAB 请使用 Google Play 页面")
                    } else process(AppIntent.PackageSelected(intent.aab, desktop.inspectPackage(path, intent.aab)))
                    return
                }
                is AppIntent.ChoosePackage -> {
                    desktop.choosePackage(intent.aab)?.let { process(AppIntent.PackageSelected(intent.aab, it)) }
                    return
                }
                AppIntent.ImportProfile -> {
                    desktop.chooseImport()?.let { process(AppIntent.ProfileImported(ProfileTransfer.decode(it))) }
                    return
                }
                is AppIntent.DropCredentialFile -> {
                    val editor = mutableState.value.credentialEditor ?: return
                    val path = intent.paths.firstOrNull { it.substringAfterLast('.').lowercase() in setOf("pem", "cer", "der", "crt") } ?: return
                    val text = desktop.readCredentialFile(path, editor.market)
                    process(AppIntent.EditCredential("publicKey", text))
                    return
                }
                AppIntent.ImportCredentialFile -> {
                    val editor = mutableState.value.credentialEditor ?: return
                    desktop.chooseCredentialFile(editor.market)?.let { text ->
                        process(AppIntent.EditCredential(if (editor.market == Market.GooglePlay) "serviceAccountJson" else "publicKey", text))
                    }
                    return
                }
                AppIntent.SaveCredentials -> {
                    val editor = mutableState.value.credentialEditor ?: return
                    val cleaned = desktop.validateCredentials(editor.market, editor.fields)
                    process(AppIntent.CredentialsValidated(cleaned))
                    return
                }
                AppIntent.ExportProfile -> {
                    val profile = mutableState.value.profiles.firstOrNull { it.packageName == mutableState.value.selectedPackage } ?: return
                    if (desktop.export(profile)) effectChannel.trySend(AppEffect.Notice("配置已导出"))
                }
                else -> Unit
            }
        } catch (cancelled: CancellationException) { throw cancelled
        } catch (error: Exception) {
            mutableState.value = mutableState.value.copy(error = when (intent) {
                AppIntent.SaveCredentials -> error.message ?: "凭证校验失败"
                AppIntent.ImportProfile -> "导入失败：请检查 JSON 配置格式和文件权限"
                else -> "文件操作失败，请检查文件与目录权限"
            })
            return
        }
        val previous = mutableState.value
        val next = reduce(previous, intent)
        if (next.profiles != previous.profiles || next.selectedPackage != previous.selectedPackage) {
            try { repository.save(next.profiles, next.selectedPackage) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                mutableState.value = previous.copy(error = "配置保存失败，请检查应用数据目录")
                return
            }
        }
        if (next.uploadMode != previous.uploadMode || next.domesticNotes != previous.domesticNotes || next.googleNotes != previous.googleNotes) {
            try { repository.savePreferences(PublishPreferences(next.uploadMode, next.domesticNotes, next.googleNotes)) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                mutableState.value = previous.copy(error = "发布选项保存失败，请检查数据目录权限")
                return
            }
        }
        val contextChanged = next.profiles != previous.profiles || next.selectedPackage != previous.selectedPackage
        if (contextChanged) {
            generation++
            refreshTimes.clear()
            playRefreshTime = null
        }
        mutableState.value = if (contextChanged) next.copy(statuses = emptyMap(), selectedMarkets = emptySet(), tasks = emptyMap(),
            play = if (next.selectedPackage != previous.selectedPackage) PlayState() else next.play.copy(loading = false, releases = emptyList())) else next
        if (contextChanged && next.selectedPackage != null) {
            dispatch(AppIntent.PlayRefresh(force = true))
            Market.entries.filter { it != Market.GooglePlay }.forEach { dispatch(AppIntent.RefreshMarket(it, force = true)) }
        }
        if (next.profiles.size > previous.profiles.size) {
            effectChannel.trySend(AppEffect.ProfileCreated(next.selectedPackage.orEmpty()))
        }
    }

    fun close() { playJob?.cancel(); googlePlay.close(); publishJob?.cancel(); worker.cancel(); publisher.close(); queries.close(); intents.close(); effectChannel.close() }
}
