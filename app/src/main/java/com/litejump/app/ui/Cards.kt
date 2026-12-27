package com.litejump.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.litejump.app.R
import com.litejump.app.engine.ClickLog
import com.litejump.app.engine.Stats
import com.litejump.app.rules.Rule
import com.litejump.app.rules.RuleType
import java.text.SimpleDateFormat
import java.util.Date

@Composable
internal fun RuleSubtitle(rule: Rule) {
    val extra = buildList {
        rule.viewId?.let { add(it) }
        rule.activityName?.let { add(it.substringAfterLast('.')) }
    }
    Text(
        buildString {
            append(rule.type.displayName())
            append(" · ")
            append(rule.packageName ?: globalRuleLabel)
            if (rule.overridesGlobal) {
                append(" · ")
                append(stringResource(R.string.correction_label))
            }
            if (rule.keywords.isNotEmpty()) {
                append(" · ")
                append(rule.matchMode.displayName())
                append(" ")
                append(rule.keywords.joinToString("/"))
            }
            if (extra.isNotEmpty()) {
                append(" · ")
                append(extra.joinToString("/"))
            }
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.outline,
    )
}

@Composable
internal fun ServiceCard(
    serviceOn: Boolean,
    master: Boolean,
    toastOn: Boolean,
    onMaster: (Boolean) -> Unit,
    onToastToggle: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
) {
    Card {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
            SwitchRow(
                title = stringResource(R.string.master_switch),
                hint = stringResource(when {
                    !master -> R.string.master_off
                    !serviceOn -> R.string.master_waiting
                    else -> R.string.master_on
                }),
                checked = master,
                onChange = onMaster,
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(if (serviceOn) R.string.service_on else R.string.service_off),
                    Modifier.weight(1f),
                    color = if (serviceOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
                if (!serviceOn) Button(onClick = onOpenSettings) { Text(stringResource(R.string.open_accessibility)) }
            }
            SwitchRow(
                title = stringResource(R.string.toast_toggle),
                hint = stringResource(R.string.toast_toggle_hint),
                checked = toastOn,
                onChange = onToastToggle,
            )
        }
    }
}

@Composable
private fun SwitchRow(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
internal fun StatsCard(stats: Stats.Snapshot, onClear: () -> Unit) {
    Card {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.stats_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onClear) { Text(stringResource(R.string.clear)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.stats_total, stats.total))
                Text(stringResource(R.string.stats_today, stats.today))
            }
            val sec = stringResource(R.string.unit_seconds)
            val min = stringResource(R.string.unit_minutes)
            Text(
                stringResource(R.string.stats_saved, formatSaved(stats.savedSeconds, sec, min)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

@Composable
internal fun AppListRow(title: Int, count: Int, empty: Int, summary: Int, onManage: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(
                if (count == 0) stringResource(empty) else stringResource(summary, count),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(onClick = onManage) { Text(stringResource(R.string.manage)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClickLogCard(
    entries: List<ClickLog.Entry>,
    apps: List<AppInfo>,
    blacklist: Set<String>,
    paused: Set<String>,
    custom: List<Rule>,
    onBlock: (String, Boolean) -> Unit,
    onPause: (String, Boolean) -> Unit,
    onEdit: (RuleDraft) -> Unit,
    onClear: () -> Unit,
) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    val labels = remember(apps) { apps.associate { it.packageName to it.label } }
    val locale = LocalConfiguration.current.locales[0]
    val timeFormat = remember(locale) { SimpleDateFormat("MM-dd HH:mm:ss", locale) }
    Card {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.click_log_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (entries.isNotEmpty()) {
                    TextButton(onClick = { showAll = true }) {
                        Text(stringResource(R.string.log_show_all, entries.size))
                    }
                }
            }
            if (entries.isEmpty()) {
                Text(stringResource(R.string.click_log_empty), style = MaterialTheme.typography.bodySmall)
            }
            entries.take(3).forEach { entry ->
                val app = labels[entry.packageName] ?: entry.packageName
                Text(
                    "${timeFormat.format(Date(entry.time))} · $app · ${entry.type.displayName()} · ${entry.text}",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                )
            }
        }
    }
    if (showAll) {
        val byId = remember(custom) { custom.associateBy { it.id } }
        AlertDialog(
            onDismissRequest = { showAll = false },
            title = { Text(stringResource(R.string.click_log_title)) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(entries) { entry ->
                        val pkg = entry.packageName
                        val blocked = pkg in blacklist
                        val isPaused = pkg in paused
                        val builtin = entry.ruleId == "builtin_splash_global" || entry.ruleId == "builtin_confirm_global"
                        val smart = entry.ruleId == "smart_splash"
                        val original = entry.ruleId?.let(byId::get)?.takeIf {
                            !smart && (it.packageName == null || it.packageName == pkg)
                        }
                        Column {
                            Text(labels[pkg] ?: pkg, style = MaterialTheme.typography.titleSmall)
                            if (pkg in labels) Text(pkg, style = MaterialTheme.typography.bodySmall)
                            Text(
                                "${timeFormat.format(Date(entry.time))} · ${entry.type.displayName()} · ${entry.text}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            val source = when {
                                original != null -> R.string.my_rules
                                smart -> R.string.smart_apps
                                builtin -> R.string.builtin_rules
                                else -> null
                            }
                            if (source != null) Text(
                                stringResource(source),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            FlowRow {
                                TextButton(onClick = { onPause(pkg, !isPaused) }) {
                                    Text(stringResource(if (isPaused) R.string.log_resume else R.string.log_pause))
                                }
                                TextButton(onClick = {
                                    showAll = false
                                    onEdit(if (original != null) RuleDraft(original = original) else RuleDraft(
                                        lockedApp = AppInfo(labels[pkg] ?: pkg, pkg),
                                        type = entry.type,
                                        // 误点原文仅用于核对，不能直接变成下一条点击规则。
                                        correctionText = entry.text,
                                    ))
                                }) {
                                    Text(stringResource(if (original != null) R.string.edit_rule else R.string.log_correct))
                                }
                                if (entry.type == RuleType.SPLASH || entry.type == RuleType.CONFIRM) {
                                    TextButton(onClick = { onBlock(pkg, !blocked) }) {
                                        Text(stringResource(if (blocked) R.string.log_unblock else R.string.log_block))
                                    }
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAll = false }) { Text(stringResource(R.string.done)) } },
            dismissButton = {
                TextButton(onClick = {
                    onClear()
                    showAll = false
                }) { Text(stringResource(R.string.clear), color = MaterialTheme.colorScheme.error) }
            },
        )
    }
}
