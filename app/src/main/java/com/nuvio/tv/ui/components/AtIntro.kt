package com.nuvio.tv.ui.components

import com.nuvio.tv.ui.theme.NuvioPrimitives
import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.ChakraPetchFamily

/**
 * The short Nuvio AT intro: the logo fades and settles in, a soft blue glow pulses behind it, the
 * name rises in under it with a line that draws across, then everything fades out. About 1.7 s.
 *
 * Kept light for low-RAM TVs: one Animatable drives everything, every effect is read in the draw
 * or graphics-layer phase (no recomposition per frame), one bitmap, no extra libraries.
 */
object AtIntro {
    private const val PREFS = "at_intro"
    private const val KEY_LAST = "last_played_ms"

    /** Fallback only: at most once an hour when the boot counter cannot be read. */
    private const val MIN_GAP_MS = 60L * 60L * 1000L

    /** True while the intro is on screen. MainActivity reads it to let any key skip it. */
    val visible = mutableStateOf(false)

    private const val KEY_BOOT = "last_boot_count"

    private fun bootCount(context: Context): Int =
        try {
            android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.BOOT_COUNT, -1)
        } catch (_: Exception) {
            -1
        }

    /**
     * Plays once per TV boot: the first time the app starts after the TV was switched on or
     * restarted. If the boot counter is unreadable it falls back to the one-hour gap.
     */
    fun shouldPlay(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val boot = bootCount(context)
        if (boot >= 0) return prefs.getInt(KEY_BOOT, -1) != boot
        val last = prefs.getLong(KEY_LAST, 0L)
        return System.currentTimeMillis() - last > MIN_GAP_MS
    }

    fun markPlayed(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST, System.currentTimeMillis())
            .putInt(KEY_BOOT, bootCount(context))
            .apply()
    }

    fun skip() {
        visible.value = false
    }
}

private val IntroBackground = NuvioPrimitives.navy
private val IntroAccent = NuvioPrimitives.atBlue
private const val TOTAL_MS = 1700

/** Maps overall progress [0,1] to a 0..1 value inside the window [from, to] (also 0..1). */
private fun window(p: Float, from: Float, to: Float): Float =
    ((p - from) / (to - from)).coerceIn(0f, 1f)

@Composable
fun AtIntroOverlay(onFinished: () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(durationMillis = TOTAL_MS, easing = LinearEasing))
        onFinished()
    }
    val ease = remember { FastOutSlowInEasing }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = 1f - ease.transform(window(progress.value, 0.82f, 1f)) }
            .background(IntroBackground),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Logo mark: fade + settle from 88% to 100%, with a glow that pulses behind it.
            Box(
                modifier = Modifier
                    .size(300.dp)
                    .drawBehind {
                        val p = progress.value
                        val pulse = window(p, 0.10f, 0.45f)
                        val fade = 1f - window(p, 0.55f, 0.80f) * 0.6f
                        val a = 0.38f * ease.transform(pulse) * fade
                        if (a > 0.001f) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(IntroAccent.copy(alpha = a), Color.Transparent),
                                    center = center,
                                    radius = size.minDimension * (0.55f + 0.35f * pulse)
                                ),
                                radius = size.minDimension * (0.55f + 0.35f * pulse),
                                center = center
                            )
                        }
                    }
                    .graphicsLayer {
                        val t = ease.transform(window(progress.value, 0f, 0.30f))
                        alpha = t
                        val s = 0.88f + 0.12f * t
                        scaleX = s
                        scaleY = s
                    },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.app_logo_mark),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(Modifier.height(4.dp))

            // Name: rises 12 dp while fading in.
            Text(
                text = "NUVIO AT",
                fontFamily = ChakraPetchFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 34.sp,
                letterSpacing = 8.sp,
                color = NuvioPrimitives.white,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer {
                    val t = ease.transform(window(progress.value, 0.26f, 0.52f))
                    alpha = t
                    translationY = (1f - t) * 12.dp.toPx()
                }
            )

            Spacer(Modifier.height(14.dp))

            // Accent line that draws outward from the middle.
            Box(
                modifier = Modifier
                    .width(180.dp)
                    .height(3.dp)
                    .graphicsLayer {
                        scaleX = ease.transform(window(progress.value, 0.36f, 0.64f))
                    }
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, IntroAccent, Color.Transparent)
                        )
                    )
            )
        }
    }
}
