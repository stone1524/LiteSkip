package com.litejump.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.litejump.app.R
import com.litejump.app.engine.CaptureHub
import com.litejump.app.rules.MatchMode
import com.litejump.app.rules.Rule
import com.litejump.app.rules.RuleRepository
import com.litejump.app.rules.RuleType

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RuleEditorDialog(apps: List<AppInfo>?, draft: RuleDraft, onDismiss: () -> Unit) {
    val original = draft.original
    val correction = draft.correctionText != null
    var app by remember {
        mutableStateOf(draft.lockedApp ?: original?.packageName?.let { pkg ->
            AppInfo(original.label ?: pkg, pkg)
        })
    }
    var type by remember { mutableStateOf(draft.type) }
    val initialText = remember(draft) { draft.keywords.joinToString(", ") }
    var keywords by remember { mutableStateOf(initialText) }
    var viewId by remember { mutableStateOf(draft.viewId.orEmpty()) }
    var activity by remember { mutableStateOf(original?.activityName.orEmpty()) }
    var mode by remember {
        mutableStateOf(original?.matchMode ?: if (draft.lockedApp == null) MatchMode.CONTAINS else MatchMode.EQUALS)
    }
    var picking by remember { mutableStateOf(false) }

    // 保留取词按钮中的逗号和空格，避免把 “Skip Ad” 拆成两条宽泛规则。
    val parsedKeywords = if (keywords == initialText) draft.keywords else
        keywords.split(',', '，', '、').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    val trimmedViewId = viewId.trim().ifEmpty { null }
    val hasGlobal = type == RuleType.SPLASH || type == RuleType.CONFIRM
    val moved = original?.overridesGlobal == true && (original.packageName != app?.packageName || original.type != type)
    val overridesGlobal = original?.overridesGlobal == true || (correction && hasGlobal)
    val needsApp = !hasGlobal || overridesGlobal
    val valid = (parsedKeywords.any { it.isNotBlank() } || trimmedViewId != null) && (!needsApp || app != null)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(when {
                original != null -> R.string.edit_rule
                correction -> R.string.log_correct
                else -> R.string.add_rule_title
            }))
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (original != null) Text(original.id, style = MaterialTheme.typography.labelSmall, maxLines = 2)
                if (draft.lockedApp != null) {
                    Text(draft.lockedApp.label, style = MaterialTheme.typography.titleSmall)
                } else {
                    OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(app?.label ?: stringResource(
                            if (needsApp) R.string.pick_app_required else R.string.pick_app_optional
                        ))
                    }
                }
                app?.let { selected ->
                    if (selected.packageName != selected.label) {
                        Text(selected.packageName, style = MaterialTheme.typography.bodySmall)
                    }
                    if (!needsApp && draft.lockedApp == null) {
                        TextButton(onClick = { app = null }) { Text(stringResource(R.string.use_global)) }
                    }
                }
                if (correction) {
                    Text(
                        stringResource(R.string.correction_text, draft.correctionText.orEmpty()),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text("${type.displayName()} · ${mode.displayName()}", style = MaterialTheme.typography.labelLarge)
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        RuleType.entries.forEach { option ->
                            FilterChip(
                                selected = type == option,
                                onClick = { type = option },
                                label = { Text(option.displayName()) },
                            )
                        }
                    }
                }
                if (overridesGlobal) {
                    Text(
                        stringResource(if (moved) R.string.correction_moved else R.string.correction_hint),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                OutlinedTextField(
                    value = keywords,
                    onValueChange = { keywords = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.keywords_label)) },
                    supportingText = { Text(stringResource(R.string.keywords_hint)) },
                    singleLine = true,
                )
                if (!correction) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MatchMode.entries.forEach { option ->
                            FilterChip(
                                selected = mode == option,
                                onClick = { mode = option },
                                label = { Text(option.displayName()) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = viewId,
                    onValueChange = { viewId = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.viewid_label)) },
                    supportingText = { Text(stringResource(R.string.viewid_hint)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = activity,
                    onValueChange = { activity = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.activity_label)) },
                    supportingText = { Text(stringResource(R.string.activity_hint)) },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    val initial = original ?: Rule("u_${java.util.UUID.randomUUID()}", type, emptyList())
                    val updated = initial.copy(
                        type = type,
                        keywords = parsedKeywords,
                        matchMode = mode,
                        packageName = app?.packageName,
                        label = if (initial.packageName == app?.packageName) initial.label else app?.label,
                        viewId = trimmedViewId,
                        activityName = activity.trim().ifEmpty { null },
                    )
                    RuleRepository.addCustom(
                        updated,
                        replaceGlobalFor = if (correction && hasGlobal) updated.packageName else null,
                    )
                    onDismiss()
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )

    if (picking) {
        AppPickerDialog(
            title = stringResource(if (needsApp) R.string.pick_app_required else R.string.pick_app_optional),
            hint = null,
            apps = apps,
            selected = app?.packageName?.let { setOf(it) } ?: emptySet(),
            onToggle = {
                app = it
                picking = false
            },
            onDismiss = { picking = false },
        )
    }
}

