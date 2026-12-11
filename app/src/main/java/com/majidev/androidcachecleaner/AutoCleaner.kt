package com.majidev.androidcachecleaner

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager

/**
 * Starts a scheduled run once it is due and the phone can actually be operated:
 * screen on, unlocked, accessibility connected, and charging if the user asked for that.
 * A 10-second countdown on the floating panel lets the user start now or skip.
 * Main thread only.
 */
object AutoCleaner {

    private const val COUNTDOWN_SECONDS = 10

    private val handler = Handler(Looper.getMainLooper())
    private val listeners = LinkedHashSet<() -> Unit>()
    private var preparing = false

    /** Apps the pending run will clean, or null when no countdown is showing. */
    var pendingTargets: List<CleanTarget>? = null
        private set
    var secondsLeft = 0
        private set

    val isCountingDown: Boolean get() = pendingTargets != null

    /** Set by the accessibility service while it is connected. */
    var serviceConnected = false

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    fun maybeRun(context: Context) {
        val app = context.applicationContext
        val prefs = AppPrefs(app)
        if (!prefs.autoRunDue || prefs.scheduleDays <= 0) return
        if (preparing || isCountingDown || CleanerSession.isActive || TeachSession.active) return
        if (!serviceConnected || !CacheAnalyzer.hasUsageAccess(app)) return
        if (!isUnlockedAndOn(app)) return
        if (prefs.scheduleOnlyWhileCharging && !isCharging(app)) return

        preparing = true
        Thread {
            val targets = try {
                selectTargets(app, prefs)
            } catch (_: Exception) {
                emptyList()
            }
            handler.post {
                preparing = false
                if (targets.isEmpty()) {
                    // Nothing worth cleaning this time.
                    markDone(app)
                } else if (!CleanerSession.isActive && !TeachSession.active) {
                    startCountdown(app, targets)
                }
            }
        }.start()
    }

    fun startNow(context: Context) {
        val targets = pendingTargets ?: return
        cancelCountdown()
        if (!serviceConnected) return  // Stays due; retried once the service is back.
        markDone(context)
        CleanerSession.start(context, targets)
    }

    fun skip(context: Context) {
        if (!isCountingDown) return
        cancelCountdown()
        markDone(context)
    }

    /** Uses the same filters and unticked apps as a manual run. */
    private fun selectTargets(context: Context, prefs: AppPrefs): List<CleanTarget> {
        val threshold = prefs.thresholdMb * 1024L * 1024L
        val excluded = prefs.excludedPackages
        val includeSystem = prefs.includeSystemApps
        return CacheAnalyzer.scan(context)
            .filter { it.cacheBytes >= threshold && (includeSystem || !it.isSystem) }
            .filter { it.packageName !in excluded }
            .map { CleanTarget(it.packageName, it.label, it.cacheBytes) }
    }

    private fun startCountdown(context: Context, targets: List<CleanTarget>) {
        pendingTargets = targets
        secondsLeft = COUNTDOWN_SECONDS
        notifyListeners()
        tick(context.applicationContext)
    }

    private fun tick(context: Context) {
        handler.postDelayed({
            if (!isCountingDown) return@postDelayed
            secondsLeft--
            when {
                // The user locked the phone: try again at the next unlock.
                !isUnlockedAndOn(context) -> {
                    cancelCountdown()
                }
                secondsLeft <= 0 -> startNow(context)
                else -> {
                    notifyListeners()
                    tick(context)
                }
            }
        }, 1_000L)
    }

    private fun cancelCountdown() {
        handler.removeCallbacksAndMessages(null)
        pendingTargets = null
        secondsLeft = 0
        notifyListeners()
    }

    private fun markDone(context: Context) {
        val prefs = AppPrefs(context)
        prefs.autoRunDue = false
        prefs.lastAutoRunAt = System.currentTimeMillis()
        AutoCleanScheduler.reschedule(context)
    }

    private fun isUnlockedAndOn(context: Context): Boolean {
        val power = context.getSystemService(PowerManager::class.java)
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        return power?.isInteractive == true && keyguard?.isKeyguardLocked != true
    }

    private fun isCharging(context: Context): Boolean {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        return (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
    }

    private fun notifyListeners() {
        for (listener in listeners.toList()) listener()
    }
}
