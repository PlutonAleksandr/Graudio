package com.audiobook.player.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.audiobook.player.domain.model.DEFAULT_FORWARD_STEP_MS
import com.audiobook.player.domain.model.DEFAULT_PLAYBACK_SPEED
import com.audiobook.player.domain.model.DEFAULT_REWIND_STEP_MS
import com.audiobook.player.domain.model.DEFAULT_SMART_REWIND_AMOUNT_MS
import com.audiobook.player.domain.model.DEFAULT_SMART_REWIND_THRESHOLD_MS
import com.audiobook.player.domain.model.MAX_PLAYBACK_SPEED
import com.audiobook.player.domain.model.MIN_PLAYBACK_SPEED
import com.audiobook.player.domain.model.ThemeMode
import com.audiobook.player.domain.model.UserSettings
import com.audiobook.player.domain.repository.SettingsRepository
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class SettingsRepositoryImpl(
    private val dataStore: DataStore<Preferences>,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : SettingsRepository {

    override fun observeSettings(): Flow<UserSettings> =
        dataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }
            .map(::mapPreferences)
            .distinctUntilChanged()
            .flowOn(ioDispatcher)

    override suspend fun getSettings(): UserSettings = observeSettings().first()

    override suspend fun updateSettings(settings: UserSettings) = withContext(ioDispatcher) {
        dataStore.edit { prefs ->
            prefs[Keys.DEFAULT_PLAYBACK_SPEED] = clampSpeed(settings.defaultPlaybackSpeed)
            prefs[Keys.REWIND_STEP_MS] = settings.rewindStepMs.coerceAtLeast(MIN_SEEK_STEP_MS)
            prefs[Keys.FORWARD_STEP_MS] = settings.forwardStepMs.coerceAtLeast(MIN_SEEK_STEP_MS)
            prefs[Keys.SMART_REWIND_ENABLED] = settings.smartRewindEnabled
            prefs[Keys.SMART_REWIND_THRESHOLD_MS] = settings.smartRewindThresholdMs.coerceAtLeast(0L)
            prefs[Keys.SMART_REWIND_AMOUNT_MS] = settings.smartRewindAmountMs.coerceAtLeast(0L)
            prefs[Keys.THEME_MODE] = settings.themeMode.name
        }
        Unit
    }

    override suspend fun setDefaultPlaybackSpeed(speed: Float) = withContext(ioDispatcher) {
        dataStore.edit { prefs ->
            prefs[Keys.DEFAULT_PLAYBACK_SPEED] = clampSpeed(speed)
        }
        Unit
    }

    override suspend fun setRewindStepMs(stepMs: Long) = withContext(ioDispatcher) {
        dataStore.edit { prefs ->
            prefs[Keys.REWIND_STEP_MS] = stepMs.coerceAtLeast(MIN_SEEK_STEP_MS)
        }
        Unit
    }

    override suspend fun setForwardStepMs(stepMs: Long) = withContext(ioDispatcher) {
        dataStore.edit { prefs ->
            prefs[Keys.FORWARD_STEP_MS] = stepMs.coerceAtLeast(MIN_SEEK_STEP_MS)
        }
        Unit
    }

    override suspend fun setSmartRewindEnabled(enabled: Boolean) = withContext(ioDispatcher) {
        dataStore.edit { prefs ->
            prefs[Keys.SMART_REWIND_ENABLED] = enabled
        }
        Unit
    }

    override suspend fun setSmartRewindThresholdMs(thresholdMs: Long) =
        withContext(ioDispatcher) {
            dataStore.edit { prefs ->
                prefs[Keys.SMART_REWIND_THRESHOLD_MS] = thresholdMs.coerceAtLeast(0L)
            }
            Unit
        }

    override suspend fun setSmartRewindAmountMs(amountMs: Long) = withContext(ioDispatcher) {
        dataStore.edit { prefs ->
            prefs[Keys.SMART_REWIND_AMOUNT_MS] = amountMs.coerceAtLeast(0L)
        }
        Unit
    }

    override suspend fun setThemeMode(themeMode: ThemeMode) = withContext(ioDispatcher) {
        dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = themeMode.name
        }
        Unit
    }

    private fun mapPreferences(prefs: Preferences): UserSettings {
        val rawSpeed = prefs[Keys.DEFAULT_PLAYBACK_SPEED] ?: DEFAULT_PLAYBACK_SPEED
        val rawTheme = prefs[Keys.THEME_MODE]
        return UserSettings(
            defaultPlaybackSpeed = clampSpeed(rawSpeed),
            rewindStepMs = (prefs[Keys.REWIND_STEP_MS] ?: DEFAULT_REWIND_STEP_MS)
                .coerceAtLeast(MIN_SEEK_STEP_MS),
            forwardStepMs = (prefs[Keys.FORWARD_STEP_MS] ?: DEFAULT_FORWARD_STEP_MS)
                .coerceAtLeast(MIN_SEEK_STEP_MS),
            smartRewindEnabled = prefs[Keys.SMART_REWIND_ENABLED] ?: true,
            smartRewindThresholdMs = (
                prefs[Keys.SMART_REWIND_THRESHOLD_MS] ?: DEFAULT_SMART_REWIND_THRESHOLD_MS
                ).coerceAtLeast(0L),
            smartRewindAmountMs = (
                prefs[Keys.SMART_REWIND_AMOUNT_MS] ?: DEFAULT_SMART_REWIND_AMOUNT_MS
                ).coerceAtLeast(0L),
            themeMode = ThemeMode.entries.firstOrNull { it.name == rawTheme } ?: ThemeMode.SYSTEM,
        )
    }

    private fun clampSpeed(speed: Float): Float = if (speed.isFinite()) {
        speed.coerceIn(MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED)
    } else {
        DEFAULT_PLAYBACK_SPEED
    }

    private object Keys {
        val DEFAULT_PLAYBACK_SPEED = floatPreferencesKey("default_playback_speed")
        val REWIND_STEP_MS = longPreferencesKey("rewind_step_ms")
        val FORWARD_STEP_MS = longPreferencesKey("forward_step_ms")
        val SMART_REWIND_ENABLED = booleanPreferencesKey("smart_rewind_enabled")
        val SMART_REWIND_THRESHOLD_MS = longPreferencesKey("smart_rewind_threshold_ms")
        val SMART_REWIND_AMOUNT_MS = longPreferencesKey("smart_rewind_amount_ms")
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }

    companion object {
        const val DATA_STORE_NAME = "audiobook_settings"
        private const val MIN_SEEK_STEP_MS = 1_000L

        fun createDataStore(context: Context): DataStore<Preferences> {
            val appContext = context.applicationContext
            return PreferenceDataStoreFactory.create(
                produceFile = { appContext.preferencesDataStoreFile(DATA_STORE_NAME) },
            )
        }
    }
}
