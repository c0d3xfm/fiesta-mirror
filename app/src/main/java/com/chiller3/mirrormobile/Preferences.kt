/*
 * SPDX-FileCopyrightText: 2023-2024 Andrew Gunnerson
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.chiller3.mirrormobile

import android.content.Context
import android.content.SharedPreferences.OnSharedPreferenceChangeListener
import androidx.core.content.edit
import androidx.preference.PreferenceManager

enum class MirrorScaleMode {
    FIT,
    FILL,
    STRETCH;

    fun next(): MirrorScaleMode = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromPreference(value: String?): MirrorScaleMode =
            entries.firstOrNull { it.name == value } ?: FIT
    }
}

enum class CaptureTargetMode {
    USER_CHOICE,
    FULL_SCREEN;

    fun next(): CaptureTargetMode = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromPreference(value: String?): CaptureTargetMode =
            entries.firstOrNull { it.name == value } ?: USER_CHOICE
    }
}

enum class MirrorPerformanceMode(val frameRate: Float) {
    BALANCED(30f),
    SMOOTH(60f);

    fun next(): MirrorPerformanceMode = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromPreference(value: String?): MirrorPerformanceMode =
            entries.firstOrNull { it.name == value } ?: BALANCED
    }
}

class Preferences(context: Context) {
    companion object {
        // Keep in the same order as the helper functions below.
        const val PREF_DEBUG_MODE = "debug_mode"
        const val PREF_MIRROR_SCALE_MODE = "mirror_scale_mode"
        const val PREF_MIRROR_PERFORMANCE_MODE = "mirror_performance_mode"
        private const val PREF_AUTO_START = "auto_start"
        private const val PREF_CAPTURE_TARGET_MODE = "capture_target_mode"
        private const val PREF_WAKE_LOCK = "wake_lock"
    }

    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)

    fun registerListener(listener: OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterListener(listener: OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    var isDebugMode: Boolean
        get() = prefs.getBoolean(PREF_DEBUG_MODE, false)
        set(enabled) = prefs.edit { putBoolean(PREF_DEBUG_MODE, enabled) }

    var autoStart: Boolean
        get() = prefs.getBoolean(PREF_AUTO_START, true)
        set(enabled) = prefs.edit { putBoolean(PREF_AUTO_START, enabled) }

    var wakeLock: Boolean
        get() = prefs.getBoolean(PREF_WAKE_LOCK, true)
        set(enabled) = prefs.edit { putBoolean(PREF_WAKE_LOCK, enabled) }

    var mirrorScaleMode: MirrorScaleMode
        get() = MirrorScaleMode.fromPreference(
            prefs.getString(PREF_MIRROR_SCALE_MODE, MirrorScaleMode.FIT.name),
        )
        set(mode) = prefs.edit { putString(PREF_MIRROR_SCALE_MODE, mode.name) }

    var captureTargetMode: CaptureTargetMode
        get() = CaptureTargetMode.fromPreference(
            prefs.getString(PREF_CAPTURE_TARGET_MODE, CaptureTargetMode.USER_CHOICE.name),
        )
        set(mode) = prefs.edit { putString(PREF_CAPTURE_TARGET_MODE, mode.name) }

    var mirrorPerformanceMode: MirrorPerformanceMode
        get() = MirrorPerformanceMode.fromPreference(
            prefs.getString(
                PREF_MIRROR_PERFORMANCE_MODE,
                MirrorPerformanceMode.BALANCED.name,
            ),
        )
        set(mode) = prefs.edit { putString(PREF_MIRROR_PERFORMANCE_MODE, mode.name) }
}
