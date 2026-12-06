package com.core.repository.storage

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** 一局狼人杀的本地预写草稿（白天公开发言与夜间狼聊分桶保存）。 */
data class WerewolfDrafts(
    val day: String = "",
    val night: String = "",
)

/**
 * 狼人杀的少量用户设置。
 *
 * 只有自动朗读开关一项，但没放进 AIProviderSettings——那个类负责「模型服务凭证」，
 * 朗读是界面偏好，跟 Key 毫无关系。全 App 仍共用同一个 DataStore 文件，
 * 所以不会多出一个实例，也不会踩「同名文件多个 DataStore」的坑。
 */
class WerewolfSettings(context: Context) {
    private val store = context.applicationContext.appPreferences

    val autoSpeak: Flow<Boolean> = store.data
        .catch { emit(emptyPreferences()) }
        .map { it[AUTO_SPEAK] ?: true }

    suspend fun setAutoSpeak(enabled: Boolean) {
        runCatching { store.edit { it[AUTO_SPEAK] = enabled } }
    }

    /**
     * 要不要在对局里把 AI 的思考过程显示出来。
     *
     * 默认关：参与局看到别人的思考等于读心，那会把「猜谁在想什么」变成主要玩法。
     * 观战和对局结束不受这个开关限制——那两个视角本来就能看复盘。
     */
    val showThinking: Flow<Boolean> = store.data
        .catch { emit(emptyPreferences()) }
        .map { it[SHOW_THINKING] ?: false }

    suspend fun setShowThinking(enabled: Boolean) {
        runCatching { store.edit { it[SHOW_THINKING] = enabled } }
    }

    /**
     * 提示词风格：存枚举名字符串（"GUIDED"/"FREE"），不存布尔。
     *
     * 这个模块不能依赖 feature:werewolf，所以这里只做字符串搬运，
     * 解析成枚举在 ViewModel 里做。用名字而不是 true/false，是将来加第三档不用改 key。
     * 默认 GUIDED——老用户和已有存档的行为完全不变。
     */
    val promptStyle: Flow<String> = store.data
        .catch { emit(emptyPreferences()) }
        .map { it[PROMPT_STYLE] ?: "FREE" }

    suspend fun setPromptStyle(name: String) {
        runCatching { store.edit { it[PROMPT_STYLE] = name } }
    }

    /**
     * 要不要给每个 AI 注入「牌手风格画像」（决策气质 + 读人习惯）。
     *
     * 默认开：这是让 AI 显得会博弈的主要手段。关掉就退回纯陪伴人设的行为，
     * 给想自己用自定义提示词完全接管的人留个出口。
     */
    val playerStyleOn: Flow<Boolean> = store.data
        .catch { emit(emptyPreferences()) }
        .map { it[PLAYER_STYLE_ON] ?: true }

    suspend fun setPlayerStyleOn(enabled: Boolean) {
        runCatching { store.edit { it[PLAYER_STYLE_ON] = enabled } }
    }

    /**
     * 是否把好友人设（性格与说话风格）传入狼人杀对局。
     *
     * 默认开；关闭后对局不传好友人设，AI 仅按游戏角色与规则发言。
     */
    val personaOn: Flow<Boolean> = store.data
        .catch { emit(emptyPreferences()) }
        .map { it[PERSONA_ON] ?: true }

    suspend fun setPersonaOn(enabled: Boolean) {
        runCatching { store.edit { it[PERSONA_ON] = enabled } }
    }

    /**
     * 狼人杀「裁判 / GM」小模型配置（厂商展示名 + 模型名）。
     *
     * 两者都为空串表示「不使用（纯本地规则抽取台账）」；
     * 配置后，每当白天有公开发言结束，异步由该小模型增量抽取台账结构化事实。
     */
    val gmBrand: Flow<String> = store.data
        .catch { emit(emptyPreferences()) }
        .map { it[GM_BRAND].orEmpty() }

    val gmModel: Flow<String> = store.data
        .catch { emit(emptyPreferences()) }
        .map { it[GM_MODEL].orEmpty() }

