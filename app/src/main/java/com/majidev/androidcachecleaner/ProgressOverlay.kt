package com.majidev.androidcachecleaner

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ProgressBar
import android.widget.TextView

/**
 * Floating panel shown over Android Settings while a run is active, so the user can
 * pause or stop without fighting the automation to get back to the app.
 * Uses TYPE_ACCESSIBILITY_OVERLAY, which needs no extra permission.
 */
class ProgressOverlay(private val service: AccessibilityService) {

    private val windowManager = service.getSystemService(WindowManager::class.java)
    private var root: View? = null
    private lateinit var title: TextView
    private lateinit var app: TextView
    private lateinit var progress: ProgressBar
    private lateinit var pause: TextView
    private lateinit var stop: TextView

    fun update() {
        when {
            TeachSession.active -> {
                if (root == null && !show()) return
                bindTeach()
            }
            AutoCleaner.isCountingDown -> {
                if (root == null && !show()) return
                bindCountdown()
            }
            CleanerSession.isActive && !CleanerSession.appInForeground -> {
                if (root == null && !show()) return
                bindCleaning()
            }
            else -> hide()
        }
    }

    private fun bindCleaning() {
        val session = CleanerSession
        val total = session.targets.size
        val position = (session.index + 1).coerceAtMost(total)
        val paused = session.state == SessionState.PAUSED
        val res = service.resources

        title.text = if (paused) {
            res.getString(R.string.progress_paused)
        } else {
            res.getString(R.string.progress_running) + "  " +
                res.getString(R.string.progress_count, position, total)
        }
        app.text = session.current?.label.orEmpty()
        app.maxLines = 1
        progress.visibility = View.VISIBLE
        progress.max = total.coerceAtLeast(1)
        progress.progress = session.index
        pause.setText(if (paused) R.string.resume else R.string.pause)
        stop.setText(R.string.stop)
    }

    private fun bindCountdown() {
        val res = service.resources
        val targets = AutoCleaner.pendingTargets.orEmpty()
        title.text = res.getString(R.string.auto_overlay_title, AutoCleaner.secondsLeft)
        app.text = res.getString(
            R.string.auto_overlay_detail,
            res.getQuantityString(R.plurals.apps_count, targets.size, targets.size),
            android.text.format.Formatter.formatShortFileSize(service, targets.sumOf { it.cacheBytes })
        )
        app.maxLines = 1
        progress.visibility = View.GONE
        pause.setText(R.string.auto_start_now)
        stop.setText(R.string.auto_skip)
    }

    private fun bindTeach() {
        val res = service.resources
        val taps = TeachSession.taps
        title.text = res.getString(R.string.teach_overlay_title, TeachSession.sampleLabel)
        app.text = if (taps.isEmpty()) {
            res.getString(R.string.teach_overlay_hint)
        } else {
            taps.joinToString("  ›  ")
        }
        app.maxLines = 2
        progress.visibility = View.GONE
        pause.setText(R.string.teach_done)
        stop.setText(R.string.cancel)
    }

    fun hide() {
        val view = root ?: return
        root = null
        try {
            windowManager?.removeView(view)
        } catch (_: RuntimeException) {
            // Already detached.
        }
    }

    /** Drag the panel up or down so it never hides the button the user needs. */
    private fun enableDragging(view: View, params: WindowManager.LayoutParams) {
        var downRawY = 0f
        var downY = 0
        view.findViewById<View>(R.id.overlayCard).setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawY = event.rawY
                    downY = params.y
                }
                MotionEvent.ACTION_MOVE -> {
                    val maxY = service.resources.displayMetrics.heightPixels - view.height
                    // Gravity is BOTTOM, so y grows upward.
                    params.y = (downY - (event.rawY - downRawY).toInt()).coerceIn(0, maxY.coerceAtLeast(0))
                    try {
                        windowManager?.updateViewLayout(view, params)
                    } catch (_: RuntimeException) {
                        // Detached meanwhile.
                    }
                }
            }
            true
        }
    }

    private fun show(): Boolean {
        val wm = windowManager ?: return false
        val themed = ContextThemeWrapper(service, android.R.style.Theme_Material_NoActionBar)
        val view = LayoutInflater.from(themed).inflate(R.layout.overlay_progress, null)
        title = view.findViewById(R.id.overlayTitle)
        app = view.findViewById(R.id.overlayApp)
        progress = view.findViewById(R.id.overlayProgress)
        pause = view.findViewById(R.id.overlayPause)

        stop = view.findViewById(R.id.overlayStop)

        pause.setOnClickListener {
            when {
                TeachSession.active -> TeachSession.finish(service)
                AutoCleaner.isCountingDown -> AutoCleaner.startNow(service)
                CleanerSession.state == SessionState.PAUSED -> CleanerSession.resume()
                else -> CleanerSession.pause()
            }
        }
        stop.setOnClickListener {
            if (TeachSession.active) {
                TeachSession.cancel(service)
            } else if (AutoCleaner.isCountingDown) {
                AutoCleaner.skip(service)
            } else {
                CleanerSession.stop()
                CleanerSession.bringAppToFront(service)
            }
        }

        val density = service.resources.displayMetrics.density
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM
            y = (72 * density).toInt()
        }

        enableDragging(view, params)

        return try {
            wm.addView(view, params)
            root = view
            true
        } catch (_: RuntimeException) {
            false
        }
    }
}
