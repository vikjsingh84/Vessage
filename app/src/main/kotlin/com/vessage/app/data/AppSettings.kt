package com.vessage.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class AppSettings(context: Context) {
    private val p: SharedPreferences = context.applicationContext.getSharedPreferences("vessage", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun theme(): String = p.getString("theme", "system") ?: "system"
    fun setTheme(value: String) = p.edit().putString("theme", value).apply()

    fun profiles(): Map<String, Profile> =
        p.getString("model.profiles", null)?.let { runCatching { json.decodeFromString<Map<String, Profile>>(it) }.getOrNull() }.orEmpty()

    fun setProfiles(value: Map<String, Profile>) = p.edit().putString("model.profiles", json.encodeToString(value)).apply()

    fun activeModel(): String = p.getString("model.active", "") ?: ""
    fun setActiveModel(path: String) = p.edit().putString("model.active", path).apply()

    fun serverPort(): Int = p.getInt("server.port", 8080)
    fun setServerPort(value: Int) = p.edit().putInt("server.port", value).apply()

    fun serverExpose(): Boolean = p.getBoolean("server.expose", false)
    fun setServerExpose(value: Boolean) = p.edit().putBoolean("server.expose", value).apply()

    fun apiKey(): String = p.getString("server.key", "") ?: ""
    fun setApiKey(value: String) = p.edit().putString("server.key", value).apply()

    fun modelsDir(): String = p.getString("models.dir", "") ?: ""
    fun setModelsDir(value: String) = p.edit().putString("models.dir", value).apply()

    fun unloadIdle(): Int = p.getInt("unload.idle", 10)
    fun setUnloadIdle(minutes: Int) = p.edit().putInt("unload.idle", minutes).apply()

    fun unloadBackground(): Boolean = p.getBoolean("unload.background", false)
    fun setUnloadBackground(value: Boolean) = p.edit().putBoolean("unload.background", value).apply()
}
