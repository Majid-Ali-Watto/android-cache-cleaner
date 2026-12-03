package com.majidev.mycachecleaner

import android.app.Activity
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.util.Linkify
import android.text.InputFilter
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.Spinner
import android.content.res.Configuration
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.os.Process
import android.os.UserHandle
import android.os.storage.StorageManager
import android.app.usage.StorageStatsManager

class MainActivity : Activity() {

    private var appPackages = mutableListOf<String>()
    private var currentIndex = 0
    private lateinit var statusView: TextView
    private lateinit var btnClean: Button
    private lateinit var btnStop: Button
    private lateinit var btnPause: Button
    private lateinit var cacheThresholdInput: EditText
    private var statusText = "Ready"
    private var isScanning = false
    private var isPaused = false
    private lateinit var prefs: SharedPreferences

    private fun isDarkTheme(): Boolean {
        val mode = prefs.getString("theme_mode", "system")
        return when (mode) {
            "dark" -> true
            "light" -> false
            else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = getSharedPreferences("my_cache_cleaner", MODE_PRIVATE)
        val mode = prefs.getString("theme_mode", "system")
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        setTheme(when (mode) {
            "dark" -> android.R.style.Theme_Material_NoActionBar
            "light" -> android.R.style.Theme_Material_Light_NoActionBar
            else -> if (night) android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar
        })
        super.onCreate(savedInstanceState)
        CacheCleanerService.isCleaning = false
        CacheCleanerService.onStepDone = null

        if (savedInstanceState != null) {
            statusText = savedInstanceState.getString("status_text", "Ready")
            currentIndex = savedInstanceState.getInt("current_index", 0)
            appPackages = savedInstanceState.getStringArrayList("app_packages")?.toMutableList()
                ?: mutableListOf()
        }

        val dark = isDarkTheme()
        val backgroundColor = if (dark) 0xFF111827.toInt() else 0xFFF5F7FB.toInt()
        val primaryText = if (dark) 0xFFF9FAFB.toInt() else 0xFF172033.toInt()
        val secondaryText = if (dark) 0xFFCBD5E1.toInt() else 0xFF64748B.toInt()

        window.statusBarColor = backgroundColor
        window.navigationBarColor = backgroundColor
        window.decorView.systemUiVisibility = if (dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(10))
        }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher_foreground)
            layoutParams = LinearLayout.LayoutParams(dp(72), dp(72))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val headerText = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, 0, 0)
            addView(TextView(this@MainActivity).apply {
                text = "My Cache Cleaner"
                textSize = 21f
                setTextColor(primaryText)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            addView(TextView(this@MainActivity).apply {
                text = "Free storage safely"
                textSize = 13f
                setTextColor(secondaryText)
            })
        }
        header.addView(logo)
        header.addView(headerText)

        statusView = TextView(this).apply {
            text = statusText
            textSize = 15f
            setTextColor(primaryText)
            setPadding(0, dp(12), 0, dp(16))
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(4), dp(20), dp(24))
            setBackgroundColor(backgroundColor)
            addView(header)
            addView(statusView)
        }

        val themeLabel = TextView(this).apply {
            text = "Appearance"
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 20, 0, 8)
        }
        val themeSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("System theme", "Light theme", "Dark theme"))
            val selected = prefs.getString("theme_mode", "system")
            setSelection(when (selected) { "light" -> 1; "dark" -> 2; else -> 0 })
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>, view: android.view.View?, position: Int, id: Long) {
                    val mode = when (position) { 1 -> "light"; 2 -> "dark"; else -> "system" }
                    if (prefs.getString("theme_mode", "system") != mode) {
                        prefs.edit().putString("theme_mode", mode).apply()
                        recreate()
                    }
                }
                override fun onNothingSelected(parent: AdapterView<*>) {}
            }
        }
        layout.addView(themeLabel)
        layout.addView(themeSpinner)

        cacheThresholdInput = EditText(this).apply {
            hint = "Minimum cache size in MB (maximum 500)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            filters = arrayOf(
                InputFilter.LengthFilter(3),
                android.text.InputFilter { source, start, end, dest, dstart, dend ->
                    val newValue = dest.toString().substring(0, dstart) + source + dest.toString().substring(dend)
                    if (newValue.isEmpty()) source else {
                        val number = newValue.toIntOrNull()
                        if (number != null && number in 0..500) null else ""
                    }
                }
            )
            setText("20")
        }

        val usagePermission = Button(this).apply {
            text = "Enable Usage Access"
            setOnClickListener {
                try {
                    startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                } catch (error: Exception) {
                    statusView.text = "Could not open Usage Access settings: ${error.message}"
                }
            }
        }

        val btnPermission = Button(this).apply {
            text = "1. Enable Accessibility Service"
            setOnClickListener {
                try {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                } catch (error: Exception) {
                    statusView.text = "Could not open accessibility settings: ${error.message}"
                }
            }
        }

        val permissionHelp = TextView(this).apply {
            text = "Turn on My Cache Cleaner under Accessibility > Downloaded apps. This permission is required to open app storage pages."
            textSize = 13f
            setPadding(0, 12, 0, 36)
        }

        btnClean = Button(this).apply {
            text = "2. Start Cleaning Cache"
            isEnabled = false
            setOnClickListener {
                try {
                    statusText = "Scanning apps…"
                    statusView.text = statusText
                    isScanning = true
                    isPaused = false
                    btnPause.isEnabled = true
                    btnPause.text = "Pause"
                    btnStop.isEnabled = true
                    startCleaning()
                } catch (error: Throwable) {
                    statusView.text = "Cleaner failed: ${error.javaClass.simpleName}"
                    Toast.makeText(this@MainActivity, "Cleaner failed", Toast.LENGTH_LONG).show()
                }
            }
        }

        btnPause = Button(this).apply {
            text = "Pause"
            isEnabled = false
            setOnClickListener {
                if (isPaused) {
                    isPaused = false
                    CacheCleanerService.isCleaning = true
                    text = "Pause"
                    statusText = "Scanning resumed"
                    statusView.text = statusText
                    openNextAppSettings()
                } else {
                    isPaused = true
                    CacheCleanerService.isCleaning = false
                    text = "Resume"
                    statusText = "Paused by user"
                    statusView.text = statusText
                }
            }
        }

        btnStop = Button(this).apply {
            text = "Stop"
            isEnabled = false
            setOnClickListener { stopScanning() }
        }

        val cleanHelp = TextView(this).apply {
            text = "Available only after accessibility is enabled. The app will scan installed apps and open each app's Storage page automatically."
            textSize = 13f
            setPadding(0, 12, 0, 20)
        }

        layout.addView(cacheThresholdInput)
        layout.addView(usagePermission)
        layout.addView(btnPermission)
        layout.addView(permissionHelp)
        layout.addView(btnClean.apply { isEnabled = false })
        layout.addView(btnPause)
        layout.addView(btnStop)
        layout.addView(cleanHelp)

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 60, 0, 20)

            addView(TextView(this@MainActivity).apply {
                text = "Developer"
                textSize = 14f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            addView(TextView(this@MainActivity).apply {
                text = "Majid Ali · Full Stack Developer · Islamabad, Pakistan"
                textSize = 13f
                setPadding(0, 8, 0, 4)
            })
            addView(TextView(this@MainActivity).apply {
                text = "https://majidev.netlify.app"
                textSize = 13f
                setPadding(0, 4, 0, 16)
                Linkify.addLinks(this, Linkify.WEB_URLS)
            })

            addView(Button(this@MainActivity).apply {
                text = "Terms of Use"
                setOnClickListener { openPolicyPage("Terms of Use") }
            })
            addView(Button(this@MainActivity).apply {
                text = "Privacy Policy"
                setOnClickListener { openPolicyPage("Privacy Policy") }
            })
        }
        layout.addView(footer)

        setContentView(ScrollView(this).apply { addView(layout) })
    }

    override fun onResume() {
        super.onResume()
        val service = ComponentName(this, CacheCleanerService::class.java)
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        val enabled = enabledServices
            .split(':')
            .any { ComponentName.unflattenFromString(it)?.equals(service) == true }

        if (::btnClean.isInitialized) {
            btnClean.isEnabled = enabled
            btnClean.text = if (enabled) {
                "2. Start Cleaning Cache"
            } else {
                "2. Enable Accessibility First"
            }
        }

        if (enabled && statusText == "Ready") {
            statusText = "Accessibility enabled — ready"
            statusView.text = statusText
        }
    }

    private fun hasUsageAccess(): Boolean {
        val appOps = getSystemService(AppOpsManager::class.java)
        val mode = appOps?.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun stopScanning() {
        isScanning = false
        isPaused = false
        CacheCleanerService.isCleaning = false
        CacheCleanerService.onStepDone = null
        btnPause.isEnabled = false
        btnPause.text = "Pause"
        btnStop.isEnabled = false
        statusText = "Stopped by user"
        statusView.text = statusText
        Toast.makeText(this, statusText, Toast.LENGTH_SHORT).show()
    }

    private fun startCleaning() {
        val packages = try {
            packageManager.getInstalledApplications(0)
        } catch (error: Throwable) {
            Toast.makeText(this, "Cannot list apps: ${error.javaClass.simpleName}", Toast.LENGTH_LONG).show()
            emptyList<ApplicationInfo>()
        }

        if (!hasUsageAccess()) {
            statusText = "Enable Usage Access to filter apps by cache size"
            statusView.text = statusText
            Toast.makeText(this, statusText, Toast.LENGTH_LONG).show()
            return
        }

        val thresholdMb = cacheThresholdInput.text.toString().toLongOrNull()?.coerceIn(0L, 500L) ?: 20L
        val thresholdBytes = thresholdMb * 1024L * 1024L
        val storageStats = getSystemService(StorageStatsManager::class.java)
            ?: return

        appPackages = packages
            .filter { it.packageName != packageName }
            .filter { app ->
                try {
                    val stats = storageStats.queryStatsForPackage(
                        StorageManager.UUID_DEFAULT,
                        app.packageName,
                        UserHandle.getUserHandleForUid(app.uid)
                    )
                    stats.cacheBytes >= thresholdBytes
                } catch (_: Throwable) {
                    false
                }
            }
            .map { it.packageName }
            .distinct()
            .toMutableList()

        if (appPackages.isEmpty()) {
            statusText = "No app has cache above ${cacheThresholdInput.text} MB"
            statusView.text = statusText
            Toast.makeText(this, statusText, Toast.LENGTH_LONG).show()
            return
        }

        statusText = "Found ${appPackages.size} apps with cache above ${cacheThresholdInput.text} MB"
        statusView.text = statusText

        currentIndex = 0
        CacheCleanerService.isCleaning = true
        CacheCleanerService.onStepDone = {
            runOnUiThread {
                if (!isScanning || isPaused) return@runOnUiThread
                currentIndex++
                openNextAppSettings()
            }
        }

        openNextAppSettings()
    }

    private fun openNextAppSettings() {
        if (currentIndex >= appPackages.size) {
            CacheCleanerService.isCleaning = false
            CacheCleanerService.onStepDone = null
            statusText = "Scan complete: ${appPackages.size} apps checked"
            statusView.text = statusText
            Toast.makeText(this, statusText, Toast.LENGTH_LONG).show()
            startActivity(Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            })
            return
        }

        val pkg = appPackages[currentIndex]
        statusText = "Scanning ${currentIndex + 1} of ${appPackages.size}: $pkg"
        statusView.text = statusText
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$pkg")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
    }

    private fun openPolicyPage(title: String) {
        val message = if (title == "Privacy Policy") {
            "My Cache Cleaner does not collect, sell, or upload personal data. Cache statistics are read locally from this device. Accessibility actions are used only to navigate Android app-storage screens after you start a scan."
        } else {
            "By using My Cache Cleaner, you authorize it to operate Android settings through Accessibility. You remain responsible for using the app on your device. Cache and data-clearing behavior depends on the app and Android/Vivo interface."
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("Close", null)
            .show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("status_text", statusText)
        outState.putInt("current_index", currentIndex)
        outState.putStringArrayList("app_packages", ArrayList(appPackages))
    }
}