@Composable
internal fun CaptureResultDialog(
    result: CaptureHub.Result,
    apps: List<AppInfo>,
    onUse: (RuleDraft) -> Unit,
    onDismiss: () -> Unit,
) {
    val selected = remember { mutableStateOf(setOf<Int>()) }
    val app = apps.find { it.packageName == result.packageName } ?: AppInfo(result.packageName, result.packageName)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.capture_result_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.capture_result_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
                Text(app.label, style = MaterialTheme.typography.titleSmall)
                LazyColumn(Modifier.height(320.dp)) {
                    items(result.items.size) { index ->
                        val item = result.items[index]
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selected.value =
                                        if (index in selected.value) selected.value - index
                                        else selected.value + index
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(item.text, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                item.viewId?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, maxLines = 1)
                                }
                            }
                            Checkbox(checked = index in selected.value, onCheckedChange = null)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selected.value.isNotEmpty(),
                onClick = {
                    val chosen = selected.value.sorted().mapNotNull { result.items.getOrNull(it) }
                    // 只勾一项且带控件ID时, 顺手把 viewId 也预填上
                    val viewId = if (chosen.size == 1) chosen[0].viewId else null
                    onUse(RuleDraft(lockedApp = app, keywords = chosen.map { it.text }, viewId = viewId))
                },
            ) { Text(stringResource(R.string.done)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
internal fun AppPickerDialog(
    title: String,
    hint: String?,
    apps: List<AppInfo>?,
    selected: Set<String>,
    onToggle: (AppInfo) -> Unit,
    onDismiss: () -> Unit,
    singleChoice: Boolean = false,
) {
    var query by remember { mutableStateOf("") }
    // 日志可能来自没有桌面入口的应用，仍应能在管理列表中撤销对它的设置。
    val options = remember(apps, selected) {
        val installed = apps.orEmpty()
        val missing = selected - installed.map { it.packageName }.toSet()
        missing.map { AppInfo(it, it) } + installed
    }
    val filtered = remember(options, query) {
        if (query.isBlank()) options else options.filter {
            it.label.contains(query, true) || it.packageName.contains(query, true)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.search)) },
                    singleLine = true,
                )
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    if (hint != null) item {
                        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (filtered.isEmpty()) item {
                        Text(stringResource(if (apps == null) R.string.apps_loading else R.string.apps_empty))
                    }
                    items(filtered, key = { it.packageName }) { info ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onToggle(info) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(info.label, style = MaterialTheme.typography.bodyMedium)
                                if (info.label != info.packageName) {
                                    Text(
                                        info.packageName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                }
                            }
                            if (!singleChoice) Checkbox(checked = info.packageName in selected, onCheckedChange = null)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(if (singleChoice) R.string.cancel else R.string.done)) }
        },
    )
}
