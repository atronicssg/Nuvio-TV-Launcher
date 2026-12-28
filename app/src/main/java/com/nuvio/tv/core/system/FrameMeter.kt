package com.nuvio.tv.core.system

import android.app.Activity
import android.os.Handler
import android.os.HandlerThread
import android.view.FrameMetrics
import android.view.Window
import java.lang.ref.WeakReference

/**
 * Measures how long each frame of this app takes to draw, on the TV itself, so a stutter can be found
 * without a PC. Android reports every frame's total time; a frame over the display's budget (16.7 ms at
 * 60 Hz) is a janky one. Frames are filed under the screen that was open, so one pass through the app
 * shows which screen drops frames. Off until started; it only reads numbers the system already makes.
 */
object FrameMeter {
    class Stats(
        val frames: Int,
        val janky: Int,
        val p50Ms: Float,
        val p90Ms: Float,
        val p99Ms: Float,
        val worstMs: Float
    ) {
        val jankyPercent: Float get() = if (frames == 0) 0f else janky * 100f / frames
    }

    class Report(val total: Stats, val byScreen: List<Pair<String, Stats>>, val budgetMs: Float)

    /** The screen the app is showing now; set by the navigation. */
    @Volatile var screen: String = ""

    @Volatile var running: Boolean = false
        private set

    private const val MAX_FRAMES_PER_SCREEN = 6_000
    private const val DEFAULT_BUDGET_MS = 16.7f

    private val lock = Any()
    private val perScreen = LinkedHashMap<String, ArrayList<Float>>()
    private var budgetMs = DEFAULT_BUDGET_MS
    private var thread: HandlerThread? = null
    private var window: WeakReference<Window>? = null
    private var listener: Window.OnFrameMetricsAvailableListener? = null

    fun start(activity: Activity) {
        if (running) return
        synchronized(lock) {
            perScreen.clear()
            val rate = activity.windowManager.defaultDisplay.refreshRate
            budgetMs = if (rate > 20f) 1000f / rate else DEFAULT_BUDGET_MS
        }
        val worker = HandlerThread("frame-meter").also { it.start() }
        val callback = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            record(metrics.getMetric(FrameMetrics.TOTAL_DURATION) / 1_000_000f)
        }
        activity.window.addOnFrameMetricsAvailableListener(callback, Handler(worker.looper))
        thread = worker
        window = WeakReference(activity.window)
        listener = callback
        running = true
    }

    fun stop() {
        if (!running) return
        running = false
        val callback = listener
        if (callback != null) runCatching { window?.get()?.removeOnFrameMetricsAvailableListener(callback) }
        listener = null
        window = null
        thread?.quitSafely()
        thread = null
    }

    private fun record(ms: Float) {
        val key = screen.ifBlank { "(unknown)" }
        synchronized(lock) {
            val list = perScreen.getOrPut(key) { ArrayList() }
            if (list.size < MAX_FRAMES_PER_SCREEN) list.add(ms)
        }
    }

    /** The numbers so far: all screens together, and each screen with at least 30 frames. */
    fun report(): Report {
        val copy: Map<String, List<Float>>
        val budget: Float
        synchronized(lock) {
            copy = perScreen.mapValues { it.value.toList() }
            budget = budgetMs
        }
        val all = copy.values.flatten()
        val byScreen = copy.filter { it.value.size >= 30 }
            .map { (name, values) -> name to statsOf(values, budget) }
            .sortedByDescending { it.second.jankyPercent }
        return Report(statsOf(all, budget), byScreen, budget)
    }

    private fun statsOf(values: List<Float>, budget: Float): Stats {
        if (values.isEmpty()) return Stats(0, 0, 0f, 0f, 0f, 0f)
        val sorted = values.sorted()
        fun at(p: Float) = sorted[((sorted.size - 1) * p).toInt()]
        return Stats(
            frames = sorted.size,
            janky = sorted.count { it > budget },
            p50Ms = at(0.5f),
            p90Ms = at(0.9f),
            p99Ms = at(0.99f),
            worstMs = sorted.last()
        )
    }
}
