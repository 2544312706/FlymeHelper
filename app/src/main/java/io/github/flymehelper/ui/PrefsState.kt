package io.github.flymehelper.ui

import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

class PrefsStore(
    private val prefs: SharedPreferences?,
    private val revisionProvider: () -> Int,
    private val bumpRevision: () -> Unit,
) {
    fun getBoolean(key: String, default: Boolean = false): Boolean {
        revisionProvider()
        return prefs?.getBoolean(key, default) ?: default
    }

    fun putBoolean(key: String, value: Boolean) {
        prefs?.edit()?.putBoolean(key, value)?.apply()
        bumpRevision()
    }

    fun getString(key: String, default: String = ""): String {
        revisionProvider()
        return prefs?.getString(key, default) ?: default
    }

    fun putString(key: String, value: String) {
        prefs?.edit()?.putString(key, value)?.apply()
        bumpRevision()
    }

    fun getStringSet(key: String): Set<String> {
        revisionProvider()
        return prefs?.getStringSet(key, emptySet())?.toSet() ?: emptySet()
    }

    fun putStringSet(key: String, value: Set<String>) {
        prefs?.edit()?.putStringSet(key, value.toSet())?.apply()
        bumpRevision()
    }

    fun raw(): SharedPreferences? = prefs
}

@Composable
fun rememberPrefsStore(prefs: SharedPreferences?): PrefsStore {
    var revision by remember(prefs) { mutableIntStateOf(0) }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            revision++
        }
        prefs?.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs?.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    return remember(prefs) {
        PrefsStore(
            prefs = prefs,
            revisionProvider = { revision },
            bumpRevision = { revision++ },
        )
    }
}
