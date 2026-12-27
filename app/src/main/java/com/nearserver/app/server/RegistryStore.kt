package com.nearserver.app.server

import android.content.Context

/**
 * Persists the set of shared files (token → path) to SharedPreferences so that
 * shares survive the app process being killed. Tokens are kept stable, so links that
 * clients already have keep working after a restart.
 */
object RegistryStore {

    private const val PREFS = "nearserver_registry"
    private const val KEY = "shared"
    private const val KEY_PIN = "pin"
    private const val KEY_APPROVAL = "require_approval"
    private const val KEY_BLOCKED = "blocked"
    private const val SEP = "\u0001" // unlikely to appear in a file path

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun loadPin(context: Context): String? = prefs(context).getString(KEY_PIN, null)

    fun savePin(context: Context, pin: String?) {
        val editor = prefs(context).edit()
        if (pin.isNullOrBlank()) editor.remove(KEY_PIN) else editor.putString(KEY_PIN, pin)
        editor.apply()
    }

    fun loadRequireApproval(context: Context): Boolean =
        prefs(context).getBoolean(KEY_APPROVAL, false)

    fun saveRequireApproval(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_APPROVAL, enabled).apply()
    }

    fun loadBlocked(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_BLOCKED, emptySet()) ?: emptySet()

    fun saveBlocked(context: Context, hosts: Set<String>) {
        prefs(context).edit().putStringSet(KEY_BLOCKED, hosts).apply()
    }

    // ---- Receiving files ("Przyjmuj pliki") -------------------------------------

    private const val KEY_UP_ENABLED = "upload_enabled"
    private const val KEY_UP_FOLDER = "upload_folder"
    private const val KEY_UP_LIMIT_ON = "upload_limit_enabled"
    private const val KEY_UP_LIMIT_VALUE = "upload_limit_value"
    private const val KEY_UP_LIMIT_UNIT = "upload_limit_unit"
    private const val KEY_UP_USAGE = "upload_usage"

    /**
     * Load upload settings. The folder is stored only when the owner picked one; an
     * empty value — or one of [legacyDefaults] (older default paths) — means
     * [defaultFolder], so changing the default reaches existing installs too.
     */
    fun loadUploadSettings(
        context: Context,
        defaultFolder: String,
        legacyDefaults: Set<String> = emptySet(),
    ): UploadSettings {
        val p = prefs(context)
        val d = UploadSettings()
        return UploadSettings(
            enabled = p.getBoolean(KEY_UP_ENABLED, d.enabled),
            folder = p.getString(KEY_UP_FOLDER, null)
                ?.takeIf { it.isNotBlank() && it !in legacyDefaults } ?: defaultFolder,
            limitEnabled = p.getBoolean(KEY_UP_LIMIT_ON, d.limitEnabled),
            limitValue = p.getString(KEY_UP_LIMIT_VALUE, null)?.toDoubleOrNull() ?: d.limitValue,
            limitUnit = p.getString(KEY_UP_LIMIT_UNIT, null)
                ?.let { u -> SizeUnit.entries.firstOrNull { it.name == u } } ?: d.limitUnit,
        )
    }

    fun saveUploadSettings(context: Context, s: UploadSettings, defaultFolder: String) {
        prefs(context).edit()
            .putBoolean(KEY_UP_ENABLED, s.enabled)
            .putString(KEY_UP_FOLDER, if (s.folder == defaultFolder) "" else s.folder)
            .putBoolean(KEY_UP_LIMIT_ON, s.limitEnabled)
            .putString(KEY_UP_LIMIT_VALUE, s.limitValue.toString())
            .putString(KEY_UP_LIMIT_UNIT, s.limitUnit.name)
            .apply()
    }

    fun loadUploadUsage(context: Context): List<UploadUsage> =
        (prefs(context).getStringSet(KEY_UP_USAGE, emptySet()) ?: emptySet()).mapNotNull { entry ->
            val parts = entry.split(SEP)
            if (parts.size < 4) return@mapNotNull null
            val bytes = parts[1].toLongOrNull() ?: return@mapNotNull null
            UploadUsage(parts[0], parts[3], bytes, parts[2].toIntOrNull() ?: 0)
        }

    fun saveUploadUsage(context: Context, items: List<UploadUsage>) {
        val set = items.map { listOf(it.host, it.bytes, it.files, it.nick.replace(SEP, " ")).joinToString(SEP) }.toSet()
        prefs(context).edit().putStringSet(KEY_UP_USAGE, set).apply()
    }

    fun load(context: Context): Map<String, String> {
        val set = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY, emptySet()) ?: emptySet()
        return set.mapNotNull { entry ->
            val i = entry.indexOf(SEP)
            if (i <= 0) null else entry.substring(0, i) to entry.substring(i + 1)
        }.toMap()
    }

    fun save(context: Context, snapshot: Map<String, String>) {
        val set = snapshot.entries.map { "${it.key}$SEP${it.value}" }.toSet()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY, set)
            .apply()
    }
}
