package com.majidev.androidcachecleaner

/** Labels the service taps on this phone, custom ones first. */
data class StepLabels(
    val storage: List<String>,
    val clear: List<String>,
    val confirm: List<String>
)

/**
 * Which on-screen labels lead to "Clear cache", and which are never safe to tap.
 * Built-in labels cover common Android skins and languages; users can add their own
 * (typed in or taught) for phones that use different wording.
 */
object CleanProfile {

    /** App info entry that opens the page with the Clear cache button. */
    val DEFAULT_STORAGE = listOf(
        "Storage and cache", "Storage & cache", "Storage", "Storage usage", "Storage & memory",
        "App storage", "Storage space",
        "Almacenamiento", "Almacenamiento y caché", "Uso de almacenamiento",
        "Armazenamento", "Armazenamento e cache", "Uso do armazenamento",
        "Stockage", "Espace de stockage et cache", "Stockage et cache",
        "Speicher", "Speicher und Cache", "Speichernutzung",
        "Penyimpanan", "Penyimpanan & cache", "Penggunaan penyimpanan",
        "Memoria", "Spazio di archiviazione", "Archiviazione e cache",
        "Хранилище", "Хранилище и кеш", "Память",
        "Depolama", "Depolama alanı ve önbellek",
        "存储", "存储空间", "存储和缓存", "儲存空間",
        "التخزين", "संग्रहण", "स्टोरेज"
    )

    /** The button itself. Must clear cache only. */
    val DEFAULT_CLEAR = listOf(
        "Clear cache", "Clear cached data", "Clear app cache", "Delete cache", "Clean cache",
        "Borrar caché", "Limpiar caché", "Borrar memoria caché",
        "Limpar cache", "Limpar cache do app",
        "Vider le cache", "Effacer le cache",
        "Cache leeren", "Cache löschen",
        "Hapus cache", "Bersihkan cache",
        "Svuota cache", "Cancella cache",
        "Очистить кеш", "Очистить кэш",
        "Önbelleği temizle",
        "清除缓存", "清除快取",
        "مسح ذاكرة التخزين المؤقت", "कैश साफ़ करें"
    )

    /** Confirmation buttons; only tapped in a window that talks about cache and not data. */
    val DEFAULT_CONFIRM = listOf(
        "OK", "Clear", "Delete", "Confirm", "Yes", "Clean",
        "Aceptar", "Borrar", "Eliminar", "Limpar", "Effacer", "Vider", "Löschen",
        "Hapus", "Очистить", "Temizle", "确定", "清除", "删除"
    )

    /** Never tap a control whose label contains any of these. Checked on every tap. */
    private val BLOCKED = listOf(
        "clear data", "clear all data", "clear storage", "clear user data", "delete data",
        "delete all data", "erase data", "manage space", "manage storage", "uninstall",
        "force stop", "disable", "reset", "app data", "user data",
        "borrar datos", "eliminar datos", "limpiar datos", "liberar espacio",
        "limpar dados", "limpar armazenamento", "apagar dados",
        "effacer les données", "vider le stockage",
        "daten löschen", "speicher leeren", "speicherinhalt löschen",
        "hapus data", "hapus penyimpanan",
        "cancella dati", "cancella spazio",
        "очистить данные", "стереть данные", "очистить хранилище",
        "verileri temizle", "depolamayı temizle",
        "清除数据", "清除全部数据", "清除所有数据", "清除存储", "清除儲存空間",
        "مسح البيانات", "डेटा साफ़"
    )

    /** Text that means a dialog is about deleting app data, not cache. */
    private val DATA_DIALOG_WORDS = BLOCKED + listOf(
        "permanently", "accounts", "databases", "all files", "all of this app",
        "all this app", "datos de la aplicación", "dados do app", "données de l'application"
    )

    private val CACHE_WORDS = listOf("cache", "caché", "кеш", "кэш", "缓存", "快取", "önbellek", "कैश")

    /** Taps that are navigation, not a step. Ignored while teaching. */
    private val NAVIGATION_TAPS = listOf(
        "navigate up", "back", "more options", "search", "close", "home", "recent apps"
    )

    fun isBlocked(text: String): Boolean {
        val lower = text.lowercase()
        return BLOCKED.any { lower.contains(it) }
    }

    fun mentionsCache(text: String): Boolean {
        val lower = text.lowercase()
        return CACHE_WORDS.any { lower.contains(it) }
    }

    /** True if a window's combined text looks like a cache-only confirmation. */
    fun isSafeCacheDialog(windowText: String): Boolean {
        val lower = windowText.lowercase()
        return mentionsCache(lower) && DATA_DIALOG_WORDS.none { lower.contains(it) }
    }

    fun isNavigationTap(text: String): Boolean =
        text.trim().lowercase() in NAVIGATION_TAPS

    /** Splits a field such as "Storage, Storage and cache" into labels. */
    fun parse(text: String): List<String> =
        text.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    fun labels(prefs: AppPrefs): StepLabels = StepLabels(
        storage = (parse(prefs.customStorageLabels) + DEFAULT_STORAGE).distinctBy { it.lowercase() },
        clear = (parse(prefs.customClearLabels) + DEFAULT_CLEAR).distinctBy { it.lowercase() },
        confirm = (parse(prefs.customConfirmLabels) + DEFAULT_CONFIRM).distinctBy { it.lowercase() }
    )

    fun hasCustomSteps(prefs: AppPrefs): Boolean =
        prefs.customStorageLabels.isNotBlank() ||
            prefs.customClearLabels.isNotBlank() ||
            prefs.customConfirmLabels.isNotBlank()

    /** Returns the first label that is unsafe to tap, or null if all are fine. */
    fun firstBlocked(vararg fields: String): String? =
        fields.flatMap { parse(it) }.firstOrNull { isBlocked(it) }

    /**
     * Turns the taps recorded while teaching into (storage, clear, confirm) fields.
     * The Clear cache tap is the last one that mentions cache; the one before it opened
     * the page, and the one after it confirmed. The user reviews the guess before saving.
     */
    fun guessFromTaps(taps: List<String>): Triple<String, String, String> {
        val steps = taps.map { it.trim() }.filter { it.isNotEmpty() && !isNavigationTap(it) }
        if (steps.isEmpty()) return Triple("", "", "")

        var clearIndex = steps.indexOfLast { mentionsCache(it) && !isBlocked(it) }
        if (clearIndex < 0) {
            val lastLooksLikeConfirm = steps.size >= 2 &&
                DEFAULT_CONFIRM.any { it.equals(steps.last(), ignoreCase = true) }
            clearIndex = if (lastLooksLikeConfirm) steps.size - 2 else steps.size - 1
        }
        return Triple(
            steps.getOrNull(clearIndex - 1).orEmpty(),
            steps[clearIndex],
            steps.getOrNull(clearIndex + 1).orEmpty()
        )
    }
}
