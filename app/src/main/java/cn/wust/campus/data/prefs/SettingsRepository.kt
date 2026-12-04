package cn.wust.campus.data.prefs

import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.util.UUID

private val Context.settingsDataStore by preferencesDataStore(name = "wust_settings")

class SettingsRepository(private val context: Context) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val settingsKey = stringPreferencesKey("app_settings_json")
    private val localUxSeedKey = stringPreferencesKey("local_ux_seed")
    private val bootMirrorPrefs = context.getSharedPreferences("wust_boot_settings_mirror", Context.MODE_PRIVATE)

    private fun defaultForDevice(): AppSettings = AppSettings(
        liveNotify = LiveNotifyConfig(oemProfile = detectOemLiveProfile(Build.MANUFACTURER))
    )

    private fun normalize(settings: AppSettings): AppSettings = settings.copy(
        campusCards = sanitizeCampusCards(settings.campusCards),
        enabledLearningPlatforms = cn.wust.campus.platforms.PlatformCatalog.sanitizeEnabledLearningPlatforms(
            settings.enabledLearningPlatforms
        )
    )

    fun readBootMirrorOrDefault(): AppSettings {
        val raw = bootMirrorPrefs.getString("app_settings_json", null) ?: return defaultForDevice()
        return runCatching { json.decodeFromString(AppSettings.serializer(), raw) }
            .map(::normalize)
            .getOrElse { defaultForDevice() }
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        val raw = prefs[settingsKey] ?: return@map defaultForDevice()
        val decoded = runCatching { json.decodeFromString(AppSettings.serializer(), raw) }
            .getOrElse { defaultForDevice() }
        val normalized = normalize(decoded)
        bootMirrorPrefs.edit().putString("app_settings_json", json.encodeToString(AppSettings.serializer(), normalized)).apply()
        normalized
    }

    suspend fun getSettings(): AppSettings = settingsFlow.first()

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.settingsDataStore.edit { prefs ->
            val current = prefs[settingsKey]?.let { raw ->
                runCatching { json.decodeFromString(AppSettings.serializer(), raw) }.getOrNull()
            }?.let(::normalize) ?: defaultForDevice()
            val updated = normalize(transform(current))
            val encoded = json.encodeToString(AppSettings.serializer(), updated)
            prefs[settingsKey] = encoded
            bootMirrorPrefs.edit().putString("app_settings_json", encoded).apply()
        }
    }

    /**
     * 获取或生成仅存于本机的匿名随机种子，用于派生按天/按月轮换的单向哈希。
     * 该键与 AppSettings 及本地备份完全隔离，绝不写入备份文件或上传明文。
     */
    suspend fun getOrCreateLocalTelemetrySeed(): String {
        var resolved = ""
        context.settingsDataStore.edit { prefs ->
            val existing = prefs[localUxSeedKey]?.trim().orEmpty()
            resolved = existing.ifEmpty {
                UUID.randomUUID().toString().also { prefs[localUxSeedKey] = it }
            }
        }
        return resolved
    }

    /** 关闭用户体验改进计划时立即清除本地随机种子。 */
    suspend fun resetLocalTelemetrySeed() {
        context.settingsDataStore.edit { prefs ->
            prefs.remove(localUxSeedKey)
        }
    }
}
