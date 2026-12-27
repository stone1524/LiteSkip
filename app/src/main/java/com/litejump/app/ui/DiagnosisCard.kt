package com.litejump.app.ui

import android.content.ActivityNotFoundException
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.litejump.app.R
import com.litejump.app.engine.Diagnosis
import com.litejump.app.engine.Finding
import com.litejump.app.engine.SkipService
import com.litejump.app.engine.configurationIssue
import com.litejump.app.rules.RuleRepository

@Composable
internal fun DiagnosisCard(apps: List<AppInfo>?) {
    val context = LocalContext.current
    val connected by SkipService.connection.collectAsStateWithLifecycle()
    val enabled by RuleRepository.masterEnabled.collectAsStateWithLifecycle()
    val report by Diagnosis.result.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf<List<AppInfo>?>(null) }
    val available = apps ?: loaded
    val status = when {
        !connected -> Finding.DISCONNECTED
        !enabled -> Finding.MASTER_OFF
        else -> report?.finding
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.diag_title), style = MaterialTheme.typography.titleMedium)
            report?.let { item ->
                val label = available?.firstOrNull { it.packageName == item.pkg }?.label ?: item.pkg
                Text(
                    stringResource(if (item.running) R.string.diag_running else R.string.diag_result, label),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            Text(
                stringResource(status?.message() ?: R.string.diag_intro),
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picking = true }, enabled = connected && enabled) {
                    Text(stringResource(R.string.diag_choose))
                }
                if (report != null) {
                    TextButton(onClick = Diagnosis::clear) {
                        Text(stringResource(if (report?.running == true) R.string.cancel else R.string.clear))
                    }
                }
            }
        }
    }
    if (!picking) return
    if (available == null) LaunchedEffect(Unit) { loaded = loadInstalledApps(context) }
    AppPickerDialog(
        title = stringResource(R.string.diag_choose),
        hint = stringResource(R.string.diag_hint),
        apps = available?.filterNot { it.packageName == context.packageName },
        selected = emptySet(),
        singleChoice = true,
        onToggle = { app ->
            picking = false
            val pkg = app.packageName
            val issue = configurationIssue(pkg, RuleRepository.snapshot(), SkipService.connection.value)
            Diagnosis.start(pkg, issue)
            if (issue == null) {
                try {
                    val intent = context.packageManager.getLaunchIntentForPackage(pkg)
                    if (intent == null) Diagnosis.start(pkg, Finding.LAUNCH_FAILED)
                    else context.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    Diagnosis.start(pkg, Finding.LAUNCH_FAILED)
                } catch (_: SecurityException) {
                    Diagnosis.start(pkg, Finding.LAUNCH_FAILED)
                }
            }
        },
        onDismiss = { picking = false },
    )
}

private fun Finding.message(): Int = when (this) {
    Finding.DISCONNECTED -> R.string.diag_disconnected
    Finding.MASTER_OFF -> R.string.diag_master_off
    Finding.PAUSED -> R.string.diag_paused
    Finding.EXCLUDED -> R.string.diag_excluded
    Finding.NO_SPLASH_RULE -> R.string.diag_no_splash
    Finding.LAUNCH_FAILED -> R.string.diag_launch_failed
    Finding.WAITING -> R.string.diag_waiting
    Finding.NO_EVENT -> R.string.diag_no_event
    Finding.NO_WINDOW -> R.string.diag_no_window
    Finding.OTHER_RULE -> R.string.diag_other
    Finding.OUTSIDE_WINDOW -> R.string.diag_outside
    Finding.NO_CONTROLS -> R.string.diag_no_controls
    Finding.NO_MATCH -> R.string.diag_no_match
    Finding.SMART_UNCONFIRMED -> R.string.diag_smart
    Finding.NOT_ACTIONABLE -> R.string.diag_not_actionable
    Finding.STALE -> R.string.diag_stale
    Finding.ACTION_FAILED -> R.string.diag_failed
    Finding.CLICKED -> R.string.diag_clicked
    Finding.SMART_CLICKED -> R.string.diag_smart_clicked
}
