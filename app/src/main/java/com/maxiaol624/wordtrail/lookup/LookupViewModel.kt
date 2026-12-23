package com.maxiaol624.wordtrail.lookup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal sealed interface LookupState {
    object Idle : LookupState
    object Loading : LookupState
    object Failed : LookupState
    data class Results(val words: List<Definition>) : LookupState
}

internal class LookupViewModel : ViewModel() {
    private val current = MutableStateFlow<LookupState>(LookupState.Idle)
    val state = current.asStateFlow()
    private var request: Job? = null

    fun clearResults() {
        request?.cancel()
        current.value = LookupState.Idle
    }

    fun search(term: String) {
        if (current.value == LookupState.Loading) return
        current.value = LookupState.Loading
        request = viewModelScope.launch {
            current.value = try {
                LookupState.Results(withContext(Dispatchers.IO) { OnlineDictionary.lookup(term) })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                coroutineContext.ensureActive()
                LookupState.Failed
            }
        }
    }
}
