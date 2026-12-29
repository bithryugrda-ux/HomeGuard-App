package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.homeGuardDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "homeguard_settings"
)

/**
 * Offline-first preferences repository backed by Jetpack DataStore.
 * Stores zero personal data and works completely without internet.
 */
class SettingsRepository(private val context: Context) {

    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val MOTION_TRIGGER_ENABLED = booleanPreferencesKey("motion_trigger_enabled")
        val MOTION_SENSITIVITY = stringPreferencesKey("motion_sensitivity")
        val RECORD_AUDIO_ENABLED = booleanPreferencesKey("record_audio_enabled")
        val USE_FRONT_CAMERA = booleanPreferencesKey("use_front_camera")
        val LOOP_THRESHOLD_MB = intPreferencesKey("loop_threshold_mb")
        val CONTINUOUS_SEGMENT_MINUTES = intPreferencesKey("continuous_segment_minutes")
    }

    val settingsFlow: Flow<AppSettings> = context.homeGuardDataStore.data.map { prefs ->
        val sensitivityName = prefs[Keys.MOTION_SENSITIVITY] ?: MotionSensitivity.MEDIUM.name
        val sensitivity = runCatching { MotionSensitivity.valueOf(sensitivityName) }
            .getOrDefault(MotionSensitivity.MEDIUM)

        AppSettings(
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            motionTriggerEnabled = prefs[Keys.MOTION_TRIGGER_ENABLED] ?: true,
            motionSensitivity = sensitivity,
            recordAudioEnabled = prefs[Keys.RECORD_AUDIO_ENABLED] ?: false,
            useFrontCamera = prefs[Keys.USE_FRONT_CAMERA] ?: false,
            loopThresholdMb = prefs[Keys.LOOP_THRESHOLD_MB] ?: 500,
            continuousSegmentMinutes = (prefs[Keys.CONTINUOUS_SEGMENT_MINUTES] ?: 3).coerceIn(1, 10)
        )
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.homeGuardDataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setMotionTriggerEnabled(enabled: Boolean) {
        context.homeGuardDataStore.edit { it[Keys.MOTION_TRIGGER_ENABLED] = enabled }
    }

    suspend fun setMotionSensitivity(sensitivity: MotionSensitivity) {
        context.homeGuardDataStore.edit { it[Keys.MOTION_SENSITIVITY] = sensitivity.name }
    }

    suspend fun setRecordAudioEnabled(enabled: Boolean) {
        context.homeGuardDataStore.edit { it[Keys.RECORD_AUDIO_ENABLED] = enabled }
    }

    suspend fun setUseFrontCamera(useFront: Boolean) {
        context.homeGuardDataStore.edit { it[Keys.USE_FRONT_CAMERA] = useFront }
    }

    suspend fun setContinuousSegmentMinutes(minutes: Int) {
        context.homeGuardDataStore.edit { it[Keys.CONTINUOUS_SEGMENT_MINUTES] = minutes.coerceIn(1, 10) }
    }
}
