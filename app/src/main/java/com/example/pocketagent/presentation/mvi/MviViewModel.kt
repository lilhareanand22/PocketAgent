package com.example.pocketagent.presentation.mvi

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Base class for every MVI ViewModel (design D7).
 *
 * - [S] State: the full UI state, exposed read-only as [state].
 * - [I] Intent: a user action, passed in through [onIntent] only.
 * - [E] Effect: a one-shot event (navigation, snackbar), delivered once through [effects].
 *
 * Subclasses implement [handleIntent] and change state with [setState] / [sendEffect].
 */
abstract class MviViewModel<S : Any, I : Any, E : Any>(
    initialState: S,
) : ViewModel() {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<S> = mutableState.asStateFlow()

    // A Channel (not a SharedFlow) so each effect reaches exactly one collector, once,
    // and effects sent while nobody is collecting are buffered instead of lost.
    private val effectChannel = Channel<E>(Channel.BUFFERED)
    val effects: Flow<E> = effectChannel.receiveAsFlow()

    /** The single public entry point for user actions. */
    fun onIntent(intent: I) {
        viewModelScope.launch { handleIntent(intent) }
    }

    protected abstract suspend fun handleIntent(intent: I)

    /** Atomically replaces the state, for example `setState { copy(isLoading = true) }`. */
    protected fun setState(reduce: S.() -> S) {
        mutableState.update(reduce)
    }

    protected suspend fun sendEffect(effect: E) {
        effectChannel.send(effect)
    }
}
