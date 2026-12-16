package com.example.pocketagent.presentation.agent

import androidx.annotation.StringRes
import com.example.pocketagent.R

/**
 * Everything the Agent screen draws. Placeholder for now; Phase 4 adds the real state
 * for function calling and tool execution.
 */
data class AgentUiState(
    @param:StringRes val titleRes: Int = R.string.agent_title,
    @param:StringRes val descriptionRes: Int = R.string.agent_description,
    val phase: Int = 4,
)
