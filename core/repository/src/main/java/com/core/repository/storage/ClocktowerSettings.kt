package com.core.repository.storage

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/**
 * 血染钟楼用户偏好设置（共用全 App 的 `appPreferences` DataStore）。
 */
class ClocktowerSettings(context: Context) {
    private val store = context.applicationContext.appPreferences

    /**
     * 是否把好友人设（身份/气质与性格说话风格）传入血染钟楼对局。
     *
     * 默认开；关闭后对局不传好友人设，AI 仅按角色技能与规则发言。
     */
    val personaOn: Flow<Boolean> = store.data
        .catch { emit(emptyPreferences()) }
        .map { it[PERSONA_ON] ?: true }

    suspend fun setPersonaOn(enabled: Boolean) {
        runCatching { store.edit { it[PERSONA_ON] = enabled } }
    }

    private companion object {
        val PERSONA_ON = booleanPreferencesKey("clocktower_persona_on")
    }
}
