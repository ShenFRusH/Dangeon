package com.example.data

import android.content.Context
import com.example.game.QualityMode
import com.example.model.DevTuningConfig
import com.squareup.moshi.Moshi

class DevTuningRepository(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val adapter = Moshi.Builder().build().adapter(DevTuningConfig::class.java)

    fun load(): DevTuningConfig {
        val raw = prefs.getString(KEY_CONFIG, null) ?: return DevTuningConfig.DEFAULT
        return try {
            adapter.fromJson(raw)?.sanitized() ?: DevTuningConfig.DEFAULT
        } catch (_: Exception) {
            DevTuningConfig.DEFAULT
        }
    }

    fun save(config: DevTuningConfig) {
        val json = adapter.toJson(config.sanitized())
        prefs.edit().putString(KEY_CONFIG, json).apply()
    }

    fun loadDebugLevel1Enabled(): Boolean = prefs.getBoolean(KEY_DEBUG_LEVEL1, false)

    fun saveDebugLevel1Enabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DEBUG_LEVEL1, enabled).apply()
    }

    fun loadQualityMode(): QualityMode =
        QualityMode.fromStorageKey(prefs.getString(KEY_QUALITY_MODE, QualityMode.MAX.storageKey))

    fun saveQualityMode(mode: QualityMode) {
        prefs.edit().putString(KEY_QUALITY_MODE, mode.storageKey).apply()
    }

    companion object {
        private const val PREFS_NAME = "iron_vow_dev_tuning"
        private const val KEY_CONFIG = "config_json_v6"
        private const val KEY_DEBUG_LEVEL1 = "debug_level1_enabled"
        private const val KEY_QUALITY_MODE = "quality_mode"
    }
}
