package com.m57.hermescontrol.ui.sessions

/** History is split by provenance: interactive sessions, scheduled runs, and the archive. */
enum class HistorySection {
    CONVERSATIONS,
    AUTOMATIONS,
    ARCHIVED,
}

val HistorySection.showsGlobalStats: Boolean
    get() = this == HistorySection.CONVERSATIONS

/** Sources fixed by the tab itself. Cron history is always the `cron` source. */
val HistorySection.source: String?
    get() = if (this == HistorySection.AUTOMATIONS) AUTOMATION_SOURCE else null

/** Sources excluded by the tab itself. Sessions never include scheduled runs. */
val HistorySection.excludeSources: String?
    get() = if (this == HistorySection.CONVERSATIONS) AUTOMATION_SOURCE else null

/** Server `archived` mode. Archived shows archived rows only; other tabs exclude them. */
val HistorySection.archivedMode: String
    get() = if (this == HistorySection.ARCHIVED) "only" else "exclude"

/** Source include/exclude controls are meaningful only where the source is not fixed. */
val HistorySection.supportsSourceFilters: Boolean
    get() = this != HistorySection.AUTOMATIONS

enum class SessionSort(val order: String) {
    RECENT("recent"),
    CREATED("created"),
}

data class SessionFilters(
    val profile: String? = null,
    val cwdPrefix: String = "",
    val minMessages: Int = 0,
    val sources: List<String> = emptyList(),
    val excludedSources: List<String> = emptyList(),
)

/**
 * One list request derived from the visible tab, sort and filters.
 *
 * Source and archive exclusivity live here so no screen can accidentally ask Sessions for
 * archived cron rows or ask Archived to exclude archived rows.
 */
data class SessionListQuery(
    val limit: Int,
    val offset: Int,
    val order: String,
    val source: String?,
    val sources: String?,
    val excludeSources: String?,
    val archived: String,
    val minMessages: Int?,
    val cwdPrefix: String?,
    val profile: String?,
)

fun buildSessionListQuery(
    section: HistorySection,
    sort: SessionSort,
    filters: SessionFilters,
    limit: Int,
    offset: Int,
): SessionListQuery {
    val excluded =
        when (section) {
            HistorySection.AUTOMATIONS -> emptyList()
            HistorySection.CONVERSATIONS ->
                (filters.excludedSources + AUTOMATION_SOURCE)
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .sorted()
            HistorySection.ARCHIVED ->
                filters.excludedSources
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .sorted()
        }
    val source =
        when (section) {
            HistorySection.AUTOMATIONS -> AUTOMATION_SOURCE
            else -> null
        }
    val sources =
        when (section) {
            HistorySection.AUTOMATIONS -> emptyList()
            else ->
                filters.sources
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .sorted()
        }
    val sourcesParam = sources.joinToString(",").takeIf { it.isNotEmpty() }
    val excludeParam = excluded.joinToString(",").takeIf { it.isNotEmpty() }
    return SessionListQuery(
        limit = limit,
        offset = offset,
        order = sort.order,
        source = source,
        sources = sourcesParam,
        excludeSources = excludeParam,
        archived = section.archivedMode,
        minMessages = filters.minMessages.takeIf { it > 0 },
        cwdPrefix = filters.cwdPrefix.trim().takeIf { it.isNotEmpty() },
        profile = filters.profile?.trim()?.takeIf { it.isNotEmpty() },
    )
}

enum class SessionFilterKind {
    SOURCE,
    EXCLUDED_SOURCE,
    PROFILE,
    CWD_PREFIX,
    MIN_MESSAGES,
}

data class ActiveFilterChip(
    val kind: SessionFilterKind,
    val value: String,
)

/** Chips describe only user-applied filters; tab baselines (Sessions excludes cron) are not chips. */
fun activeFilterChips(
    section: HistorySection,
    filters: SessionFilters,
): List<ActiveFilterChip> {
    val chips = mutableListOf<ActiveFilterChip>()
    if (section.supportsSourceFilters) {
        filters.sources
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
            .forEach { chips += ActiveFilterChip(SessionFilterKind.SOURCE, it) }
        filters.excludedSources
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
            .forEach { chips += ActiveFilterChip(SessionFilterKind.EXCLUDED_SOURCE, it) }
    }
    filters.profile?.trim()?.takeIf { it.isNotEmpty() }?.let {
        chips += ActiveFilterChip(SessionFilterKind.PROFILE, it)
    }
    filters.cwdPrefix.trim().takeIf { it.isNotEmpty() }?.let {
        chips += ActiveFilterChip(SessionFilterKind.CWD_PREFIX, it)
    }
    if (filters.minMessages > 0) {
        chips += ActiveFilterChip(SessionFilterKind.MIN_MESSAGES, filters.minMessages.toString())
    }
    return chips
}

/** Persisted view preferences, encoded without reflection so every target can read it. */
data class SessionViewPreferences(
    val section: HistorySection = HistorySection.CONVERSATIONS,
    val sort: SessionSort = SessionSort.RECENT,
    val filters: SessionFilters = SessionFilters(),
)

fun sessionViewPreferencesKey(profileId: String?): String =
    "sessions.view.${profileId?.trim()?.takeIf { it.isNotEmpty() } ?: "default"}"

fun encodeSessionViewPreferences(prefs: SessionViewPreferences): String =
    listOf(
        "tab=${prefs.section.name}",
        "sort=${prefs.sort.name}",
        "profile=${escapePreference(prefs.filters.profile.orEmpty())}",
        "cwd=${escapePreference(prefs.filters.cwdPrefix)}",
        "min=${prefs.filters.minMessages}",
        "sources=${prefs.filters.sources.joinToString(",") { escapePreference(it) }}",
        "exclude=${prefs.filters.excludedSources.joinToString(",") { escapePreference(it) }}",
    ).joinToString(";")

fun decodeSessionViewPreferences(value: String?): SessionViewPreferences? {
    if (value.isNullOrBlank()) return null
    val fields =
        value.split(";")
            .mapNotNull { part ->
                val index = part.indexOf('=')
                if (index <= 0) null else part.substring(0, index) to part.substring(index + 1)
            }.toMap()
    val section =
        HistorySection.entries.firstOrNull { it.name == fields["tab"] }
            ?: return null
    val sort = SessionSort.entries.firstOrNull { it.name == fields["sort"] } ?: SessionSort.RECENT
    val included =
        fields["sources"].orEmpty()
            .split(",")
            .map { unescapePreference(it).trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    val excluded =
        fields["exclude"].orEmpty()
            .split(",")
            .map { unescapePreference(it).trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    return SessionViewPreferences(
        section = section,
        sort = sort,
        filters =
            SessionFilters(
                profile = fields["profile"]?.let(::unescapePreference)?.takeIf { it.isNotBlank() },
                cwdPrefix = fields["cwd"]?.let(::unescapePreference).orEmpty(),
                minMessages = fields["min"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                sources = included,
                excludedSources = excluded,
            ),
    )
}

private fun escapePreference(value: String): String =
    value.replace("%", "%25").replace(";", "%3B").replace("=", "%3D").replace(",", "%2C")

private fun unescapePreference(value: String): String =
    value.replace("%3D", "=").replace("%3B", ";").replace("%2C", ",").replace("%25", "%")
