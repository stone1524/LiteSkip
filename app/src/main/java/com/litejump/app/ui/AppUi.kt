package com.litejump.app.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.litejump.app.R
import com.litejump.app.engine.CaptureHub
import com.litejump.app.engine.CaptureScheduler
import com.litejump.app.engine.ClickLog
import com.litejump.app.engine.SkipService
import com.litejump.app.engine.Stats
import com.litejump.app.rules.Rule
import com.litejump.app.rules.RuleRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class AppList(val title: Int, val hint: Int) {
    PAUSED(R.string.paused_apps, R.string.paused_hint),
    EXCLUDED(R.string.blacklist_dialog_title, R.string.blacklist_dialog_hint),
    SMART(R.string.smart_apps, R.string.smart_hint),
}

@Composable
fun AppUi() {
    val context = LocalContext.current
    val master by RuleRepository.masterEnabled.collectAsStateWithLifecycle()
    val builtin by RuleRepository.builtinRules.collectAsStateWithLifecycle()
    val builtinOff by RuleRepository.builtinDisabled.collectAsStateWithLifecycle()
    val blacklist by RuleRepository.splashBlacklist.collectAsStateWithLifecycle()
    val paused by RuleRepository.pausedApps.collectAsStateWithLifecycle()
    val smart by RuleRepository.smartApps.collectAsStateWithLifecycle()
    val custom by RuleRepository.customRules.collectAsStateWithLifecycle()
    val logEntries by ClickLog.entries.collectAsStateWithLifecycle()
    val stats by Stats.stats.collectAsStateWithLifecycle()
    val toastOn by RuleRepository.toastEnabled.collectAsStateWithLifecycle()
    val serviceOn by SkipService.connection.collectAsStateWithLifecycle()

    var editor by remember { mutableStateOf<RuleDraft?>(null) }
    var deleting by remember { mutableStateOf<Rule?>(null) }
    var managing by remember { mutableStateOf<AppList?>(null) }
    var showCaptureIntro by remember { mutableStateOf(false) }
    var captured by remember { mutableStateOf<CaptureHub.Result?>(null) }
    val messages = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var apps by remember { mutableStateOf<List<AppInfo>?>(null) }

    if (apps == null && (editor != null || managing != null || captured != null || logEntries.isNotEmpty())) {
        LaunchedEffect(Unit) { apps = loadInstalledApps(context) }
    }

    // 回到前台时取消取词倒计时，保留尚未关闭的取词结果。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                CaptureScheduler.cancel()
                CaptureHub.consume()?.let { captured = it }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun transfer(failure: Int, action: suspend () -> String) {
        scope.launch {
            busy = true
            val message = try {
                withContext(Dispatchers.IO) { action() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                context.getString(failure)
            } finally {
                busy = false
            }
            messages.currentSnackbarData?.dismiss()
            messages.showSnackbar(message)
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) transfer(R.string.msg_export_failed) {
            checkNotNull(context.contentResolver.openOutputStream(uri)).use {
                it.write(RuleRepository.exportJson().toByteArray())
            }
            context.getString(R.string.msg_exported)
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) transfer(R.string.msg_import_failed) { context.importRules(uri) }
    }

    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { RuleRepository.setOnboarded(false) }) {
                            Text(stringResource(R.string.usage_guide))
                        }
                    }
                    Text(
                        stringResource(R.string.tagline),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
            item {
                ServiceCard(
                    serviceOn,
                    master,
                    toastOn,
                    onMaster = RuleRepository::setMaster,
                    onToastToggle = RuleRepository::setToastEnabled,
                ) {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
            }
            item { DiagnosisCard(apps) }
            item { StatsCard(stats, onClear = { Stats.reset(context) }) }
            item {
                Card {
                    Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.builtin_rules), style = MaterialTheme.typography.titleMedium)
                        if (builtin.global.isEmpty() && builtin.apps.isEmpty()) {
                            Text(stringResource(R.string.builtin_error), color = MaterialTheme.colorScheme.error)
                        }
                        (builtin.global + builtin.apps).forEach { rule ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    val title = when (rule.id) {
                                        "builtin_splash_global" -> stringResource(R.string.builtin_splash)
                                        "builtin_confirm_global" -> stringResource(R.string.builtin_confirm)
                                        else -> rule.label ?: rule.id
                                    }
                                    Text(title, style = MaterialTheme.typography.bodyMedium)
                                    RuleSubtitle(rule)
                                }
                                androidx.compose.material3.Switch(
                                    checked = rule.id !in builtinOff,
                                    onCheckedChange = { RuleRepository.setBuiltinEnabled(rule.id, it) },
                                )
                            }
                        }
                    }
                }
            }
            item {
                Card {
                    Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
                        AppListRow(
                            R.string.paused_apps, paused.size, R.string.paused_empty, R.string.paused_count,
                        ) { managing = AppList.PAUSED }
                        AppListRow(
                            R.string.splash_blacklist, blacklist.size, R.string.blacklist_empty, R.string.blacklist_count,
                        ) { managing = AppList.EXCLUDED }
                        AppListRow(
                            R.string.smart_apps, smart.size, R.string.smart_empty, R.string.smart_count,
                        ) { managing = AppList.SMART }
                    }
                }
            }
            item {
                ClickLogCard(
                    logEntries, apps.orEmpty(), blacklist, paused, custom,
                    onBlock = RuleRepository::setSplashBlocked,
                    onPause = RuleRepository::setAppPaused,
                    onEdit = { editor = it },
                    onClear = { ClickLog.clear(context) },
                )
            }
            item {
                Card {
                    Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.backup), style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(enabled = !busy, onClick = { exportLauncher.launch("litejump-rules.json") }) { Text(stringResource(R.string.export_rules)) }
                            OutlinedButton(enabled = !busy, onClick = {
                                importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                            }) { Text(stringResource(R.string.import_rules)) }
                        }
                        Text(
                            stringResource(if (busy) R.string.backup_busy else R.string.backup_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.my_rules), style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { editor = RuleDraft() }) {
                                Icon(Icons.Filled.Add, contentDescription = null)
                                Spacer(Modifier.padding(2.dp))
                                Text(stringResource(R.string.add))
                            }
                            OutlinedButton(onClick = { showCaptureIntro = true }) { Text(stringResource(R.string.capture)) }
                        }
                        if (custom.isEmpty()) {
                            Text(
                                stringResource(R.string.my_rules_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                    }
                }
            }
            items(custom) { rule ->
                Card {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(rule.label ?: rule.packageName ?: rule.id, style = MaterialTheme.typography.bodyMedium)
                            RuleSubtitle(rule)
                        }
                        IconButton(onClick = { editor = RuleDraft(original = rule) }) {
                            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.edit_rule))
                        }
                        IconButton(onClick = { deleting = rule }) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete))
                        }
                    }
                }
            }
            item {
                Text(
                    stringResource(R.string.disclaimer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
        SnackbarHost(messages, modifier = Modifier.align(Alignment.BottomCenter))
    }

    deleting?.let { rule ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.delete_rule_title)) },
            text = { RuleSubtitle(rule) },
            confirmButton = {
                TextButton(onClick = {
                    RuleRepository.removeCustom(rule.id)
                    deleting = null
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    editor?.let { draft ->
        RuleEditorDialog(apps = apps, draft = draft, onDismiss = { editor = null })
    }
    managing?.let { list ->
        val selected = when (list) {
            AppList.PAUSED -> paused
            AppList.EXCLUDED -> blacklist
            AppList.SMART -> smart
        }
        AppPickerDialog(
            title = stringResource(list.title),
            hint = stringResource(list.hint),
            apps = apps,
            selected = selected,
            onToggle = {
                val pkg = it.packageName
                val enabled = pkg !in selected
                when (list) {
                    AppList.PAUSED -> RuleRepository.setAppPaused(pkg, enabled)
                    AppList.EXCLUDED -> RuleRepository.setSplashBlocked(pkg, enabled)
                    AppList.SMART -> RuleRepository.setSmartEnabled(pkg, enabled)
                }
            },
            onDismiss = { managing = null },
        )
    }
    if (showCaptureIntro) {
        AlertDialog(
            onDismissRequest = { showCaptureIntro = false },
            title = { Text(stringResource(R.string.capture_dlg_title)) },
            text = {
                if (!serviceOn) Text(stringResource(R.string.need_accessibility_first))
                else Text(stringResource(R.string.capture_dlg_steps))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCaptureIntro = false
                        if (!serviceOn) {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        } else if (CaptureScheduler.start(SkipService.instance)) {
                            (context as? Activity)?.moveTaskToBack(true)
                        } else {
                            scope.launch { messages.showSnackbar(context.getString(R.string.need_accessibility_first)) }
                        }
                    },
                ) { Text(stringResource(if (serviceOn) R.string.capture_start else R.string.open_accessibility)) }
            },
            dismissButton = { TextButton(onClick = { showCaptureIntro = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    captured?.let { result ->
        CaptureResultDialog(
            result = result,
            apps = apps.orEmpty(),
            onUse = { draft ->
                editor = draft
                captured = null
            },
            onDismiss = { captured = null },
        )
    }
}

private suspend fun Context.importRules(uri: Uri): String {
    val text = checkNotNull(contentResolver.openInputStream(uri)).use {
        try {
            RuleRepository.readImportText(it)
        } catch (_: IllegalArgumentException) {
            return getString(R.string.msg_import_too_large)
        }
    }
    val count = try {
        RuleRepository.importJson(text)
    } catch (_: IllegalArgumentException) {
        return getString(R.string.msg_import_invalid)
    }
    return if (count == 0) getString(R.string.msg_import_none) else getString(R.string.msg_imported, count)
}
