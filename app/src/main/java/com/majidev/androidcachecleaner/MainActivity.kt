package com.majidev.androidcachecleaner

import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private lateinit var prefs: AppPrefs
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val sessionListener: () -> Unit = { renderSession() }

    private var allApps: List<AppCacheInfo> = emptyList()
    private var excluded = mutableSetOf<String>()
    private var analyzing = false
    private var analysisGeneration = 0
    private var accessibilityEnabled = false
    private var usageAccessGranted = false
    private var batteryUnrestricted = false
    private var resultMeasured = false
    private var lastAnalyzedAt = 0L
    private var analyzedWithUsageAccess = false
    private var showAllApps = false
    private var optionsExpanded = false

    /** Rows are created once per app and reused; inflating is the costly part. */
    private val rowCache = HashMap<String, View>()

    private lateinit var appHeader: View
    private lateinit var optionsContainer: View
    private lateinit var optionsSummary: TextView
    private lateinit var optionsChevron: TextView
    private lateinit var showMore: TextView
    private lateinit var tagline: TextView
    private lateinit var themeToggle: TextView
    private lateinit var storageFree: TextView
    private lateinit var storageTotal: TextView
    private lateinit var storageBar: ProgressBar
    private lateinit var statCache: TextView
    private lateinit var statCacheApps: TextView
    private lateinit var statSelected: TextView
    private lateinit var statSelectedApps: TextView
    private lateinit var setupCard: View
    private lateinit var setupAccessibility: View
    private lateinit var restrictedLink: View
    private lateinit var setupUsage: View
    private lateinit var setupBattery: View
    private lateinit var stepsPath: TextView
    private lateinit var stepsNote: TextView
    private lateinit var btnTeach: Button
    private lateinit var btnEditSteps: Button
    private lateinit var btnResetSteps: View
    private lateinit var scheduleSwitch: Switch
    private lateinit var scheduleOptions: View
    private lateinit var scheduleTime: TextView
    private lateinit var scheduleCharging: Switch
    private lateinit var scheduleNext: TextView
    private lateinit var scheduleChips: Map<Int, TextView>
    private lateinit var progressCard: View
    private lateinit var progressTitle: TextView
    private lateinit var progressCount: TextView
    private lateinit var progressApp: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var btnPause: Button
    private lateinit var resultCard: View
    private lateinit var resultTitle: TextView
    private lateinit var resultFreed: TextView
    private lateinit var filterCard: View
    private lateinit var thresholdValue: TextView
    private lateinit var thresholdSeek: SeekBar
    private lateinit var systemSwitch: Switch
    private lateinit var appsTitle: TextView
    private lateinit var analyzingBar: View
    private lateinit var appsEmpty: TextView
    private lateinit var appList: LinearLayout
    private lateinit var actionBar: View
    private lateinit var btnClean: Button

    // Theme -------------------------------------------------------------------------------

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        val night = when (AppPrefs(newBase).themeMode) {
            AppPrefs.THEME_DARK -> Configuration.UI_MODE_NIGHT_YES
            AppPrefs.THEME_LIGHT -> Configuration.UI_MODE_NIGHT_NO
            else -> return
        }
        applyOverrideConfiguration(Configuration().apply { uiMode = night })
    }

    private fun isNight(): Boolean =
        resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES

    private fun cycleTheme() {
        prefs.themeMode = when (prefs.themeMode) {
            AppPrefs.THEME_SYSTEM -> AppPrefs.THEME_LIGHT
            AppPrefs.THEME_LIGHT -> AppPrefs.THEME_DARK
            else -> AppPrefs.THEME_SYSTEM
        }
        recreate()
    }

    // Lifecycle ---------------------------------------------------------------------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = AppPrefs(this)
        excluded = prefs.excludedPackages.toMutableSet()
        setContentView(R.layout.activity_main)
        if (!isNight()) {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = window.decorView.systemUiVisibility or
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }

        bindViews()
        systemSwitch.isChecked = prefs.includeSystemApps
        setupListeners()
        renderThemeToggle()
        renderThreshold()
        renderSteps()
        if (prefs.scheduleDays > 0) AutoCleanScheduler.reschedule(this)
        renderSchedule()

        resultMeasured = CleanerSession.freedBytes != null
        CleanerSession.addListener(sessionListener)
    }

    override fun onResume() {
        super.onResume()
        CleanerSession.setAppInForeground(true)
        accessibilityEnabled = isAccessibilityEnabled()
        usageAccessGranted = CacheAnalyzer.hasUsageAccess(this)
        batteryUnrestricted = getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(packageName) == true
        renderSetup()
        renderTagline()
        renderSession()
        if (!CleanerSession.isActive) analyze()
        renderOptions()

        // Returning from teaching (via Done, Cancel, or by switching back to the app).
        if (TeachSession.active) TeachSession.finish(this)
        TeachSession.consumeResult()?.let { onTaught(it) }
        renderSchedule()
        AutoCleaner.maybeRun(this)
    }

    override fun onPause() {
        CleanerSession.setAppInForeground(false)
        super.onPause()
    }

    override fun onDestroy() {
        CleanerSession.removeListener(sessionListener)
        analysisGeneration++
        executor.shutdownNow()
        super.onDestroy()
    }

    // Views -------------------------------------------------------------------------------

    private fun bindViews() {
        appHeader = findViewById(R.id.appHeader)
        optionsContainer = findViewById(R.id.optionsContainer)
        optionsSummary = findViewById(R.id.optionsSummary)
        optionsChevron = findViewById(R.id.optionsChevron)
        showMore = findViewById(R.id.showMore)
        tagline = findViewById(R.id.tagline)
        themeToggle = findViewById(R.id.themeToggle)
        storageFree = findViewById(R.id.storageFree)
        storageTotal = findViewById(R.id.storageTotal)
        storageBar = findViewById(R.id.storageBar)
        statCache = findViewById(R.id.statCache)
        statCacheApps = findViewById(R.id.statCacheApps)
        statSelected = findViewById(R.id.statSelected)
        statSelectedApps = findViewById(R.id.statSelectedApps)
        setupCard = findViewById(R.id.setupCard)
        setupAccessibility = findViewById(R.id.setupAccessibility)
        restrictedLink = findViewById(R.id.restrictedLink)
        setupUsage = findViewById(R.id.setupUsage)
        setupBattery = findViewById(R.id.setupBattery)
        stepsPath = findViewById(R.id.stepsPath)
        stepsNote = findViewById(R.id.stepsNote)
        btnTeach = findViewById(R.id.btnTeach)
        btnEditSteps = findViewById(R.id.btnEditSteps)
        btnResetSteps = findViewById(R.id.btnResetSteps)
        scheduleSwitch = findViewById(R.id.scheduleSwitch)
        scheduleOptions = findViewById(R.id.scheduleOptions)
        scheduleTime = findViewById(R.id.scheduleTime)
        scheduleCharging = findViewById(R.id.scheduleCharging)
        scheduleNext = findViewById(R.id.scheduleNext)
        scheduleChips = mapOf(
            1 to findViewById(R.id.chipDaily),
            3 to findViewById(R.id.chip3Days),
            7 to findViewById(R.id.chipWeekly)
        )
        progressCard = findViewById(R.id.progressCard)
        progressTitle = findViewById(R.id.progressTitle)
        progressCount = findViewById(R.id.progressCount)
        progressApp = findViewById(R.id.progressApp)
        progressBar = findViewById(R.id.progressBar)
        btnPause = findViewById(R.id.btnPause)
        resultCard = findViewById(R.id.resultCard)
        resultTitle = findViewById(R.id.resultTitle)
        resultFreed = findViewById(R.id.resultFreed)
        filterCard = findViewById(R.id.filterCard)
        thresholdValue = findViewById(R.id.thresholdValue)
        thresholdSeek = findViewById(R.id.thresholdSeek)
        systemSwitch = findViewById(R.id.systemSwitch)
        appsTitle = findViewById(R.id.appsTitle)
        analyzingBar = findViewById(R.id.analyzingBar)
        appsEmpty = findViewById(R.id.appsEmpty)
        appList = findViewById(R.id.appList)
        actionBar = findViewById(R.id.actionBar)
        btnClean = findViewById(R.id.btnClean)

        setupRow(setupAccessibility, R.string.setup_accessibility, R.string.setup_accessibility_desc) {
            openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        }
        setupRow(setupUsage, R.string.setup_usage, R.string.setup_usage_desc) {
            openSettings(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        }
        setupRow(setupBattery, R.string.setup_battery, R.string.setup_battery_desc) {
            requestBatteryExemption()
        }
        statLabel(R.id.resultCleared, R.string.result_cleared)
        statLabel(R.id.resultEmpty, R.string.result_empty)
        statLabel(R.id.resultSkipped, R.string.result_skipped)
    }

    private fun setupRow(row: View, name: Int, desc: Int, onClick: () -> Unit) {
        row.findViewById<TextView>(R.id.setupName).setText(name)
        row.findViewById<TextView>(R.id.setupDesc).setText(desc)
        row.findViewById<Button>(R.id.setupButton).setOnClickListener { onClick() }
    }

    private fun statLabel(id: Int, label: Int) {
        findViewById<View>(id).findViewById<TextView>(R.id.statLabel).setText(label)
    }

    private fun setupListeners() {
        themeToggle.setOnClickListener { cycleTheme() }
        btnPause.setOnClickListener {
            if (CleanerSession.state == SessionState.PAUSED) CleanerSession.resume()
            else CleanerSession.pause()
        }
        findViewById<View>(R.id.btnStop).setOnClickListener { CleanerSession.stop() }
        findViewById<View>(R.id.resultDismiss).setOnClickListener { CleanerSession.dismissResult() }
        findViewById<View>(R.id.refresh).setOnClickListener { analyze(force = true) }
        findViewById<View>(R.id.selectAll).setOnClickListener { setAllSelected(true) }
        findViewById<View>(R.id.selectNone).setOnClickListener { setAllSelected(false) }
        findViewById<View>(R.id.linkWebsite).setOnClickListener {
            openUri(getString(R.string.footer_website_url))
        }
        findViewById<View>(R.id.linkTerms).setOnClickListener {
            showInfo(R.string.terms_title, R.string.terms_body)
        }
        findViewById<View>(R.id.linkPrivacy).setOnClickListener {
            showInfo(R.string.privacy_title, R.string.privacy_body)
        }
        restrictedLink.setOnClickListener { showRestrictedGuide() }
        btnClean.setOnClickListener { onPrimaryAction() }
        btnTeach.setOnClickListener { startTeaching() }
        findViewById<View>(R.id.optionsToggle).setOnClickListener {
            optionsExpanded = !optionsExpanded
            renderOptions()
        }
        showMore.setOnClickListener {
            showAllApps = !showAllApps
            renderApps()
        }
        // The header is fixed; give it a shadow once content scrolls under it.
        val headerElevation = 4 * resources.displayMetrics.density
        findViewById<View>(R.id.scroll).setOnScrollChangeListener { _, _, scrollY, _, _ ->
            appHeader.elevation = if (scrollY > 0) headerElevation else 0f
        }
        setupScheduleListeners()
        btnEditSteps.setOnClickListener {
            showStepsDialog(prefs.customStorageLabels, prefs.customClearLabels, prefs.customConfirmLabels)
        }
        btnResetSteps.setOnClickListener {
            prefs.customStorageLabels = ""
            prefs.customClearLabels = ""
            prefs.customConfirmLabels = ""
            renderSteps()
            renderOptions()
        }

        thresholdSeek.max = AppPrefs.THRESHOLD_STEPS_MB.size - 1
        thresholdSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                prefs.thresholdMb = AppPrefs.THRESHOLD_STEPS_MB[progress]
                renderThreshold()
                renderApps()
                renderOptions()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
        })
        systemSwitch.setOnCheckedChangeListener { _, checked ->
            prefs.includeSystemApps = checked
            renderApps()
            renderOptions()
        }
    }

    // Analysis ----------------------------------------------------------------------------

    /**
     * Rescans cache sizes. Returning to the app reuses a recent scan instead of rescanning;
     * [force] is used for Refresh, after a run, and when usage access was just granted.
     */
    private fun analyze(force: Boolean = false) {
        val fresh = SystemClock.elapsedRealtime() - lastAnalyzedAt < RESCAN_AFTER_MS
        if (!force && fresh && analyzedWithUsageAccess == usageAccessGranted && !analyzing) {
            renderApps()
            return
        }
        val context = applicationContext
        val generation = ++analysisGeneration
        val canScan = usageAccessGranted
        analyzing = canScan
        renderApps()

        executor.execute {
            val storage = CacheAnalyzer.deviceStorage(context)
            val apps = if (canScan) CacheAnalyzer.scan(context) else emptyList()
            runOnUiThread {
                if (isDestroyed || generation != analysisGeneration) return@runOnUiThread
                analyzing = false
                allApps = apps
                lastAnalyzedAt = SystemClock.elapsedRealtime()
                analyzedWithUsageAccess = canScan
                rowCache.keys.retainAll(apps.mapTo(HashSet()) { it.packageName })
                renderStorage(storage)
                renderApps()
            }
        }
    }

    private fun visibleApps(): List<AppCacheInfo> {
        val threshold = prefs.thresholdMb * 1024L * 1024L
        val includeSystem = prefs.includeSystemApps
        return allApps.filter { it.cacheBytes >= threshold && (includeSystem || !it.isSystem) }
    }

    private fun selectedApps(): List<AppCacheInfo> =
        visibleApps().filter { it.packageName !in excluded }

    private fun setAllSelected(selected: Boolean) {
        if (CleanerSession.isActive) return
        val packages = visibleApps().map { it.packageName }
        if (selected) excluded.removeAll(packages.toSet()) else excluded.addAll(packages)
        prefs.excludedPackages = excluded
        renderApps()
    }

    // Rendering ---------------------------------------------------------------------------

    private fun renderThemeToggle() {
        themeToggle.setText(
            when (prefs.themeMode) {
                AppPrefs.THEME_LIGHT -> R.string.theme_light
                AppPrefs.THEME_DARK -> R.string.theme_dark
                else -> R.string.theme_system
            }
        )
    }

    private fun renderTagline() {
        val total = prefs.totalFreedBytes
        tagline.text = if (total > 0) {
            getString(R.string.tagline_freed, size(total))
        } else {
            getString(R.string.tagline)
        }
    }

    private fun renderThreshold() {
        val steps = AppPrefs.THRESHOLD_STEPS_MB
        val mb = prefs.thresholdMb
        val index = steps.indices.minByOrNull { kotlin.math.abs(steps[it] - mb) } ?: 0
        thresholdSeek.progress = index
        thresholdValue.text = if (steps[index] == 0) {
            getString(R.string.any_size)
        } else {
            getString(R.string.mb_value, steps[index])
        }
    }

    private fun renderStorage(storage: DeviceStorage?) {
        if (storage == null || storage.totalBytes <= 0) {
            storageFree.setText(R.string.storage_unknown)
            storageTotal.text = ""
            storageBar.progress = 0
            return
        }
        storageFree.text = getString(R.string.storage_free, size(storage.freeBytes))
        storageTotal.text = getString(R.string.storage_total, size(storage.totalBytes))
        val used = storage.totalBytes - storage.freeBytes
        storageBar.progress = (used * 1000 / storage.totalBytes).toInt()
    }

    private fun renderSetup() {
        renderSetupRow(setupAccessibility, accessibilityEnabled)
        // Android 13+ greys out the switch for apps installed from a downloaded APK.
        restrictedLink.visibility =
            if (!accessibilityEnabled && Build.VERSION.SDK_INT >= 33) View.VISIBLE else View.GONE
        renderSetupRow(setupUsage, usageAccessGranted)
        renderSetupRow(setupBattery, batteryUnrestricted)
        val allDone = accessibilityEnabled && usageAccessGranted && batteryUnrestricted
        setupCard.visibility = if (allDone) View.GONE else View.VISIBLE
    }

    private fun renderSetupRow(row: View, granted: Boolean) {
        val color = getColor(if (granted) R.color.success else R.color.warning)
        row.findViewById<View>(R.id.setupDot).backgroundTintList = ColorStateList.valueOf(color)
        row.findViewById<Button>(R.id.setupButton).apply {
            setText(if (granted) R.string.setup_done else R.string.setup_enable)
            isEnabled = !granted
            alpha = if (granted) 0.6f else 1f
        }
    }

    private fun renderApps() {
        val visible = visibleApps()
        val shown = if (showAllApps) visible else visible.take(PAGE_SIZE)

        appList.removeAllViews()
        for (app in shown) {
            val row = rowCache.getOrPut(app.packageName) { createRow(app.packageName) }
            bindRow(row, app)
            appList.addView(row)
        }

        val hidden = visible.size - shown.size
        showMore.visibility = if (hidden > 0 || (showAllApps && visible.size > PAGE_SIZE)) View.VISIBLE else View.GONE
        showMore.text = if (hidden > 0) getString(R.string.show_more, hidden) else getString(R.string.show_less)

        val loadingFirstTime = analyzing && allApps.isEmpty()
        analyzingBar.visibility = if (analyzing) View.VISIBLE else View.GONE
        appsEmpty.visibility = if (!loadingFirstTime && visible.isEmpty()) View.VISIBLE else View.GONE
        appsEmpty.setText(if (usageAccessGranted) R.string.empty_no_apps else R.string.empty_no_access)
        appsTitle.text = if (visible.isEmpty()) {
            getString(R.string.apps_title)
        } else {
            getString(R.string.apps_title) + " (${visible.size})"
        }
        renderSummary()
    }

    private fun createRow(packageName: String): View {
        val row = LayoutInflater.from(this).inflate(R.layout.item_app, appList, false)
        val check = row.findViewById<CheckBox>(R.id.appCheck)
        row.setOnClickListener {
            if (CleanerSession.isActive) return@setOnClickListener
            if (!excluded.remove(packageName)) excluded.add(packageName)
            check.isChecked = packageName !in excluded
            prefs.excludedPackages = excluded
            renderSummary()
        }
        return row
    }

    private fun bindRow(row: View, app: AppCacheInfo) {
        val icon = row.findViewById<ImageView>(R.id.appIcon)
        if (icon.drawable !== app.icon) icon.setImageDrawable(app.icon)
        row.findViewById<TextView>(R.id.appLabel).text = app.label
        row.findViewById<TextView>(R.id.appDetail).text =
            if (app.isSystem) getString(R.string.system_app) else app.packageName
        row.findViewById<TextView>(R.id.appSize).text = size(app.cacheBytes)
        row.findViewById<CheckBox>(R.id.appCheck).isChecked = app.packageName !in excluded
        row.isEnabled = !CleanerSession.isActive
    }

    private fun renderOptions() {
        optionsContainer.visibility = if (optionsExpanded) View.VISIBLE else View.GONE
        optionsChevron.text = if (optionsExpanded) "▴" else "▾"

        val threshold = prefs.thresholdMb
        val parts = mutableListOf(
            if (threshold == 0) getString(R.string.any_size) else getString(R.string.options_min, threshold)
        )
        if (!prefs.includeSystemApps) parts.add(getString(R.string.options_no_system))
        parts.add(
            if (prefs.scheduleDays > 0) getString(R.string.options_schedule_on, scheduleLabel())
            else getString(R.string.options_schedule_off)
        )
        if (CleanProfile.hasCustomSteps(prefs)) parts.add(getString(R.string.options_custom_steps))
        optionsSummary.text = parts.joinToString(" · ")
    }

    private fun scheduleLabel(): String = getString(
        when (prefs.scheduleDays) {
            1 -> R.string.schedule_daily
            3 -> R.string.schedule_3days
            else -> R.string.schedule_weekly
        }
    )

    private fun renderSummary() {
        val visible = visibleApps()
        val selected = visible.filter { it.packageName !in excluded }
        val haveData = usageAccessGranted && !(analyzing && allApps.isEmpty())

        statCache.text = if (haveData) size(visible.sumOf { it.cacheBytes }) else getString(R.string.stat_dash)
        statCacheApps.text = if (haveData) appsCount(visible.size) else ""
        statSelected.text = if (haveData) size(selected.sumOf { it.cacheBytes }) else getString(R.string.stat_dash)
        statSelectedApps.text = if (haveData) appsCount(selected.size) else ""
        renderPrimaryButton(selected)
    }

    private fun renderPrimaryButton(selected: List<AppCacheInfo> = selectedApps()) {
        actionBar.visibility = if (CleanerSession.isActive) View.GONE else View.VISIBLE
        btnClean.isEnabled = true
        when {
            !accessibilityEnabled -> btnClean.setText(R.string.action_enable_accessibility)
            !usageAccessGranted -> btnClean.setText(R.string.action_grant_usage)
            analyzing && allApps.isEmpty() -> {
                btnClean.setText(R.string.action_analyzing)
                btnClean.isEnabled = false
            }
            selected.isEmpty() -> {
                btnClean.setText(R.string.action_select)
                btnClean.isEnabled = false
            }
            else -> btnClean.text = getString(
                R.string.action_clean,
                appsCount(selected.size),
                size(selected.sumOf { it.cacheBytes })
            )
        }
    }

    private fun renderSession() {
        val session = CleanerSession
        val state = session.state

        progressCard.visibility = if (session.isActive) View.VISIBLE else View.GONE
        if (session.isActive) {
            val total = session.targets.size
            progressTitle.setText(
                if (state == SessionState.PAUSED) R.string.progress_paused else R.string.progress_running
            )
            progressCount.text = getString(
                R.string.progress_count, (session.index + 1).coerceAtMost(total), total
            )
            progressApp.text = session.current?.label.orEmpty()
            progressBar.max = total.coerceAtLeast(1)
            progressBar.progress = session.index
            btnPause.setText(if (state == SessionState.PAUSED) R.string.resume else R.string.pause)
        }

        resultCard.visibility = if (session.hasResult) View.VISIBLE else View.GONE
        if (session.hasResult) {
            resultTitle.setText(
                if (state == SessionState.FINISHED) R.string.result_finished else R.string.result_stopped
            )
            val freed = session.freedBytes
            resultFreed.text = if (freed == null) {
                getString(R.string.result_measuring)
            } else {
                getString(R.string.result_freed, size(freed))
            }
            val counts = session.outcomes.values.groupingBy { it }.eachCount()
            setStat(R.id.resultCleared, counts[StepOutcome.CLEARED] ?: 0)
            setStat(R.id.resultEmpty, counts[StepOutcome.ALREADY_EMPTY] ?: 0)
            setStat(R.id.resultSkipped, counts[StepOutcome.SKIPPED] ?: 0)
        }

        btnTeach.isEnabled = !session.isActive
        btnEditSteps.isEnabled = !session.isActive
        filterCard.alpha = if (session.isActive) 0.5f else 1f
        thresholdSeek.isEnabled = !session.isActive
        systemSwitch.isEnabled = !session.isActive

        // Freed space was just measured: rescan so the list shows the new cache sizes.
        val measured = session.hasResult && session.freedBytes != null
        if (measured && !resultMeasured) analyze(force = true) else renderPrimaryButton()
        resultMeasured = measured
        renderTagline()
    }

    private fun setStat(id: Int, value: Int) {
        findViewById<View>(id).findViewById<TextView>(R.id.statValue).text = value.toString()
    }

    // Actions -----------------------------------------------------------------------------

    private fun onPrimaryAction() {
        when {
            !accessibilityEnabled -> openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            !usageAccessGranted -> openSettings(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            prefs.introShown -> startCleaning()
            else -> AlertDialog.Builder(this)
                .setTitle(R.string.intro_title)
                .setMessage(R.string.intro_message)
                .setPositiveButton(R.string.intro_start) { _, _ ->
                    prefs.introShown = true
                    startCleaning()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
    }

    private fun startCleaning() {
        val targets = selectedApps().map { CleanTarget(it.packageName, it.label, it.cacheBytes) }
        if (targets.isEmpty()) return
        CleanerSession.start(this, targets)
    }

    // Schedule -------------------------------------------------------------------------------

    private fun setupScheduleListeners() {
        scheduleSwitch.setOnCheckedChangeListener { _, checked ->
            val days = if (checked) 1 else 0
            if ((prefs.scheduleDays > 0) == checked) return@setOnCheckedChangeListener
            setScheduleDays(days)
        }
        for ((days, chip) in scheduleChips) chip.setOnClickListener { setScheduleDays(days) }
        scheduleCharging.setOnCheckedChangeListener { _, checked ->
            prefs.scheduleOnlyWhileCharging = checked
            renderSchedule()
        }
        findViewById<View>(R.id.scheduleTimeRow).setOnClickListener {
            val minute = prefs.scheduleMinuteOfDay
            TimePickerDialog(
                this,
                { _, hour, min ->
                    prefs.scheduleMinuteOfDay = hour * 60 + min
                    AutoCleanScheduler.reschedule(this)
                    renderSchedule()
                },
                minute / 60,
                minute % 60,
                DateFormat.is24HourFormat(this)
            ).show()
        }
    }

    private fun setScheduleDays(days: Int) {
        prefs.scheduleDays = days
        AutoCleanScheduler.reschedule(this)
        renderSchedule()
        renderOptions()
    }

    private fun renderSchedule() {
        val days = prefs.scheduleDays
        val enabled = days > 0
        if (scheduleSwitch.isChecked != enabled) scheduleSwitch.isChecked = enabled
        scheduleOptions.visibility = if (enabled) View.VISIBLE else View.GONE
        if (scheduleCharging.isChecked != prefs.scheduleOnlyWhileCharging) {
            scheduleCharging.isChecked = prefs.scheduleOnlyWhileCharging
        }

        for ((chipDays, chip) in scheduleChips) {
            val selected = chipDays == days
            chip.setBackgroundResource(if (selected) R.drawable.bg_pill else R.drawable.bg_chip)
            chip.setTextColor(getColor(if (selected) R.color.on_primary_container else R.color.text_secondary))
        }

        val minute = prefs.scheduleMinuteOfDay
        val time = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, minute / 60)
            set(Calendar.MINUTE, minute % 60)
        }
        scheduleTime.text = DateFormat.getTimeFormat(this).format(time.time)

        scheduleNext.text = when {
            !enabled -> ""
            prefs.autoRunDue && prefs.scheduleOnlyWhileCharging -> getString(R.string.schedule_due_charging)
            prefs.autoRunDue -> getString(R.string.schedule_due)
            prefs.nextAutoRunAt > 0 -> getString(
                R.string.schedule_next,
                DateUtils.formatDateTime(
                    this,
                    prefs.nextAutoRunAt,
                    DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or
                        DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL
                )
            )
            else -> ""
        }
    }

    // Cache steps ----------------------------------------------------------------------------

    private fun renderSteps() {
        if (CleanProfile.hasCustomSteps(prefs)) {
            stepsPath.text = listOf(
                getString(R.string.steps_app_info),
                prefs.customStorageLabels,
                prefs.customClearLabels,
                prefs.customConfirmLabels
            ).filter { it.isNotBlank() }.joinToString("  ›  ")
            stepsNote.setText(R.string.steps_custom_note)
            stepsNote.visibility = View.VISIBLE
            btnResetSteps.visibility = View.VISIBLE
        } else {
            stepsPath.setText(R.string.steps_auto)
            stepsNote.visibility = View.GONE
            btnResetSteps.visibility = View.GONE
        }
    }

    private fun startTeaching() {
        if (!accessibilityEnabled) {
            openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            return
        }
        // Teach on an app that actually has cache, so its Clear cache button is enabled.
        val sample = selectedApps().firstOrNull() ?: visibleApps().firstOrNull() ?: allApps.firstOrNull()
        val pkg = sample?.packageName ?: packageName
        val label = sample?.label ?: getString(R.string.app_name)

        AlertDialog.Builder(this)
            .setTitle(R.string.teach_intro_title)
            .setMessage(getString(R.string.teach_intro_message, label))
            .setPositiveButton(R.string.teach_open) { _, _ ->
                if (!TeachSession.start(this, pkg, label)) {
                    Toast.makeText(this, R.string.teach_failed, Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun onTaught(taps: List<String>) {
        val (storage, clear, confirm) = CleanProfile.guessFromTaps(taps)
        if (clear.isEmpty()) {
            Toast.makeText(this, R.string.teach_no_taps, Toast.LENGTH_LONG).show()
            return
        }
        showStepsDialog(storage, clear, confirm)
    }

    private fun showStepsDialog(storage: String, clear: String, confirm: String) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_steps, null)
        val fieldStorage = view.findViewById<EditText>(R.id.fieldStorage)
        val fieldClear = view.findViewById<EditText>(R.id.fieldClear)
        val fieldConfirm = view.findViewById<EditText>(R.id.fieldConfirm)
        val error = view.findViewById<TextView>(R.id.stepsError)
        fieldStorage.setText(storage)
        fieldClear.setText(clear)
        fieldConfirm.setText(confirm)

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.steps_dialog_title)
            .setView(view)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            // Validate before closing: blocked labels must never be saved.
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val s = fieldStorage.text.toString()
                val c = fieldClear.text.toString()
                val k = fieldConfirm.text.toString()
                val blocked = CleanProfile.firstBlocked(s, c, k)
                val message = when {
                    blocked != null -> getString(R.string.error_blocked, blocked)
                    CleanProfile.parse(c).isEmpty() -> getString(R.string.error_clear_required)
                    else -> null
                }
                if (message != null) {
                    error.text = message
                    error.visibility = View.VISIBLE
                    return@setOnClickListener
                }
                prefs.customStorageLabels = CleanProfile.parse(s).joinToString(", ")
                prefs.customClearLabels = CleanProfile.parse(c).joinToString(", ")
                prefs.customConfirmLabels = CleanProfile.parse(k).joinToString(", ")
                renderSteps()
                Toast.makeText(this, R.string.steps_saved, Toast.LENGTH_SHORT).show()
                renderOptions()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    // Helpers -----------------------------------------------------------------------------

    private fun isAccessibilityEnabled(): Boolean {
        val service = ComponentName(this, CacheCleanerService::class.java)
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == service }
    }

    private fun showRestrictedGuide() {
        AlertDialog.Builder(this)
            .setTitle(R.string.restricted_title)
            .setMessage(R.string.restricted_body)
            .setPositiveButton(R.string.restricted_app_info) { _, _ ->
                openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            }
            .setNeutralButton(R.string.restricted_accessibility) { _, _ ->
                openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            }
            .show()
    }

    private fun openSettings(action: String, data: Uri? = null) {
        try {
            startActivity(Intent(action, data))
        } catch (error: Exception) {
            Toast.makeText(
                this,
                getString(R.string.open_settings_failed, error.message.orEmpty()),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun requestBatteryExemption() {
        try {
            @Suppress("BatteryLife")
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    .setData(Uri.parse("package:$packageName"))
            )
        } catch (_: Exception) {
            openSettings(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        }
    }

    private fun openUri(uri: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)))
        } catch (_: Exception) {
            // No browser installed.
        }
    }

    private fun showInfo(title: Int, body: Int) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(body)
            .setPositiveButton(R.string.close, null)
            .show()
    }

    companion object {
        /** Rows shown before "Show more"; the biggest caches come first. */
        private const val PAGE_SIZE = 30
        private const val RESCAN_AFTER_MS = 60_000L
    }

    private fun size(bytes: Long): String = Formatter.formatShortFileSize(this, bytes)

    private fun appsCount(count: Int): String =
        resources.getQuantityString(R.plurals.apps_count, count, count)
}
