package com.example.pocketagent.domain.model

/** The agent's instructions (Phase 4, design D6). A product rule, so it lives in the domain. */
object AgentPrompts {
    /** Sent as the first message of every agent request; never shown. */
    const val SYSTEM: String =
        "You are PocketAgent, an assistant inside an Android app that can call tools. " +
            "Use the tools to look up products and users; never invent ids, prices or other facts. " +
            "If a tool returns an error, say what went wrong in plain language. " +
            "Answer clearly and concisely, using only the information the tools returned."
}
