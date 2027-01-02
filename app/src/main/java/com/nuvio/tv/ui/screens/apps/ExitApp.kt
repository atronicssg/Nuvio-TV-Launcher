package com.nuvio.tv.ui.screens.apps

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import com.nuvio.tv.core.system.HomeOverrideService

private tailrec fun Context.activityOrNull(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activityOrNull()
    else -> null
}

/**
 * Leaves Nuvio AT for good: the TV's own home screen opens (the first other app that answers Home,
 * found the same way the home override finds it) and this app's task is closed, so it is not left
 * behind. The home override is told to stand aside for a few seconds; without that it would see the
 * stock launcher and bring Nuvio AT straight back, to the profile picker.
 */
internal fun exitApp(context: Context) {
    val activity = context.activityOrNull()
    HomeOverrideService.bypassForExit()
    val stock = HomeOverrideService.findStockHomes(context).firstOrNull()
    if (stock != null) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .setComponent(stock)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
    activity?.finishAffinity()
    activity?.finishAndRemoveTask()
}
