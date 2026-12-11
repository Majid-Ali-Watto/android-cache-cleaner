package com.majidev.androidcachecleaner

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings

enum class SessionState { IDLE, RUNNING, PAUSED, FINISHED, STOPPED }

enum class StepOutcome { CLEARED, ALREADY_EMPTY, SKIPPED }

data class CleanTarget(val packageName: String, val label: String, val cacheBytes: Long)

/**
 * Owns one cleaning run: the queue of apps, the current position and the per-app watchdog.
 * Lives in the process (not in MainActivity), so rotation or theme changes don't break a run.
 *
 * Every step gets a new [stepId]. The accessibility service reports results with the id it
 * was working on, so a late or duplicated callback can never advance the queue twice.
 * All functions must be called on the main thread.
 */
object CleanerSession {

    /** Upper bound per app, so an app without a Storage entry can't stall the run. */
    private const val STEP_TIMEOUT_MS = 25_000L

    /** Gives StorageStatsManager time to see the cleared caches before measuring. */
    private const val MEASURE_DELAY_MS = 1_500L

    private val handler = Handler(Looper.getMainLooper())
    private val listeners = LinkedHashSet<() -> Unit>()
    private var appContext: Context? = null

    var state = SessionState.IDLE
        private set
    var targets: List<CleanTarget> = emptyList()
        private set
    var index = 0
        private set
    var stepId = 0
        private set
    var stepStartedAt = 0L
        private set
    private val outcomeMap = LinkedHashMap<String, StepOutcome>()
    val outcomes: Map<String, StepOutcome> get() = outcomeMap

    /** Bytes freed by the last run, or null while it is still being measured. */
    var freedBytes: Long? = null
        private set

    /** True while MainActivity is in the foreground; the floating panel hides then. */
    var appInForeground = false
        private set

    val isRunning: Boolean get() = state == SessionState.RUNNING
    val isActive: Boolean get() = state == SessionState.RUNNING || state == SessionState.PAUSED
    val hasResult: Boolean get() = state == SessionState.FINISHED || state == SessionState.STOPPED
    val current: CleanTarget? get() = targets.getOrNull(index)

    private val timeoutRunnable = Runnable { completeStep(stepId, StepOutcome.SKIPPED) }

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    fun setAppInForeground(foreground: Boolean) {
        if (appInForeground == foreground) return
        appInForeground = foreground
        notifyListeners()
    }

    fun start(context: Context, list: List<CleanTarget>) {
        if (isActive || TeachSession.active || list.isEmpty()) return
        appContext = context.applicationContext
        targets = list.toList()
        index = 0
        outcomeMap.clear()
        freedBytes = null
        state = SessionState.RUNNING
        openCurrent()
    }

    fun pause() {
        if (state != SessionState.RUNNING) return
        cancelStep()
        state = SessionState.PAUSED
        notifyListeners()
    }

    fun resume() {
        if (state != SessionState.PAUSED) return
        state = SessionState.RUNNING
        openCurrent()
    }

    fun stop() {
        if (!isActive) return
        cancelStep()
        state = SessionState.STOPPED
        notifyListeners()
        measureFreedSpace()
    }

    /** Clears a finished or stopped run's summary. */
    fun dismissResult() {
        if (!hasResult) return
        state = SessionState.IDLE
        notifyListeners()
    }

    /** Called by the accessibility service; ignored unless [id] is the step in progress. */
    fun completeStep(id: Int, outcome: StepOutcome) {
        if (state != SessionState.RUNNING || id != stepId) return
        current?.let { outcomeMap[it.packageName] = outcome }
        index++
        openCurrent()
    }

    fun bringAppToFront(context: Context) {
        try {
            context.startActivity(
                Intent(context, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                )
            )
        } catch (_: Exception) {
            // Nothing useful to do; the user can reopen the app manually.
        }
    }

    /** Invalidates the current step and every delayed callback tied to it. */
    private fun cancelStep() {
        handler.removeCallbacks(timeoutRunnable)
        stepId++
    }

    private fun openCurrent() {
        cancelStep()
        val context = appContext
        val target = current
        if (context == null || target == null) {
            finish()
            return
        }

        stepStartedAt = SystemClock.uptimeMillis()
        notifyListeners()

        val opened = try {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.parse("package:${target.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
            true
        } catch (_: Exception) {
            false
        }

        if (opened) {
            handler.postDelayed(timeoutRunnable, STEP_TIMEOUT_MS)
        } else {
            val id = stepId
            handler.post { completeStep(id, StepOutcome.SKIPPED) }
        }
    }

    private fun finish() {
        state = SessionState.FINISHED
        notifyListeners()
        appContext?.let { bringAppToFront(it) }
        measureFreedSpace()
    }

    private fun measureFreedSpace() {
        val context = appContext ?: return
        val cleared = targets.filter { outcomeMap[it.packageName] == StepOutcome.CLEARED }
        if (cleared.isEmpty()) {
            freedBytes = 0L
            notifyListeners()
            return
        }
        val runTargets = targets
        Thread {
            SystemClock.sleep(MEASURE_DELAY_MS)
            val after = CacheAnalyzer.cacheSizes(context, cleared.map { it.packageName })
            val freed = cleared.sumOf { target ->
                val now = after[target.packageName] ?: return@sumOf 0L
                (target.cacheBytes - now).coerceAtLeast(0L)
            }
            handler.post {
                // Ignore the result if a new run started meanwhile.
                if (targets !== runTargets) return@post
                AppPrefs(context).addFreedBytes(freed)
                freedBytes = freed
                notifyListeners()
            }
        }.start()
    }

    private fun notifyListeners() {
        for (listener in listeners.toList()) listener()
    }
}
