package com.example.pocketagent.data.di

import com.example.pocketagent.data.tools.AddToCartTool
import com.example.pocketagent.data.tools.GetUserTool
import com.example.pocketagent.data.tools.SearchProductsTool
import com.example.pocketagent.domain.agent.AgentTool
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

/**
 * Registers the agent's tools (Phase 4, design D4). Each `@IntoSet` binding adds one tool to the
 * `Set<AgentTool>` that ToolRegistry receives, so a new tool is one class plus one binding here.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class ToolModule {
    @Binds
    @IntoSet
    abstract fun bindSearchProductsTool(tool: SearchProductsTool): AgentTool

    @Binds
    @IntoSet
    abstract fun bindGetUserTool(tool: GetUserTool): AgentTool

    @Binds
    @IntoSet
    abstract fun bindAddToCartTool(tool: AddToCartTool): AgentTool
}
