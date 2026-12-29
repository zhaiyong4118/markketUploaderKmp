package com.example.apkmarketuploader.presentation

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

sealed interface AppEffect {
    data class ProfileCreated(val packageName: String) : AppEffect
}

/** Single UI consumer. Channel buffers one-shot effects until the view receives them. */
class AppStore {
    private val mutableState = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = mutableState.asStateFlow()
    private val effectChannel = Channel<AppEffect>(Channel.UNLIMITED)
    val effects = effectChannel.receiveAsFlow()

    // Called on the UI dispatcher; asynchronous services must dispatch results there too.
    fun dispatch(intent: AppIntent) {
        val previous = mutableState.value
        val next = reduce(previous, intent)
        mutableState.value = next
        if (next.profiles.size > previous.profiles.size) {
            effectChannel.trySend(AppEffect.ProfileCreated(next.selectedPackage.orEmpty()))
        }
    }

    fun close() { effectChannel.close() }
}
