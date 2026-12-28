package com.example.demo.media;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Shared preference keys for camera / audio output selection.
 * Stored in the same "quickmeets_settings" file used by SettingsActivity.
 */
public final class MediaPrefs {
    public static final String PREFS_NAME = "quickmeets_settings";

    // Legacy keys (kept so older installs keep working)
    public static final String KEY_CAMERA_LEGACY = "pref_camera"; // "front" | "back"
    public static final String KEY_AUDIO_LEGACY = "pref_audio";   // "speaker" | "earpiece" | "bluetooth"

    // Real device keys
    public static final String KEY_CAMERA_ID = "pref_camera_id";
    public static final String KEY_AUDIO_ID = "pref_audio_device_id";
    public static final String KEY_AUDIO_NAME = "pref_audio_device_name";
    public static final String KEY_AUDIO_TYPE = "pref_audio_device_type";

    private MediaPrefs() {
    }

    public static SharedPreferences get(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
}
