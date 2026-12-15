package com.example.pocketagent.presentation.evaluation

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

/** Plain MVVM (design D1): a read-only StateFlow out, ordinary functions in. */
@HiltViewModel
class EvaluationViewModel
    @Inject
    constructor() : ViewModel() {
        private val mutableUiState = MutableStateFlow(EvaluationUiState())
        val uiState: StateFlow<EvaluationUiState> = mutableUiState.asStateFlow()
    }
