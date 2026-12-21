package com.m57.hermescontrol.data.model

import kotlinx.serialization.Serializable

/** One `{enabled}` toggle body shared by MCP servers, webhooks and webhook subscriptions. */
@Serializable
data class ToggleRequest(
    val enabled: Boolean,
)
