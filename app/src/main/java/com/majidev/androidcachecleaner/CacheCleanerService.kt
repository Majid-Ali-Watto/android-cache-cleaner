package com.majidev.androidcachecleaner

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Drives the system Settings app for the step [CleanerSession] is on:
 * App info › (storage entry) › Clear cache › (optional confirmation).
 *
 * Receives no events at all until the user starts cleaning or teaching, and only ever
 * receives events from the Settings packages of this device.
 */
class CacheCleanerService : AccessibilityService() {

    private enum class Phase { APP_INFO, STORAGE, CONFIRM, WAITING }

    private class TextNode(val node: AccessibilityNodeInfo, val text: String)

    private val handler = Handler(Looper.getMainLooper())
    private var overlay: ProgressOverlay? = null
    private val sessionListener: () -> Unit = { onSessionChanged() }

    private var settingsPackages: Set<String> = KNOWN_SETTINGS_PACKAGES
    private var listening: Boolean? = null
    private var labels = StepLabels(emptyList(), emptyList(), emptyList())

    private var activeStep = -1
    private var phase = Phase.WAITING
    private var windowChanged = false
    private var phaseStartedAt = 0L
    private var lastScrollAt = 0L
    private var scrollCount = 0
    private var processScheduled = false

    /** Unlock, screen-on and charger events: the moments a due scheduled run may start. */
    private val deviceStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            try {
                AutoCleaner.maybeRun(context)
            } catch (_: Exception) {
                // Try again at the next event.
            }
        }
    }
    private var receiverRegistered = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        settingsPackages = KNOWN_SETTINGS_PACKAGES + resolveSettingsPackages()
        overlay = ProgressOverlay(this)
        CleanerSession.addListener(sessionListener)
        TeachSession.addListener(sessionListener)
        AutoCleaner.addListener(sessionListener)
        AutoCleaner.serviceConnected = true
        registerDeviceStateReceiver()
        onSessionChanged()
        try {
            AutoCleaner.maybeRun(this)
        } catch (_: Exception) {
            // Retried at the next unlock.
        }
    }

    private fun registerDeviceStateReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_POWER_CONNECTED)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(deviceStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(deviceStateReceiver, filter)
            }
            receiverRegistered = true
        } catch (_: Exception) {
            receiverRegistered = false
        }
    }

    /** Finds which app shows "App info" on this device (differs between Android skins). */
    private fun resolveSettingsPackages(): Set<String> {
        val intents = listOf(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")),
            Intent(Settings.ACTION_SETTINGS)
        )
        return intents.mapNotNull { intent ->
            try {
                packageManager.resolveActivity(intent, 0)?.activityInfo?.packageName
            } catch (_: Exception) {
                null
            }
        }.filter { it != "android" && it != packageName }.toSet()
    }

    /**
     * Turns event delivery on only while cleaning or teaching. While idle the system sends
     * this service nothing, so it can't slow down or crash anything.
     */
    private fun updateListening() {
        val active = CleanerSession.isRunning || TeachSession.active
        if (listening == active) return
        try {
            val info = serviceInfo ?: return
            info.eventTypes = if (active) ACTIVE_EVENT_TYPES else 0
            info.packageNames = settingsPackages.toTypedArray()
            serviceInfo = info
            listening = active
        } catch (_: Exception) {
            // Keep the previous configuration; event handling still filters by package.
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Any exception thrown here crashes the process, and Android then reports the
        // service as "malfunctioning" and turns it off. Never let one escape.
        try {
            if (event == null) return
            val eventPackage = event.packageName?.toString() ?: return
            if (eventPackage !in settingsPackages) return

            if (TeachSession.active) {
                if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) recordTap(event)
                return
            }
            if (!CleanerSession.isRunning) return

            syncStep()
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) windowChanged = true
            if (phase == Phase.WAITING || processScheduled) return

            // Settings emits bursts of content-change events. Inspect the window at most once
            // per interval, so the main thread never gets flooded (which causes an ANR).
            processScheduled = true
            handler.postDelayed(processRunnable, PROCESS_INTERVAL_MS)
        } catch (_: Exception) {
            // Ignore; the next event retries.
        }
    }

    private val processRunnable = Runnable {
        processScheduled = false
        try {
            processWindow()
        } catch (_: Exception) {
            // Settings may recycle nodes while the UI changes; retry on the next event.
        }
    }

    // Cleaning -----------------------------------------------------------------------------

    /** Resets page state whenever the session moves to a new app. */
    private fun syncStep() {
        val step = CleanerSession.stepId
        if (step == activeStep) return
        handler.removeCallbacksAndMessages(null)
        processScheduled = false
        activeStep = step
        labels = CleanProfile.labels(AppPrefs(this))
        enterPhase(Phase.APP_INFO)
        windowChanged = false
    }

    private fun enterPhase(next: Phase) {
        phase = next
        phaseStartedAt = SystemClock.uptimeMillis()
        scrollCount = 0
        lastScrollAt = 0L
    }

    private fun processWindow() {
        if (!CleanerSession.isRunning || CleanerSession.stepId != activeStep) return
        if (phase == Phase.WAITING) return
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() !in settingsPackages) return
        val nodes = snapshot(root, MAX_NODES_VISITED)

        when (phase) {
            Phase.APP_INFO -> {
                // Events from the previous app's page can still arrive right after a new step
                // starts. Wait for the new App info window (or a short grace period).
                val elapsed = SystemClock.uptimeMillis() - CleanerSession.stepStartedAt
                if (!windowChanged && elapsed < WINDOW_GRACE_MS) return

                // Some phones show Clear cache directly on App info.
                findLabel(nodes, labels.clear)?.let { handleClearButton(it); return }
                val storage = findLabel(nodes, labels.storage)
                if (storage != null && safeClick(storage)) {
                    enterPhase(Phase.STORAGE)
                } else {
                    scrollForward(root)
                }
            }
            Phase.STORAGE -> {
                val clear = findLabel(nodes, labels.clear) ?: findFuzzyClearCache(nodes)
                if (clear != null) handleClearButton(clear) else scrollForward(root)
            }
            Phase.CONFIRM -> {
                // Only confirm in a dialog that is about cache and says nothing about data.
                val windowText = nodes.joinToString(" ") { it.text }
                if (!CleanProfile.isSafeCacheDialog(windowText)) return
                val confirm = findLabel(nodes, labels.confirm) ?: return
                if (safeClick(confirm)) finishStep(StepOutcome.CLEARED, CLEARED_SETTLE_MS)
            }
            Phase.WAITING -> Unit
        }
    }

    private fun handleClearButton(node: TextNode) {
        if (isDisabled(node.node)) {
            // The button is disabled when the cache is already empty.
            finishStep(StepOutcome.ALREADY_EMPTY, 300)
            return
        }
        if (!safeClick(node)) return

        // Some phones ask for confirmation. Give a dialog a moment to appear, then move on.
        enterPhase(Phase.CONFIRM)
        val step = activeStep
        handler.postDelayed({
            if (phase == Phase.CONFIRM && activeStep == step) {
                finishStep(StepOutcome.CLEARED, 0)
            }
        }, CONFIRM_WINDOW_MS)
    }

    /** Reports the outcome once; [Phase.WAITING] blocks any further taps on this page. */
    private fun finishStep(outcome: StepOutcome, delayMs: Long) {
        phase = Phase.WAITING
        val step = activeStep
        handler.postDelayed({ CleanerSession.completeStep(step, outcome) }, delayMs)
    }

    // Node helpers -------------------------------------------------------------------------

    /** All text-bearing nodes in the window, read once per pass instead of one search per label. */
    private fun snapshot(root: AccessibilityNodeInfo, budget: Int): List<TextNode> {
        val result = ArrayList<TextNode>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < budget) {
            val node = queue.removeFirst()
            visited++
            textOf(node)?.let { result.add(TextNode(node, it)) }
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
        }
        return result
    }

    private fun textOf(node: AccessibilityNodeInfo): String? = try {
        (node.text ?: node.contentDescription)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
    } catch (_: RuntimeException) {
        null
    }

    /** Exact, case-insensitive match, in label priority order. */
    private fun findLabel(nodes: List<TextNode>, wanted: List<String>): TextNode? {
        for (label in wanted) {
            nodes.firstOrNull { it.text.equals(label, ignoreCase = true) }?.let { return it }
        }
        return null
    }

    /** Fallback for English variants such as "Clear the cache". */
    private fun findFuzzyClearCache(nodes: List<TextNode>): TextNode? = nodes.firstOrNull {
        val lower = it.text.lowercase()
        lower.length <= 40 && lower.contains("clear") && lower.contains("cache") &&
            !lower.contains("storage") && !lower.contains("data")
    }

    private fun isDisabled(node: AccessibilityNodeInfo): Boolean {
        var candidate: AccessibilityNodeInfo? = node
        var depth = 0
        while (candidate != null && depth < MAX_PARENT_DEPTH) {
            if (!candidate.isEnabled) return true
            if (candidate.isClickable) return false
            candidate = candidate.parent
            depth++
        }
        return false
    }

    /**
     * Taps the node (or its nearest clickable parent) unless any label involved is on the
     * blocklist. This is the single gate every tap goes through.
     */
    private fun safeClick(target: TextNode): Boolean = try {
        if (CleanProfile.isBlocked(target.text)) {
            false
        } else {
            var clickable: AccessibilityNodeInfo? = target.node
            var depth = 0
            while (clickable != null && !clickable.isClickable && depth < MAX_PARENT_DEPTH) {
                clickable = clickable.parent
                depth++
            }
            val parentText = clickable?.let { textOf(it) }.orEmpty()
            clickable != null && clickable.isClickable && clickable.isEnabled &&
                !CleanProfile.isBlocked(parentText) &&
                clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
    } catch (_: RuntimeException) {
        false
    }

    private fun scrollForward(root: AccessibilityNodeInfo) {
        val now = SystemClock.uptimeMillis()
        if (now - phaseStartedAt < SCROLL_SETTLE_MS) return
        if (now - lastScrollAt < SCROLL_INTERVAL_MS || scrollCount >= MAX_SCROLLS) return
        lastScrollAt = now
        scrollCount++
        try {
            findScrollable(root)?.performAction(
                AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD.id
            )
        } catch (_: Exception) {
            // Ignore transient node recycling.
        }
    }

    private fun findScrollable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_NODES_VISITED) {
            val node = queue.removeFirst()
            visited++
            if (node.isScrollable) return node
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
        }
        return null
    }

    // Teaching -----------------------------------------------------------------------------

    private fun recordTap(event: AccessibilityEvent) {
        // A settings row reports [title, summary]; the title is the label to remember.
        val fromEvent = event.text.orEmpty()
            .map { it?.toString()?.trim().orEmpty() }
            .firstOrNull { it.isNotEmpty() }
            .orEmpty()
        val label = fromEvent.ifEmpty {
            event.contentDescription?.toString()?.trim().orEmpty()
        }.ifEmpty {
            event.source?.let { source -> snapshot(source, 20).firstOrNull()?.text }.orEmpty()
        }
        TeachSession.recordTap(label)
    }

    // Lifecycle ----------------------------------------------------------------------------

    private fun onSessionChanged() {
        if (!CleanerSession.isRunning) {
            // Pause/Stop/finish: drop every pending tap or advance callback.
            handler.removeCallbacksAndMessages(null)
            processScheduled = false
            phase = Phase.WAITING
        }
        updateListening()
        try {
            overlay?.update()
        } catch (_: Exception) {
            // The panel is optional; never crash the service over it.
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        CleanerSession.removeListener(sessionListener)
        TeachSession.removeListener(sessionListener)
        AutoCleaner.removeListener(sessionListener)
        AutoCleaner.serviceConnected = false
        if (receiverRegistered) {
            try {
                unregisterReceiver(deviceStateReceiver)
            } catch (_: Exception) {
                // Already unregistered.
            }
            receiverRegistered = false
        }
        handler.removeCallbacksAndMessages(null)
        overlay?.hide()
        overlay = null
        // Without the service nothing can tap, so don't leave a run timing out app by app.
        CleanerSession.stop()
        super.onDestroy()
    }

    companion object {
        /** Always allowed; the device's own App info package is added at runtime. */
        private val KNOWN_SETTINGS_PACKAGES = setOf(
            "com.android.settings",
            "com.vivo.settings",
            "com.miui.securitycenter",
            "com.coloros.settings",
            "com.oplus.settings",
            "com.huawei.systemmanager",
            "com.hihonor.systemmanager",
            "com.transsion.settings"
        )

        private const val ACTIVE_EVENT_TYPES =
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                AccessibilityEvent.TYPE_VIEW_CLICKED

        private const val WINDOW_GRACE_MS = 1_500L
        private const val CONFIRM_WINDOW_MS = 1_200L
        private const val CLEARED_SETTLE_MS = 600L
        private const val SCROLL_SETTLE_MS = 600L
        private const val SCROLL_INTERVAL_MS = 450L
        private const val MAX_SCROLLS = 8
        private const val MAX_NODES_VISITED = 300
        private const val MAX_PARENT_DEPTH = 5
        private const val PROCESS_INTERVAL_MS = 250L
    }
}
