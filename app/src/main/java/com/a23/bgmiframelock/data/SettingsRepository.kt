package com.a23.bgmiframelock.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "a23_bgmi_framelock")

class SettingsRepository private constructor(private val appContext: Context) {
    private object Keys {
        val DOWNSCALE_RATIO = floatPreferencesKey("downscale_ratio")
        val HUD_LOCKED = booleanPreferencesKey("hud_locked")
        val FROZEN_PACKAGES = stringSetPreferencesKey("frozen_packages")
        val COMPLETED_GUIDE_STEPS = stringSetPreferencesKey("completed_guide_steps")
    }

    val settingsFlow: Flow<UserSettings> = appContext.dataStore.data.map { p ->
        UserSettings(
            downscaleRatio = (p[Keys.DOWNSCALE_RATIO] ?: BgmiPreset.HARDCORE_COMBAT_60.ratio).coerceIn(0.50f, 0.90f),
            hudLocked = p[Keys.HUD_LOCKED] ?: false,
            frozenPackages = p[Keys.FROZEN_PACKAGES] ?: emptySet(),
            completedGuideSteps = p[Keys.COMPLETED_GUIDE_STEPS] ?: emptySet()
        )
    }

    suspend fun setDownscaleRatio(ratio: Float) { appContext.dataStore.edit { it[Keys.DOWNSCALE_RATIO] = ratio.coerceIn(0.50f, 0.90f) } }
    suspend fun setHudLocked(locked: Boolean) { appContext.dataStore.edit { it[Keys.HUD_LOCKED] = locked } }
    suspend fun toggleFrozenPackage(pkg: String) {
        appContext.dataStore.edit { p ->
            val s = p[Keys.FROZEN_PACKAGES]?.toMutableSet() ?: mutableSetOf()
            if (!s.add(pkg)) s.remove(pkg)
            p[Keys.FROZEN_PACKAGES] = s
        }
    }
    suspend fun toggleGuideStep(id: String) {
        appContext.dataStore.edit { p ->
            val s = p[Keys.COMPLETED_GUIDE_STEPS]?.toMutableSet() ?: mutableSetOf()
            if (!s.add(id)) s.remove(id)
            p[Keys.COMPLETED_GUIDE_STEPS] = s
        }
    }

    companion object {
        @Volatile private var instance: SettingsRepository? = null
        fun getInstance(context: Context): SettingsRepository =
            instance ?: synchronized(this) { instance ?: SettingsRepository(context.applicationContext).also { instance = it } }
    }
}
