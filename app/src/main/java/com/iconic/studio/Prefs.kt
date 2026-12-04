package com.iconic.studio

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("iconic", Context.MODE_PRIVATE)

    var apiKey: String
        get() = sp.getString("apiKey", "") ?: ""
        set(v) = sp.edit().putString("apiKey", v.trim()).apply()
    var model: String
        get() = sp.getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL
        set(v) = sp.edit().putString("model", v.trim()).apply()
    var fullBranding: Boolean
        get() = sp.getBoolean("fullBranding", true)
        set(v) = sp.edit().putBoolean("fullBranding", v).apply()
    var thumbLang: Int
        get() = sp.getInt("thumbLang", 0)
        set(v) = sp.edit().putInt("thumbLang", v).apply()
    var captionLang: Int
        get() = sp.getInt("captionLang", 0)
        set(v) = sp.edit().putInt("captionLang", v).apply()

    companion object {
        const val DEFAULT_MODEL = "gemini-3.5-flash"
        val FALLBACK_MODELS = listOf("gemini-3.5-flash", "gemini-3-flash-preview", "gemini-2.5-flash")
    }
}
