package com.iconic.studio

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("iconic", Context.MODE_PRIVATE)

    /** Several Gemini keys, one per line; the next one is used when a key is exhausted/invalid. */
    var apiKeys: List<String>
        get() = (sp.getString("apiKeys", null) ?: sp.getString("apiKey", "") ?: "")
            .split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        set(v) = sp.edit().putString("apiKeys", v.joinToString("\n")).apply()
    var lastGoodKey: Int
        get() = sp.getInt("lastGoodKey", 0)
        set(v) = sp.edit().putInt("lastGoodKey", v).apply()
    var model: String
        get() = sp.getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL
        set(v) = sp.edit().putString("model", v.trim()).apply()
    var fullBranding: Boolean
        get() = sp.getBoolean("fullBranding", true)
        set(v) = sp.edit().putBoolean("fullBranding", v).apply()
    /** 0 = full frame + logo + site, 1 = frame edges only, 2 = no frame */
    var frameMode: Int
        get() = sp.getInt("frameMode", if (fullBranding) 0 else 1)
        set(v) = sp.edit().putInt("frameMode", v).apply()
    /** 0 = trim + analysis, 1 = analysis only, 2 = video only */
    var runMode: Int
        get() = sp.getInt("runMode", 0)
        set(v) = sp.edit().putInt("runMode", v).apply()
    var thumbLang: Int
        get() = sp.getInt("thumbLang", 0)
        set(v) = sp.edit().putInt("thumbLang", v).apply()
    var captionLang: Int
        get() = sp.getInt("captionLang", 0)
        set(v) = sp.edit().putInt("captionLang", v).apply()

    companion object {
        const val DEFAULT_MODEL = "gemini-3.5-flash"
        val FALLBACK_MODELS = listOf(
            "gemini-3.5-flash", "gemini-3-flash-preview", "gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-2.0-flash"
        )
    }
}
