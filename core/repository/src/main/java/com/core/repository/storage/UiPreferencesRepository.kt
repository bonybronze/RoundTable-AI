package com.core.repository.storage

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * 持久化界面交互开关（如 Live2D 虚拟形象展示）。
 * 复用 [appPreferences] 单例 DataStore，避免同一文件被多处打开。
 */
class UiPreferencesRepository(private val context: Context) {

    suspend fun isLive2dEnabled(): Boolean =
        context.appPreferences.data
            .map { prefs -> prefs[KEY_LIVE2D_ENABLED] ?: true }
            .first()

    suspend fun setLive2dEnabled(enabled: Boolean) {
        context.appPreferences.edit { prefs ->
            prefs[KEY_LIVE2D_ENABLED] = enabled
        }
    }

    private companion object {
        val KEY_LIVE2D_ENABLED = booleanPreferencesKey("live2d_enabled")
    }
}
