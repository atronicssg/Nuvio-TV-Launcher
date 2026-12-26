package com.nuvio.tv.ui.screens.apps

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Button
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.system.AdbLocal
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch

/** One line of an app's menu. [closes] dismisses the menu after it runs. */
internal class AppMenuAction(val label: String, val closes: Boolean = true, val run: () -> Unit)

/**
 * What can be done with [app]: reorder, hide or show, and the system's own app info, uninstall and
 * close. [arranged] is the list the order is kept in (the rail's visible apps, or every app on the
 * Apps tab); [hidden] says whether the app is currently hidden from the rail.
 */
internal fun appMenuActions(
    context: Context,
    controller: AppsController,
    app: InstalledApp,
    arranged: List<InstalledApp>,
    hidden: Boolean
): List<AppMenuAction> {
    val index = arranged.indexOfFirst { it.packageName == app.packageName }
    val actions = mutableListOf<AppMenuAction>()
    if (index > 0) {
        actions += AppMenuAction(context.getString(R.string.apps_move_top)) { controller.move(app, -index, arranged) }
        actions += AppMenuAction(context.getString(R.string.apps_move_up), closes = false) { controller.move(app, -1, arranged) }
    }
    if (index in 0 until arranged.lastIndex) {
        actions += AppMenuAction(context.getString(R.string.apps_move_down), closes = false) { controller.move(app, 1, arranged) }
    }
    actions += if (hidden) {
        AppMenuAction(context.getString(R.string.apps_unhide)) { controller.unhide(app) }
    } else {
        AppMenuAction(context.getString(R.string.apps_hide)) { controller.hide(app) }
    }
    actions += AppMenuAction(context.getString(R.string.apps_info)) {
        open(
            context,
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
    actions += AppMenuAction(context.getString(R.string.apps_close)) { closeApp(context, app.packageName) }
    if (!isSystemApp(context, app.packageName)) {
        actions += AppMenuAction(context.getString(R.string.apps_uninstall)) {
            open(
                context,
                Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
    return actions
}

private fun isSystemApp(context: Context, pkg: String): Boolean =
    runCatching {
        val flags = context.packageManager.getApplicationInfo(pkg, 0).flags
        flags and ApplicationInfo.FLAG_SYSTEM != 0 && flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP == 0
    }.getOrDefault(true)

private val PACKAGE_NAME = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")

/** Ends the app's background processes; a full force-stop too when network debugging is allowed. */
@Suppress("OPT_IN_USAGE")
private fun closeApp(context: Context, pkg: String) {
    if (!PACKAGE_NAME.matches(pkg)) return
    runCatching {
        context.getSystemService(ActivityManager::class.java)?.killBackgroundProcesses(pkg)
    }
    if (AdbLocal.state == AdbLocal.State.OK) {
        val app = context.applicationContext
        GlobalScope.launch(Dispatchers.IO) { AdbLocal.exec(app, "am force-stop $pkg") }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun AppMenu(app: InstalledApp, actions: List<AppMenuAction>, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .background(NuvioTheme.colors.BackgroundElevated, RoundedCornerShape(16.dp))
                .padding(24.dp)
                .width(300.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(app.label, style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary)
            // Actions that do not apply are left out, so focus never lands on a button that does nothing.
            actions.forEachIndexed { i, action ->
                Button(
                    onClick = {
                        action.run()
                        if (action.closes) onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth().let { if (i == 0) it.focusRequester(first) else it }
                ) { Text(action.label) }
            }
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.apps_done)) }
        }
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}
