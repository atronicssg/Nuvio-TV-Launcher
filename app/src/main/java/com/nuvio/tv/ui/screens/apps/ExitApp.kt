package com.nuvio.tv.ui.screens.apps

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager

private tailrec fun Context.activityOrNull(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activityOrNull()
    else -> null
}

/**
 * Leaves Nuvio AT. When it is not the TV's home, the task simply closes. When it is, closing would
 * only bring it straight back, so the TV's own home screen is opened instead (the first other app
 * that answers the Home intent); if there is none, the task moves to the back.
 */
internal fun exitApp(context: Context) {
    val activity = context.activityOrNull()
    if (!isDefaultHome(context)) {
        activity?.finishAffinity()
        activity?.finishAndRemoveTask()
        return
    }
    val pm = context.packageManager
    val other = pm.queryIntentActivities(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
        PackageManager.MATCH_DEFAULT_ONLY
    ).firstOrNull { it.activityInfo.packageName != context.packageName }
    val launched = other?.let { info ->
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .setClassName(info.activityInfo.packageName, info.activityInfo.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.isSuccess
    } ?: false
    if (!launched) activity?.moveTaskToBack(true)
}
