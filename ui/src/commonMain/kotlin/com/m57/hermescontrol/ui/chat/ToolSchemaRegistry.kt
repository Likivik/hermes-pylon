package com.m57.hermescontrol.ui.chat

import com.m57.hermescontrol.ui.icons.HermesIcon

/**
 * Display configuration for a Hermes tool — controls the summary line,
 * icon, and which arg field is shown when the bubble is collapsed.
 *
 * Based on the canonical tool schemas defined in the Hermes Agent source
 * at /opt/hermes-agent/tools/ (each tool has a `*_SCHEMA` dict).
 */
data class ToolDisplayConfig(
    val name: String,
    /** Key into the `args` dict for the one-line summary (e.g. "command" for terminal). */
    val summaryArgKey: String? = null,
    /** Prefix for the summary line (e.g. "$ " for terminal). Emoji-free. */
    val summaryPrefix: String = "",
    /** Material icon for this tool type. */
    val icon: HermesIcon = HermesIcon.Build,
)

/** Maps tool names to their display config. Ordered by expected frequency of use. */
object ToolSchemaRegistry {
    private val knownTools: Map<String, ToolDisplayConfig> =
        mapOf(
            "terminal" to
                ToolDisplayConfig(
                    name = "terminal",
                    summaryArgKey = "command",
                    summaryPrefix = "$ ",
                    icon = HermesIcon.Terminal,
                ),
            "read_file" to
                ToolDisplayConfig(
                    name = "read_file",
                    summaryArgKey = "path",
                    icon = HermesIcon.Description,
                ),
            "write_file" to
                ToolDisplayConfig(
                    name = "write_file",
                    summaryArgKey = "path",
                    icon = HermesIcon.Edit,
                ),
            "patch" to
                ToolDisplayConfig(
                    name = "patch",
                    summaryArgKey = "path",
                    icon = HermesIcon.Build,
                ),
            "search_files" to
                ToolDisplayConfig(
                    name = "search_files",
                    summaryArgKey = "pattern",
                    icon = HermesIcon.Search,
                ),
            "web_search" to
                ToolDisplayConfig(
                    name = "web_search",
                    summaryArgKey = "query",
                    icon = HermesIcon.Public,
                ),
            "browser_navigate" to
                ToolDisplayConfig(
                    name = "browser_navigate",
                    summaryArgKey = "url",
                    icon = HermesIcon.Language,
                ),
            "browser_click" to
                ToolDisplayConfig(
                    name = "browser_click",
                    summaryArgKey = "ref",
                    icon = HermesIcon.TouchApp,
                ),
            "browser_snapshot" to
                ToolDisplayConfig(
                    name = "browser_snapshot",
                    summaryArgKey = null,
                    icon = HermesIcon.Photo,
                ),
            "clarify" to
                ToolDisplayConfig(
                    name = "clarify",
                    summaryArgKey = "question",
                    icon = HermesIcon.ChatBubble,
                ),
            "delegate_task" to
                ToolDisplayConfig(
                    name = "delegate_task",
                    summaryArgKey = "goal",
                    icon = HermesIcon.AccountTree,
                ),
            "execute_code" to
                ToolDisplayConfig(
                    name = "execute_code",
                    summaryArgKey = "code",
                    icon = HermesIcon.PlayArrow,
                ),
            "todo" to
                ToolDisplayConfig(
                    name = "todo",
                    summaryArgKey = null,
                    icon = HermesIcon.Checklist,
                ),
            "fact_store" to
                ToolDisplayConfig(
                    name = "fact_store",
                    summaryArgKey = null,
                    icon = HermesIcon.Psychology,
                ),
            "session_search" to
                ToolDisplayConfig(
                    name = "session_search",
                    summaryArgKey = null,
                    icon = HermesIcon.Search,
                ),
            // ── Action-based tools ──
            "cronjob" to
                ToolDisplayConfig(
                    name = "cronjob",
                    summaryArgKey = "action",
                    icon = HermesIcon.Schedule,
                ),
            "memory" to
                ToolDisplayConfig(
                    name = "memory",
                    summaryArgKey = "action",
                    icon = HermesIcon.Memory,
                ),
            "fact_feedback" to
                ToolDisplayConfig(
                    name = "fact_feedback",
                    summaryArgKey = "action",
                    icon = HermesIcon.ThumbUp,
                ),
            "process" to
                ToolDisplayConfig(
                    name = "process",
                    summaryArgKey = "action",
                    icon = HermesIcon.Settings,
                ),
            "skill_manage" to
                ToolDisplayConfig(
                    name = "skill_manage",
                    summaryArgKey = "action",
                    icon = HermesIcon.Build,
                ),
            // ── Web / Browser tools ──
            "web_extract" to
                ToolDisplayConfig(
                    name = "web_extract",
                    summaryArgKey = "urls",
                    icon = HermesIcon.Language,
                ),
            "browser_type" to
                ToolDisplayConfig(
                    name = "browser_type",
                    summaryArgKey = null,
                    icon = HermesIcon.Keyboard,
                ),
            "browser_cdp" to
                ToolDisplayConfig(
                    name = "browser_cdp",
                    summaryArgKey = "action",
                    icon = HermesIcon.Build,
                ),
            "browser_dialog" to
                ToolDisplayConfig(
                    name = "browser_dialog",
                    summaryArgKey = "action",
                    icon = HermesIcon.ChatBubble,
                ),
            // ── Media / Vision tools ──
            "vision_analyze" to
                ToolDisplayConfig(
                    name = "vision_analyze",
                    summaryArgKey = "image_url",
                    icon = HermesIcon.Visibility,
                ),
            "text_to_speech" to
                ToolDisplayConfig(
                    name = "text_to_speech",
                    summaryArgKey = null,
                    icon = HermesIcon.VolumeUp,
                ),
            "video_generate" to
                ToolDisplayConfig(
                    name = "video_generate",
                    summaryArgKey = null,
                    icon = HermesIcon.Movie,
                ),
            "image_generate" to
                ToolDisplayConfig(
                    name = "image_generate",
                    summaryArgKey = null,
                    icon = HermesIcon.Image,
                ),
            // ── Social / Messaging tools ──
            "x_search" to
                ToolDisplayConfig(
                    name = "x_search",
                    summaryArgKey = "query",
                    icon = HermesIcon.Forum,
                ),
            "send_message" to
                ToolDisplayConfig(
                    name = "send_message",
                    summaryArgKey = null,
                    icon = HermesIcon.Send,
                ),
            // ── Skills tools ──
            "skills_list" to
                ToolDisplayConfig(
                    name = "skills_list",
                    summaryArgKey = null,
                    icon = HermesIcon.MenuBook,
                ),
            "skill_view" to
                ToolDisplayConfig(
                    name = "skill_view",
                    summaryArgKey = "name",
                    icon = HermesIcon.AutoStories,
                ),
            // ── On-demand tools ──
            "tool_search" to
                ToolDisplayConfig(
                    name = "tool_search",
                    summaryArgKey = "query",
                    icon = HermesIcon.Search,
                ),
            "tool_describe" to
                ToolDisplayConfig(
                    name = "tool_describe",
                    summaryArgKey = "name",
                    icon = HermesIcon.AutoStories,
                ),
            "tool_call" to
                ToolDisplayConfig(
                    name = "tool_call",
                    summaryArgKey = "name",
                    icon = HermesIcon.Build,
                ),
            // ── Misc ──
            "read_terminal" to
                ToolDisplayConfig(
                    name = "read_terminal",
                    summaryArgKey = "session_id",
                    icon = HermesIcon.Computer,
                ),
            "computer_use" to
                ToolDisplayConfig(
                    name = "computer_use",
                    summaryArgKey = "action",
                    icon = HermesIcon.Computer,
                ),
        )

    fun getDisplayConfig(toolName: String?): ToolDisplayConfig =
        toolName?.let { knownTools[it] } ?: ToolDisplayConfig(name = toolName ?: "tool")
}