    suspend fun setGmModel(brand: String, model: String) {
        runCatching {
            store.edit { prefs ->
                prefs[GM_BRAND] = brand.trim()
                prefs[GM_MODEL] = model.trim()
            }
        }
    }

    /** 读出指定对局已保存的草稿；无记录或异常时返回空草稿。 */
    suspend fun drafts(gameId: String): WerewolfDrafts {
        if (gameId.isBlank()) return WerewolfDrafts()
        return runCatching {
            val prefs = store.data.first()
            WerewolfDrafts(
                day = prefs[dayDraftKey(gameId)].orEmpty(),
                night = prefs[nightDraftKey(gameId)].orEmpty(),
            )
        }.onFailure {
            if (it is kotlinx.coroutines.CancellationException) throw it
        }.getOrDefault(WerewolfDrafts())
    }

    /** 实时写入单个时段草稿（白天或夜间狼聊），避免覆盖尚未加载完的另一时段桶。 */
    suspend fun setDraft(gameId: String, night: Boolean, text: String) {
        if (gameId.isBlank()) return
        val key = if (night) nightDraftKey(gameId) else dayDraftKey(gameId)
        runCatching {
            store.edit { prefs ->
                if (text.isEmpty()) prefs.remove(key) else prefs[key] = text
            }
        }
    }

    /** 实时写入指定对局的白天与夜间草稿；空串条目顺手删键，避免 DataStore 堆积空项。 */
    suspend fun setDrafts(gameId: String, drafts: WerewolfDrafts) {
        if (gameId.isBlank()) return
        val dayKey = dayDraftKey(gameId)
        val nightKey = nightDraftKey(gameId)
        runCatching {
            store.edit { prefs ->
                if (drafts.day.isEmpty()) prefs.remove(dayKey) else prefs[dayKey] = drafts.day
                if (drafts.night.isEmpty()) prefs.remove(nightKey) else prefs[nightKey] = drafts.night
            }
        }
    }

    /** 删除指定对局的草稿（对局结束或被删除时调用）。 */
    suspend fun clearDrafts(gameId: String) {
        if (gameId.isBlank()) return
        runCatching {
            store.edit { prefs ->
                prefs.remove(dayDraftKey(gameId))
                prefs.remove(nightDraftKey(gameId))
            }
        }
    }

    /** 清理不在活跃对局列表里的残余草稿键。 */
    suspend fun pruneDrafts(keepIds: Set<String>) {
        runCatching {
            store.edit { prefs ->
                val stale = prefs.asMap().keys.filter { key ->
                    val name = key.name
                    val gameId = when {
                        name.startsWith(DRAFT_DAY_PREFIX) -> name.removePrefix(DRAFT_DAY_PREFIX)
                        name.startsWith(DRAFT_NIGHT_PREFIX) -> name.removePrefix(DRAFT_NIGHT_PREFIX)
                        else -> null
                    }
                    gameId != null && gameId !in keepIds
                }
                stale.forEach { prefs.remove(it) }
            }
        }
    }

    private companion object {
        const val DRAFT_DAY_PREFIX = "werewolf_draft_day_"
        const val DRAFT_NIGHT_PREFIX = "werewolf_draft_night_"

        val AUTO_SPEAK = booleanPreferencesKey("werewolf_auto_speak")
        val SHOW_THINKING = booleanPreferencesKey("werewolf_show_thinking")
        val PROMPT_STYLE = stringPreferencesKey("werewolf_prompt_style")
        val PLAYER_STYLE_ON = booleanPreferencesKey("werewolf_player_style_on")
        val PERSONA_ON = booleanPreferencesKey("werewolf_persona_on")
        val GM_BRAND = stringPreferencesKey("werewolf_gm_brand")
        val GM_MODEL = stringPreferencesKey("werewolf_gm_model")

        fun dayDraftKey(gameId: String): Preferences.Key<String> =
            stringPreferencesKey(DRAFT_DAY_PREFIX + gameId)

        fun nightDraftKey(gameId: String): Preferences.Key<String> =
            stringPreferencesKey(DRAFT_NIGHT_PREFIX + gameId)
    }
}
