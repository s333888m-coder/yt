package com.ytprolite.app.data

import android.content.Context
import android.content.SharedPreferences

data class AdBlockConfig(
    val method1Network: Boolean = true,
    val method2Css: Boolean = true,
    val method3AutoSkip: Boolean = true,
    val method4JsonPatch: Boolean = true,
    val method5PopupKiller: Boolean = true,
    val backgroundPlay: Boolean = true
)

data class TrackedChannel(
    val name: String,
    val channelId: String
)

class PrefsManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("ytprolite_prefs", Context.MODE_PRIVATE)

    fun getAdBlockConfig(): AdBlockConfig = AdBlockConfig(
        method1Network = prefs.getBoolean("m1_network", true),
        method2Css = prefs.getBoolean("m2_css", true),
        method3AutoSkip = prefs.getBoolean("m3_autoskip", true),
        method4JsonPatch = prefs.getBoolean("m4_json", true),
        method5PopupKiller = prefs.getBoolean("m5_popup", true),
        backgroundPlay = prefs.getBoolean("bg_play", true)
    )

    fun saveAdBlockConfig(cfg: AdBlockConfig) {
        prefs.edit()
            .putBoolean("m1_network", cfg.method1Network)
            .putBoolean("m2_css", cfg.method2Css)
            .putBoolean("m3_autoskip", cfg.method3AutoSkip)
            .putBoolean("m4_json", cfg.method4JsonPatch)
            .putBoolean("m5_popup", cfg.method5PopupKiller)
            .putBoolean("bg_play", cfg.backgroundPlay)
            .apply()
    }

    var activeProfileIndex: Int
        get() = prefs.getInt("active_profile", 0).coerceIn(0, 4)
        set(value) = prefs.edit().putInt("active_profile", value.coerceIn(0, 4)).apply()

    fun getProfileName(index: Int): String {
        return prefs.getString("profile_name_$index", "P${index + 1}") ?: "P${index + 1}"
    }

    fun setProfileName(index: Int, name: String) {
        prefs.edit().putString("profile_name_$index", name.trim().ifEmpty { "P${index + 1}" }).apply()
    }

    var monitorEnabled: Boolean
        get() = prefs.getBoolean("monitor_enabled", true)
        set(value) = prefs.edit().putBoolean("monitor_enabled", value).apply()

    var beepSoundEnabled: Boolean
        get() = prefs.getBoolean("beep_sound", true)
        set(value) = prefs.edit().putBoolean("beep_sound", value).apply()

    var voiceAnnounceEnabled: Boolean
        get() = prefs.getBoolean("voice_announce", false)
        set(value) = prefs.edit().putBoolean("voice_announce", value).apply()

    fun getTrackedChannels(): List<TrackedChannel> {
        val raw = prefs.getStringSet("tracked_channels", emptySet()) ?: emptySet()
        return raw.mapNotNull { entry ->
            val parts = entry.split("|")
            if (parts.size == 2 && parts[1].isNotBlank()) {
                TrackedChannel(parts[0].trim(), parts[1].trim())
            } else null
        }.sortedBy { it.name }
    }

    fun addTrackedChannel(name: String, channelId: String) {
        val current = (prefs.getStringSet("tracked_channels", emptySet()) ?: emptySet()).toMutableSet()
        current.add("${name.trim()}|${channelId.trim()}")
        prefs.edit().putStringSet("tracked_channels", current).apply()
    }

    fun getLastVideoId(channelId: String): String? = prefs.getString("last_vid_$channelId", null)
    fun setLastVideoId(channelId: String, videoId: String) {
        prefs.edit().putString("last_vid_$channelId", videoId).apply()
    }

    fun wasChannelLive(channelId: String): Boolean = prefs.getBoolean("was_live_$channelId", false)
    fun setChannelLive(channelId: String, live: Boolean) {
        prefs.edit().putBoolean("was_live_$channelId", live).apply()
    }
}
