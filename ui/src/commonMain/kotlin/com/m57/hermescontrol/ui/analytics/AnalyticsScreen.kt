package com.m57.hermescontrol.ui.analytics

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.m57.hermescontrol.NavigationController
import com.m57.hermescontrol.SkillsScreen
import com.m57.hermescontrol.data.local.rememberAnalyticsCacheStore
import com.m57.hermescontrol.data.model.AnalyticsDailyEntry
import com.m57.hermescontrol.data.model.ModelsAnalyticsModelEntry
import com.m57.hermescontrol.generated.resources.Res
import com.m57.hermescontrol.generated.resources.analytics_api_calls
import com.m57.hermescontrol.generated.resources.analytics_cache_read
import com.m57.hermescontrol.generated.resources.analytics_daily_cost
import com.m57.hermescontrol.generated.resources.analytics_days
import com.m57.hermescontrol.generated.resources.analytics_empty_desc
import com.m57.hermescontrol.generated.resources.analytics_empty_title
import com.m57.hermescontrol.generated.resources.analytics_estimated_cost
import com.m57.hermescontrol.generated.resources.analytics_input_tokens
import com.m57.hermescontrol.generated.resources.analytics_loading_usage
import com.m57.hermescontrol.generated.resources.analytics_no_cost_data
import com.m57.hermescontrol.generated.resources.analytics_output_tokens
import com.m57.hermescontrol.generated.resources.analytics_reasoning
import com.m57.hermescontrol.generated.resources.analytics_sessions
import com.m57.hermescontrol.generated.resources.analytics_skill_uses
import com.m57.hermescontrol.generated.resources.analytics_tool_uses
import com.m57.hermescontrol.generated.resources.empty_action_explore
import com.m57.hermescontrol.generated.resources.error_unknown
import com.m57.hermescontrol.generated.resources.screen_analytics
import com.m57.hermescontrol.theme.LocalHermesStatusColors
import com.m57.hermescontrol.theme.Radius
import com.m57.hermescontrol.theme.Spacing
import com.m57.hermescontrol.ui.common.ChromeInsets
import com.m57.hermescontrol.ui.common.EmptyState
import com.m57.hermescontrol.ui.common.ErrorState
import com.m57.hermescontrol.ui.common.HermesScaffold
import com.m57.hermescontrol.ui.common.NavIcon
import com.m57.hermescontrol.ui.common.SectionTitle
import com.m57.hermescontrol.ui.common.SkeletonListState
import com.m57.hermescontrol.ui.common.formatIntegerGrouped
import com.m57.hermescontrol.ui.common.formatPercent
import com.m57.hermescontrol.ui.common.formatTokenCount
import com.m57.hermescontrol.ui.common.listContentPadding
import com.m57.hermescontrol.ui.common.listItemSpacing
import com.m57.hermescontrol.ui.icons.HermesIcon
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToLong

@Composable
fun AnalyticsScreen(
    modifier: Modifier = Modifier,
    onOpenDrawer: (() -> Unit)? = null,
) {
    val cacheStore = rememberAnalyticsCacheStore()
    val viewModel: AnalyticsViewModel = viewModel { AnalyticsViewModel(cacheStore) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        if (state.usage == null && state.models == null) viewModel.load()
    }

    HermesScaffold(
        title = { Text(stringResource(Res.string.screen_analytics)) },
        navigationIcon = onOpenDrawer?.let { NavIcon.Menu(it) },
        isRefreshing = state.isLoading,
        onRefresh = { viewModel.load() },
        modifier = modifier,
    ) { insets ->
        when {
            state.isLoading && state.usage == null && state.models == null -> {
                SkeletonListState(modifier = Modifier.padding(top = insets.top))
            }

            state.errorMessage != null && state.usage == null && state.models == null -> {
                ErrorState(
                    message = state.errorMessage ?: stringResource(Res.string.error_unknown),
                    onRetry = { viewModel.load() },
                    modifier = Modifier.padding(top = insets.top),
                )
            }

            state.usage == null && state.models == null -> {
                EmptyState(
                    title = stringResource(Res.string.analytics_empty_title),
                    subtitle = stringResource(Res.string.analytics_empty_desc),
                    icon = HermesIcon.BarChart,
                    actionLabel = stringResource(Res.string.empty_action_explore),
                    onAction = { NavigationController.navigateTo(SkillsScreen) },
                    modifier = Modifier.padding(top = insets.top),
                )
            }

            else -> {
                AnalyticsContent(
                    state = state,
                    onDaysSelected = viewModel::setDays,
                    insets = insets,
                )
            }
        }
    }
}

