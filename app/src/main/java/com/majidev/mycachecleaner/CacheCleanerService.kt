package com.majidev.mycachecleaner

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class CacheCleanerService : AccessibilityService() {

    companion object {
        var isCleaning = false
        var onStepDone: (() -> Unit)? = null
    }

    private var storageOpened = false
    private var clearCacheClicked = false
    private var pageAdvancePending = false
    private var pageHandler: Handler? = null
    private var advanceRunnable: Runnable? = null

    override fun onCreate() {
        super.onCreate()
        isCleaning = false
        storageOpened = false
        clearCacheClicked = false
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!isCleaning) return

        val eventPackage = event?.packageName?.toString()
        if (eventPackage != null &&
            eventPackage != "com.android.settings" &&
            eventPackage != "com.vivo.settings"
        ) {
            return
        }

        try {
            val rootNode = rootInActiveWindow ?: return

            if (storageOpened) {
                if (advanceIfCacheButtonDisabled(rootNode)) {
                    return
                }
                if (clickClearCache(rootNode)) {
                    clearCacheClicked = true
                    advanceRunnable?.let { runnable -> pageHandler?.removeCallbacks(runnable) }
                    pageHandler?.postDelayed({
                        if (clearCacheClicked) {
                            clearCacheClicked = false
                            storageOpened = false
                            onStepDone?.invoke()
                        }
                    }, 600)
                } else {
                    scrollDown(rootNode)
                }
                return
            }

            if (clickNodeByText(rootNode, "Storage") ||
                clickNodeByText(rootNode, "Storage & cache") ||
                clickNodeByText(rootNode, "Storage and cache")
            ) {
                storageOpened = true
                pageAdvancePending = false
                startTimeout()
            }
        } catch (_: RuntimeException) {
            // A Vivo settings page may recycle nodes while the UI is changing.
            // Reset page state instead of crashing the accessibility service.
            storageOpened = false
            clearCacheClicked = false
        }
    }

    private fun advanceIfCacheButtonDisabled(root: AccessibilityNodeInfo): Boolean {
        val labels = listOf("Clear cache", "Clear Cache", "Clear cached data")
        for (label in labels) {
            val nodes = try {
                root.findAccessibilityNodeInfosByText(label)
            } catch (_: RuntimeException) {
                emptyList()
            }
            for (node in nodes) {
                var candidate: AccessibilityNodeInfo? = node
                while (candidate != null) {
                    if (!candidate.isEnabled) {
                        if (!pageAdvancePending) {
                            pageAdvancePending = true
                            pageHandler?.postDelayed({
                                if (pageAdvancePending && isCleaning) {
                                    pageAdvancePending = false
                                    storageOpened = false
                                    onStepDone?.invoke()
                                }
                            }, 300)
                        }
                        return true
                    }
                    candidate = candidate.parent
                }
            }
        }
        return false
    }

    private fun clickClearCache(root: AccessibilityNodeInfo): Boolean {
        val clearLabels = listOf(
            "Clear cache",
            "Clear Cache",
            "Clear cached data"
        )
        for (label in clearLabels) {
            if (clickNodeByText(root, label)) return true
        }

        val nodes = try {
            root.findAccessibilityNodeInfosByText("cache")
        } catch (_: RuntimeException) {
            emptyList()
        }

        for (node in nodes) {
            val text = try { node.text?.toString().orEmpty() } catch (_: RuntimeException) { "" }
            val description = try { node.contentDescription?.toString().orEmpty() } catch (_: RuntimeException) { "" }
            val combined = "$text $description"
            if (combined.contains("clear", ignoreCase = true) &&
                combined.contains("cache", ignoreCase = true)
            ) {
                if (clickNode(node)) return true
            }
        }
        return false
    }

    private fun clickNodeByText(root: AccessibilityNodeInfo, text: String): Boolean {
        val nodes = try {
            root.findAccessibilityNodeInfosByText(text)
        } catch (_: RuntimeException) {
            emptyList()
        }

        for (node in nodes) {
            val nodeText = try { node.text?.toString().orEmpty() } catch (_: RuntimeException) { "" }
            val description = try { node.contentDescription?.toString().orEmpty() } catch (_: RuntimeException) { "" }
            if (nodeText.equals(text, ignoreCase = true) ||
                description.equals(text, ignoreCase = true)
            ) {
                if (clickNode(node)) return true
            }
        }
        return false
    }

    private fun clickNode(node: AccessibilityNodeInfo): Boolean {
        return try {
            var clickableNode: AccessibilityNodeInfo? = node
            while (clickableNode != null && !clickableNode.isClickable) {
                clickableNode = clickableNode.parent
            }

            if (clickableNode != null && clickableNode.isEnabled) {
                clickableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            } else {
                false
            }
        } catch (_: RuntimeException) {
            false
        }
    }

    private fun scrollDown(root: AccessibilityNodeInfo) {
        try {
            if (root.isScrollable) {
                root.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD.id)
                return
            }

            val nodes = root.findAccessibilityNodeInfosByText("cache")
            for (node in nodes) {
                var candidate: AccessibilityNodeInfo? = node
                while (candidate != null) {
                    if (candidate.isScrollable) {
                        candidate.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD.id)
                        return
                    }
                    candidate = candidate.parent
                }
            }
        } catch (_: RuntimeException) {
            // Ignore transient node recycling on Vivo.
        }
    }

    private fun startTimeout() {
        advanceRunnable?.let { runnable -> pageHandler?.removeCallbacks(runnable) }
        advanceRunnable = Runnable {
            if (storageOpened) {
                storageOpened = false
                onStepDone?.invoke()
            }
        }
        pageHandler?.postDelayed(advanceRunnable!!, 30000)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isCleaning = false
        storageOpened = false
        clearCacheClicked = false
        pageHandler = Handler(Looper.getMainLooper())
        advanceRunnable?.let { runnable -> pageHandler?.removeCallbacks(runnable) }
    }

    override fun onInterrupt() {
        isCleaning = false
        storageOpened = false
        clearCacheClicked = false
        pageHandler?.removeCallbacksAndMessages(null)
    }
}
