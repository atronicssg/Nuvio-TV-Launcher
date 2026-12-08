package com.nuvio.tv.ui.screens.apps

import android.content.Context
import android.content.Intent
import android.media.tv.TvContract
import android.media.tv.TvInputManager

internal data class TvInput(val id: String, val label: String)

/** The TV's own HDMI, AV and other pass-through inputs, named as the TV names them. */
internal fun loadTvInputs(context: Context): List<TvInput> {
    val manager = context.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager ?: return emptyList()
    return runCatching {
        manager.tvInputList.filter { it.isPassthroughInput }.map { info ->
            val label = info.loadCustomLabel(context)?.toString()?.takeIf { it.isNotBlank() }
                ?: info.loadLabel(context)?.toString().orEmpty()
            TvInput(info.id, label.ifBlank { info.id })
        }.sortedBy { it.label.lowercase() }
    }.getOrDefault(emptyList())
}

internal fun openTvInput(context: Context, input: TvInput) {
    open(
        context,
        Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(input.id))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}
