package com.example.pocketagent.domain.agent

import com.example.pocketagent.domain.model.ToolCall

/**
 * Asks the user whether a sensitive tool call may run (Phase 6, design D6). The agent loop calls
 * [approve] and suspends until the user decides; cancelling the run cancels the wait, so the tool
 * never runs. The Agent screen's ViewModel implements it with a CompletableDeferred.
 */
fun interface ToolApprover {
    /** True to run [call], false to tell the model the user denied it. */
    suspend fun approve(call: ToolCall): Boolean
}
