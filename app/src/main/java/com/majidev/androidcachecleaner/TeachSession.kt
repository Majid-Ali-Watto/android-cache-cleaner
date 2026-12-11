package com.majidev.androidcachecleaner

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/**
 * "Teach" mode: the user clears one app's cache by hand while the accessibility service
 * records the labels they tap in Settings. The result becomes this phone's custom steps.
 * Main thread only.
 */
object TeachSession {

    private const val MAX_TAPS = 8

    private val listeners = LinkedHashSet<() -> Unit>()
    private val tapList = ArrayList<String>()

    var active = false
        private set
    var sampleLabel = ""
        private set
    val taps: List<String> get() = tapList

    /** Taps from the last finished session, waiting for MainActivity to review them. */
    var pendingResult: List<String>? = null
        private set

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    fun start(context: Context, packageName: String, label: String): Boolean {
        if (active || CleanerSession.isActive) return false
        val opened = try {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.parse("package:$packageName"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        } catch (_: Exception) {
            false
        }
        if (!opened) return false
        active = true
        sampleLabel = label
        tapList.clear()
        pendingResult = null
        notifyListeners()
        return true
    }

    fun recordTap(label: String) {
        if (!active) return
        val clean = label.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty() || clean.length > 60) return
        if (tapList.lastOrNull().equals(clean, ignoreCase = true)) return
        tapList.add(clean)
        while (tapList.size > MAX_TAPS) tapList.removeAt(0)
        notifyListeners()
    }

    fun finish(context: Context) {
        if (!active) return
        active = false
        pendingResult = tapList.toList()
        notifyListeners()
        CleanerSession.bringAppToFront(context)
    }

    fun cancel(context: Context) {
        if (!active) return
        active = false
        tapList.clear()
        notifyListeners()
        CleanerSession.bringAppToFront(context)
    }

    fun consumeResult(): List<String>? = pendingResult.also { pendingResult = null }

    private fun notifyListeners() {
        for (listener in listeners.toList()) listener()
    }
}
