package com.nuvio.tv.ui.screens.apps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

internal data class InstalledApp(
    val packageName: String,
    val label: String,
    /** Drawn to a bitmap by the loader, off the UI thread, so scrolling never does it. */
    val art: ImageBitmap,
    val launch: Intent
)

/** Every other app with a TV or phone launcher entry, TV entries preferred, sorted by name. */
internal fun loadInstalledApps(context: Context): List<InstalledApp> {
    val pm = context.packageManager
    return listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)
        .flatMap { category ->
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0)
        }
        .filter { it.activityInfo.packageName != context.packageName }
        .distinctBy { it.activityInfo.packageName }
        .map { info ->
            val activity = info.activityInfo
            InstalledApp(
                packageName = activity.packageName,
                label = info.loadLabel(pm).toString(),
                art = (activity.loadBanner(pm) ?: info.loadIcon(pm)).toTileBitmap(),
                launch = Intent(Intent.ACTION_MAIN)
                    .setClassName(activity.packageName, activity.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            )
        }
        .sortedBy { it.label.lowercase() }
}

/** Banners are 16:9; square icons stay square so they are not stretched. */
private fun Drawable.toTileBitmap(): ImageBitmap =
    toBitmap(320, if (intrinsicWidth > intrinsicHeight) 180 else 320).asImageBitmap()

/** Whether this app is what the Home button opens. */
internal fun isDefaultHome(context: Context): Boolean {
    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    val resolved = context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
    return resolved?.activityInfo?.packageName == context.packageName
}
