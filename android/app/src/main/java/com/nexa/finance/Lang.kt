package com.nexa.finance

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * App language: English or Amharic (Settings → Appearance & language).
 * Screens call tr("English text"); in Amharic it returns the translation, or the English text if none exists yet.
 * Bank names, amounts and people's names are never translated.
 */
object Lang {
    var code by mutableStateOf("en")
    val isAmharic get() = code == "am"
    fun load(c: Context) { code = c.getSharedPreferences("privacy", Context.MODE_PRIVATE).getString("lang", "en") ?: "en" }
    fun set(c: Context, value: String) { code = value; c.getSharedPreferences("privacy", Context.MODE_PRIVATE).edit().putString("lang", value).apply() }
}

fun tr(en: String): String = if (Lang.code == "am") Amharic.words[en] ?: en else en