@Composable
private fun AnalyticsContent(
    state: AnalyticsUiState,
    onDaysSelected: (Int) -> Unit,
    insets: ChromeInsets,
) {
    val usage = state.usage
    val models = state.models

    var selectedSectionTab by remember { mutableStateOf(0) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = listContentPadding(insets),
        verticalArrangement = listItemSpacing,
    ) {
        item {
            DayRangeSelector(
                selected = state.days,
                onSelect = onDaysSelected,
            )
        }

        // TotalsCard + daily chart come from the slow /usage call. While it
        // loads (usageLoading) show a slim placeholder instead of blanking the
        // whole tab — the fast /models half already rendered above.
        if (usage != null) {
            item { TotalsCard(usage.totals) }
            if (usage.daily.isNotEmpty()) {
                item { SectionTitle(stringResource(Res.string.analytics_daily_cost)) }
                item { DailyCostChart(entries = usage.daily) }
            }
        } else if (state.usageLoading) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(140.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(Res.string.analytics_loading_usage),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.md, vertical = Spacing.sm),
            ) {
                Text(
                    text = "Most Used Components",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Overview of your most active models, skills, and tools.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            SecondaryTabRow(selectedTabIndex = selectedSectionTab) {
                Tab(
                    selected = selectedSectionTab == 0,
                    onClick = { selectedSectionTab = 0 },
                    text = { Text("Models") },
                )
                Tab(
                    selected = selectedSectionTab == 1,
                    onClick = { selectedSectionTab = 1 },
                    text = { Text("Skills") },
                )
                Tab(
                    selected = selectedSectionTab == 2,
                    onClick = { selectedSectionTab = 2 },
                    text = { Text("Tools") },
                )
            }
        }

        if (selectedSectionTab == 0) {
            if (models != null && models.models.isNotEmpty()) {
                itemsIndexed(models.models, key = { index, it -> "model_${it.model}_$index" }) { _, model ->
                    ModelRow(model = model)
                }
            } else if ((usage?.by_model ?: emptyList()).isNotEmpty()) {
                itemsIndexed(usage?.by_model ?: emptyList(), key = {
                        index,
                        it,
                    ->
                    "usage_${it.model}_$index"
                }) { _, entry ->
                    ModelEntryRow(entry = entry)
                }
            } else {
                item {
                    Text(
                        text = "No model data available",
                        modifier = Modifier.padding(Spacing.md),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (selectedSectionTab == 1) {
            if ((usage?.skills?.top_skills ?: emptyList()).isNotEmpty()) {
                itemsIndexed(usage?.skills?.top_skills ?: emptyList(), key = {
                        index,
                        it,
                    ->
                    "skill_${it.skill}_$index"
                }) { _, skill ->
                    SkillRow(skill = skill)
                }
            } else {
                item {
                    Text(
                        text = "No skill data available",
                        modifier = Modifier.padding(Spacing.md),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (selectedSectionTab == 2) {
            if ((usage?.tools ?: emptyList()).isNotEmpty()) {
                itemsIndexed(usage?.tools ?: emptyList(), key = { index, it -> "tool_${it.tool}_$index" }) { _, tool ->
                    ToolRow(tool = tool)
                }
            } else {
                item {
                    Text(
                        text = "No tool data available",
                        modifier = Modifier.padding(Spacing.md),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayRangeSelector(
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        DAY_OPTIONS.forEach { days ->
            FilterChip(
                selected = days == selected,
                onClick = { onSelect(days) },
                label = { Text(stringResource(Res.string.analytics_days, days)) },
            )
        }
    }
}

@Composable
private fun TotalsCard(totals: com.m57.hermescontrol.data.model.AnalyticsTotals) {
    val status = LocalHermesStatusColors.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(modifier = Modifier.padding(Spacing.md)) {
            Text(
                text = formatCost(totals.total_estimated_cost),
                style = MaterialTheme.typography.headlineSmall,
                color = status.info,
            )
            Text(
                text = stringResource(Res.string.analytics_estimated_cost),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Metric(stringResource(Res.string.analytics_sessions), totals.total_sessions.toString())
                Metric(stringResource(Res.string.analytics_api_calls), totals.total_api_calls.toString())
                Metric(stringResource(Res.string.analytics_input_tokens), formatTokenCount(totals.total_input))
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Metric(stringResource(Res.string.analytics_output_tokens), formatTokenCount(totals.total_output))
                Metric(stringResource(Res.string.analytics_cache_read), formatTokenCount(totals.total_cache_read))
                Metric(stringResource(Res.string.analytics_reasoning), formatTokenCount(totals.total_reasoning))
            }
        }
    }
}

@Composable
private fun Metric(
    label: String,
    value: String,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Compact bar chart of daily estimated cost. Pure Compose (no chart dependency)
 * — each day is a vertical bar scaled to the max daily cost.
 */
@Composable
private fun DailyCostChart(entries: List<AnalyticsDailyEntry>) {
    val primary = MaterialTheme.colorScheme.primary
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val maxCost = entries.maxOfOrNull { it.estimated_cost } ?: 0.0

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            if (maxCost <= 0.0) {
                Text(
                    text = stringResource(Res.string.analytics_no_cost_data),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val barHeight = 96.dp
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(barHeight),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    entries.forEach { entry ->
                        val fraction = if (maxCost > 0.0) (entry.estimated_cost / maxCost).toFloat() else 0f
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom,
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .height(barHeight * fraction.coerceAtLeast(0.02f))
                                        .clip(
                                            RoundedCornerShape(
                                                topStart = Radius.extraSmall,
                                                topEnd = Radius.extraSmall,
                                            ),
                                        )
                                        .background(primary),
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = entries.firstOrNull()?.day ?: "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = entries.lastOrNull()?.day ?: "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ModelRow(model: ModelsAnalyticsModelEntry) {
    val status = LocalHermesStatusColors.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = model.model,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = formatCost(model.estimated_cost),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = status.info,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text =
                    buildString {
                        append(model.provider)
                        append("  •  ")
                        append(formatTokenCount(model.input_tokens + model.output_tokens))
                        append(" tokens  •  ")
                        append(stringResource(Res.string.analytics_sessions).lowercase())
                        append(" ")
                        append(model.sessions)
                        append("  •  ")
                        append(stringResource(Res.string.analytics_api_calls).lowercase())
                        append(" ")
                        append(model.api_calls)
                    },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ModelEntryRow(entry: com.m57.hermescontrol.data.model.AnalyticsModelEntry) {
    val status = LocalHermesStatusColors.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.model,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text =
                        buildString {
                            append(formatTokenCount(entry.input_tokens + entry.output_tokens))
                            append(" tokens  •  ")
                            append(entry.sessions)
                            append(" ")
                            append(stringResource(Res.string.analytics_sessions).lowercase())
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = formatCost(entry.estimated_cost),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = status.info,
            )
        }
    }
}

@Composable
private fun SkillRow(skill: com.m57.hermescontrol.data.model.AnalyticsSkillEntry) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = skill.skill,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text =
                        stringResource(
                            Res.string.analytics_skill_uses,
                            skill.total_count,
                            formatPercent(skill.percentage.toInt()),
                        ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ToolRow(tool: com.m57.hermescontrol.data.model.AnalyticsToolUsage) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tool.tool,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text =
                        stringResource(
                            Res.string.analytics_tool_uses,
                            tool.count,
                            formatPercent(tool.percentage.toInt()),
                        ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Fixed-point rendering with [places] decimals, trailing zeros kept.
 *
 * `String.format` is JVM-only, and the analytics screen has to render the same
 * numbers on the web. Scaling by 10^places and rounding is exact enough for
 * display and identical on every target.
 */
private fun decimals(
    value: Double,
    places: Int,
): String {
    val factor = if (places <= 0) 1L else generateSequence(1L) { it * 10 }.elementAt(places)
    val scaled = (value * factor).roundToLong()
    val whole = scaled / factor
    if (places == 0) return whole.toString()
    val frac = (scaled % factor).let { if (it < 0) -it else it }.toString().padStart(places, '0')
    return "$whole.$frac"
}

private fun formatCost(value: Double): String =
    if (value >= 100.0) {
        "$" + formatIntegerGrouped(value.roundToLong())
    } else {
        "$" + decimals(value, 2)
    }
