package com.vessage.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateOf
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

class AppSettings(context: Context) {
    private val p: SharedPreferences = context.applicationContext.getSharedPreferences("vessage", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    var theme by string("theme", "system")
    var activeModel by string("model.active", "")
    var serverPort by int("server.port", 8080)
    var serverExpose by bool("server.expose", false)
    var apiKey by string("server.key", "")
    var modelsDir by string("models.dir", "")
    var unloadIdle by int("unload.idle", 10)
    var unloadBackground by bool("unload.background", false)

    var profiles: Map<String, Profile> by pref(
        { p.getString("model.profiles", null)?.let { runCatching { json.decodeFromString<Map<String, Profile>>(it) }.getOrNull() }.orEmpty() },
        { putString("model.profiles", json.encodeToString(it)) },
    )
    var activeRemote by string("remote.active", "")
    var remotes: List<RemoteModel> by pref(
        { p.getString("remote.models", null)?.let { runCatching { json.decodeFromString<List<RemoteModel>>(it) }.getOrNull() }.orEmpty() },
        { putString("remote.models", json.encodeToString(it)) },
    )

    private fun string(key: String, default: String) = pref({ p.getString(key, default) ?: default }, { putString(key, it) })
    private fun int(key: String, default: Int) = pref({ p.getInt(key, default) }, { putInt(key, it) })
    private fun bool(key: String, default: Boolean) = pref({ p.getBoolean(key, default) }, { putBoolean(key, it) })

    private fun <T> pref(read: () -> T, write: SharedPreferences.Editor.(T) -> Unit) = object : ReadWriteProperty<Any?, T> {
        private val state = mutableStateOf(read())
        override fun getValue(thisRef: Any?, property: KProperty<*>): T = state.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            state.value = value
            p.edit().apply { write(value) }.apply()
        }
    }
}
