package com.yeehawitsjake.commexport.data

import android.content.Context
import com.yeehawitsjake.commexport.model.ThemeMode

/** Thin SharedPreferences wrapper. All state is local; nothing leaves the device. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("commexport", Context.MODE_PRIVATE)

    var treeUri: String?
        get() = sp.getString(KEY_TREE_URI, null)
        set(value) = sp.edit().putString(KEY_TREE_URI, value).apply()

    var themeMode: ThemeMode
        get() = ThemeMode.entries.getOrElse(sp.getInt(KEY_THEME, 0)) { ThemeMode.SYSTEM }
        set(value) = sp.edit().putInt(KEY_THEME, value.ordinal).apply()

    var includeMedia: Boolean
        get() = sp.getBoolean(KEY_INCLUDE_MEDIA, true)
        set(value) = sp.edit().putBoolean(KEY_INCLUDE_MEDIA, value).apply()

    var includeVCard: Boolean
        get() = sp.getBoolean(KEY_INCLUDE_VCARD, true)
        set(value) = sp.edit().putBoolean(KEY_INCLUDE_VCARD, value).apply()

    var dynamicColor: Boolean
        get() = sp.getBoolean(KEY_DYNAMIC_COLOR, false)
        set(value) = sp.edit().putBoolean(KEY_DYNAMIC_COLOR, value).apply()

    companion object {
        private const val KEY_TREE_URI = "tree_uri"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_INCLUDE_MEDIA = "include_media"
        private const val KEY_INCLUDE_VCARD = "include_vcard"
        private const val KEY_DYNAMIC_COLOR = "dynamic_color"
    }
}
