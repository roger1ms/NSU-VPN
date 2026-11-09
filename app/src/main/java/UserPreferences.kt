package com.example.nsu_vpn

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_prefs")

private val KEY_SELECTED_DEVICE = stringPreferencesKey("selected_device")
private val KEY_LOGGED_IN = booleanPreferencesKey("logged_in")

class UserPreferences(private val context: Context) {

    // Имя/IP выбранного устройства.
    val selectedDevice: Flow<String> = context.dataStore.data
        .map { prefs -> prefs[KEY_SELECTED_DEVICE] ?: "" }

    // Флаг авторизации.
    val isLoggedIn: Flow<Boolean> = context.dataStore.data
        .map { prefs -> prefs[KEY_LOGGED_IN] ?: true }

    suspend fun saveSelectedDevice(deviceName: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SELECTED_DEVICE] = deviceName
        }
    }

    suspend fun setLoggedIn(value: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_LOGGED_IN] = value
        }
    }
}
