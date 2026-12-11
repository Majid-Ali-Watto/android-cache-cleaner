package com.majidev.androidcachecleaner

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.UserHandle
import android.os.storage.StorageManager
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

data class AppCacheInfo(
    val packageName: String,
    val label: String,
    val cacheBytes: Long,
    val isSystem: Boolean,
    val icon: Drawable?
)

data class DeviceStorage(val freeBytes: Long, val totalBytes: Long)

/**
 * Reads cache sizes through StorageStatsManager so only apps worth cleaning are opened.
 * Every function except [hasUsageAccess] does I/O and must run off the main thread.
 */
object CacheAnalyzer {

    /** Label and icon per installed APK; loading icons is the slowest part of a scan. */
    private class AppMeta(val sourceDir: String?, val label: String, val icon: Drawable?)

    private val metaCache = ConcurrentHashMap<String, AppMeta>()
    private const val SCAN_THREADS = 4

    fun hasUsageAccess(context: Context): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
        @Suppress("DEPRECATION")
        val mode = appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Apps with a non-empty cache, largest first. Excludes this app. */
    fun scan(context: Context): List<AppCacheInfo> {
        val pm = context.packageManager
        val stats = context.getSystemService(StorageStatsManager::class.java) ?: return emptyList()
        val apps = try {
            pm.getInstalledApplications(0)
        } catch (_: RuntimeException) {
            return emptyList()
        }.filter { it.packageName != context.packageName }

        // Each size query is a separate system call; run a few at once.
        val pool = Executors.newFixedThreadPool(SCAN_THREADS)
        val sizes = try {
            pool.invokeAll(apps.map { info -> Callable { info to cacheBytes(stats, info) } })
                .mapNotNull { runCatching { it.get() }.getOrNull() }
        } finally {
            pool.shutdown()
        }

        val result = sizes
            .filter { (_, bytes) -> bytes != null && bytes > 0L }
            .map { (info, bytes) ->
                val meta = meta(pm, info)
                AppCacheInfo(
                    packageName = info.packageName,
                    label = meta.label,
                    cacheBytes = bytes ?: 0L,
                    isSystem = info.flags and ApplicationInfo.FLAG_SYSTEM != 0,
                    icon = meta.icon
                )
            }
            .distinctBy { it.packageName }
            .sortedByDescending { it.cacheBytes }

        // Forget uninstalled apps.
        val installed = apps.mapTo(HashSet()) { it.packageName }
        metaCache.keys.retainAll(installed)
        return result
    }

    private fun meta(pm: android.content.pm.PackageManager, info: ApplicationInfo): AppMeta {
        metaCache[info.packageName]?.takeIf { it.sourceDir == info.sourceDir }?.let { return it }
        val meta = AppMeta(
            sourceDir = info.sourceDir,
            label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(info.packageName),
            icon = runCatching { pm.getApplicationIcon(info) }.getOrNull()
        )
        metaCache[info.packageName] = meta
        return meta
    }

    /** Current cache size for each package that can still be measured. */
    fun cacheSizes(context: Context, packages: Collection<String>): Map<String, Long> {
        val pm = context.packageManager
        val stats = context.getSystemService(StorageStatsManager::class.java) ?: return emptyMap()
        val result = HashMap<String, Long>()
        for (pkg in packages) {
            val info = try {
                pm.getApplicationInfo(pkg, 0)
            } catch (_: Exception) {
                continue
            }
            cacheBytes(stats, info)?.let { result[pkg] = it }
        }
        return result
    }

    fun deviceStorage(context: Context): DeviceStorage? {
        val stats = context.getSystemService(StorageStatsManager::class.java)
        if (stats != null) {
            try {
                return DeviceStorage(
                    stats.getFreeBytes(StorageManager.UUID_DEFAULT),
                    stats.getTotalBytes(StorageManager.UUID_DEFAULT)
                )
            } catch (_: Exception) {
                // Fall back to StatFs below.
            }
        }
        return try {
            val statFs = StatFs(Environment.getDataDirectory().path)
            DeviceStorage(statFs.availableBytes, statFs.totalBytes)
        } catch (_: Exception) {
            null
        }
    }

    private fun cacheBytes(stats: StorageStatsManager, info: ApplicationInfo): Long? = try {
        stats.queryStatsForPackage(
            StorageManager.UUID_DEFAULT,
            info.packageName,
            UserHandle.getUserHandleForUid(info.uid)
        ).cacheBytes
    } catch (_: Exception) {
        null
    }
}
