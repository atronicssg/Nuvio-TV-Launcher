package com.nuvio.tv.ui.screens.settings

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.R
import com.nuvio.tv.core.system.AppOptimizer
import com.nuvio.tv.core.system.FrameMeter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Diagnostics: what this build and this TV are, how much memory is free, whether the app is compiled
 * (see "Speed up this app"), and a frame meter that shows which screen drops frames. Everything is
 * read here; nothing is sent anywhere.
 */
@Composable
internal fun DiagnosticsSettingsContent(initialFocusRequester: FocusRequester? = null) {
    val context = LocalContext.current
    var meterOn by remember { mutableStateOf(FrameMeter.running) }
    var report by remember { mutableStateOf(FrameMeter.report()) }
    var reload by remember { mutableIntStateOf(0) }

    // Live numbers while the meter runs; a second is often enough and costs nothing between reads.
    LaunchedEffect(meterOn) {
        while (meterOn) {
            report = FrameMeter.report()
            delay(1000)
        }
        report = FrameMeter.report()
    }
    val compileStatus by produceState<String?>(null, reload) {
        value = withContext(Dispatchers.IO) { AppOptimizer.status(context) }
    }
    val memory = remember(reload) { memoryLine(context) }

    SettingsPane(
        title = stringResource(R.string.diag_page_title),
        subtitle = stringResource(R.string.diag_page_subtitle)
    ) {
        item(key = "diag_meter_section") { SettingsSectionLabel(stringResource(R.string.diag_section_meter)) }
        item(key = "diag_meter_toggle") {
            SettingsValueRow(
                title = stringResource(R.string.diag_meter_title),
                subtitle = stringResource(R.string.diag_meter_help),
                value = stringResource(if (meterOn) R.string.diag_meter_stop else R.string.diag_meter_start),
                onClick = {
                    val activity = context.findActivity()
                    if (meterOn) {
                        FrameMeter.stop()
                        meterOn = false
                    } else if (activity != null) {
                        FrameMeter.start(activity)
                        meterOn = true
                    }
                },
                trailingIcon = null,
                modifier = Modifier.optionalFocusRequester(initialFocusRequester)
            )
        }
        val total = report.total
        item(key = "diag_meter_total") {
            SettingsValueRow(
                title = stringResource(R.string.diag_meter_total),
                subtitle = if (total.frames == 0) {
                    stringResource(R.string.diag_meter_none)
                } else {
                    stringResource(
                        R.string.diag_meter_line,
                        total.frames, fmt(total.jankyPercent), fmt(total.p50Ms), fmt(total.p90Ms), fmt(total.p99Ms), fmt(total.worstMs)
                    )
                },
                value = if (total.frames == 0) null else stringResource(R.string.diag_meter_janky, fmt(total.jankyPercent)),
                onClick = {},
                trailingIcon = null
            )
        }
        report.byScreen.forEach { (name, stats) ->
            item(key = "diag_meter_$name") {
                SettingsValueRow(
                    title = name,
                    subtitle = stringResource(
                        R.string.diag_meter_line,
                        stats.frames, fmt(stats.jankyPercent), fmt(stats.p50Ms), fmt(stats.p90Ms), fmt(stats.p99Ms), fmt(stats.worstMs)
                    ),
                    value = stringResource(R.string.diag_meter_janky, fmt(stats.jankyPercent)),
                    onClick = {},
                    trailingIcon = null
                )
            }
        }

        item(key = "diag_app_section") { SettingsSectionLabel(stringResource(R.string.diag_section_app)) }
        item(key = "diag_app_version") {
            DiagRow(stringResource(R.string.diag_version), "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        }
        item(key = "diag_app_compile") {
            SettingsValueRow(
                title = stringResource(R.string.diag_compile),
                subtitle = stringResource(R.string.diag_compile_help),
                value = when {
                    compileStatus == null -> stringResource(R.string.diag_unknown)
                    AppOptimizer.isCompiled(compileStatus) -> stringResource(R.string.diag_compile_yes, compileStatus.orEmpty())
                    else -> stringResource(R.string.diag_compile_no, compileStatus.orEmpty())
                },
                onClick = { reload++ },
                trailingIcon = null
            )
        }

        item(key = "diag_tv_section") { SettingsSectionLabel(stringResource(R.string.diag_section_tv)) }
        item(key = "diag_tv_model") { DiagRow(stringResource(R.string.diag_model), "${Build.MANUFACTURER} ${Build.MODEL}") }
        item(key = "diag_tv_android") {
            DiagRow(stringResource(R.string.diag_android), "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        }
        item(key = "diag_tv_memory") {
            SettingsValueRow(
                title = stringResource(R.string.diag_memory),
                subtitle = stringResource(R.string.diag_memory_help),
                value = memory,
                onClick = { reload++ },
                trailingIcon = null
            )
        }
        item(key = "diag_tv_display") { DiagRow(stringResource(R.string.diag_display), displayLine(context)) }
    }
}

@Composable
private fun DiagRow(title: String, value: String) {
    SettingsValueRow(title = title, value = value, onClick = {}, trailingIcon = null)
}

private fun fmt(value: Float): String = String.format(Locale.US, "%.1f", value)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun memoryLine(context: Context): String {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
    val mb = 1024L * 1024L
    val low = if (info.lowMemory) " · low" else ""
    return "${info.availMem / mb} MB free of ${info.totalMem / mb} MB$low"
}

private fun displayLine(context: Context): String {
    val display = context.getSystemService(Context.DISPLAY_SERVICE)
        .let { it as android.hardware.display.DisplayManager }
        .getDisplay(android.view.Display.DEFAULT_DISPLAY)
        ?: return "?"
    val mode = display.mode
    return "${mode.physicalWidth} x ${mode.physicalHeight} @ ${fmt(display.refreshRate)} Hz"
}
