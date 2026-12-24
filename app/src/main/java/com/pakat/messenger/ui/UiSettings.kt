package com.pakat.messenger.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontFamily

/** حالت نمایش برنامه. */
enum class ThemeMode(val label: String) {
    SYSTEM("خودکار (طبق سیستم)"),
    LIGHT("روشن"),
    DARK("تیره"),
}

/** فونت‌های قابل انتخاب (خانواده‌های فونت سیستم اندروید). */
enum class AppFont(val label: String, val family: FontFamily) {
    DEFAULT("پیش‌فرض سیستم", FontFamily.Default),
    SANS("ساده (Sans)", FontFamily.SansSerif),
    SERIF("سریف (Serif)", FontFamily.Serif),
    MONO("تک‌فاصله (Mono)", FontFamily.Monospace),
    CURSIVE("دست‌نویس (Cursive)", FontFamily.Cursive),
}

/** تنظیمات ظاهری برنامه (فونت، اندازه‌ی فونت، حالت تیره/روشن/خودکار) با ذخیره‌سازی دائمی. */
object UiSettings {
    const val MIN_SCALE = 0.8f
    const val MAX_SCALE = 1.5f

    private var prefs: SharedPreferences? = null
    private var loaded = false

    var themeMode by mutableStateOf(ThemeMode.SYSTEM)
        private set
    var font by mutableStateOf(AppFont.DEFAULT)
        private set
    var fontScale by mutableFloatStateOf(1f)
        private set

    /** پیش‌فرض «ظاهر شیشه‌ای» در این نسخه (برای آزمایش روشن است). */
    const val GLASS_DEFAULT = true

    /** ظاهر شیشه‌ای (تاری پس‌زمینه‌ی نوارها، منو و دیالوگ‌ها). */
    var glass by mutableStateOf(GLASS_DEFAULT)
        private set

    fun init(ctx: Context) {
        if (loaded) return
        val p = ctx.applicationContext.getSharedPreferences("ui_settings", Context.MODE_PRIVATE)
        prefs = p
        themeMode = runCatching {
            ThemeMode.valueOf(p.getString("theme_mode", null) ?: ThemeMode.SYSTEM.name)
        }.getOrDefault(ThemeMode.SYSTEM)
        font = runCatching {
            AppFont.valueOf(p.getString("font", null) ?: AppFont.DEFAULT.name)
        }.getOrDefault(AppFont.DEFAULT)
        fontScale = p.getFloat("font_scale", 1f).coerceIn(MIN_SCALE, MAX_SCALE)
        glass = p.getBoolean("glass_ui", GLASS_DEFAULT)
        loaded = true
    }

    @JvmName("updateThemeMode")
    fun setThemeMode(mode: ThemeMode) {
        themeMode = mode
        prefs?.edit()?.putString("theme_mode", mode.name)?.apply()
    }

    @JvmName("updateFont")
    fun setFont(f: AppFont) {
        font = f
        prefs?.edit()?.putString("font", f.name)?.apply()
    }

    @JvmName("updateFontScale")
    fun setFontScale(scale: Float) {
        val s = scale.coerceIn(MIN_SCALE, MAX_SCALE)
        fontScale = s
        prefs?.edit()?.putFloat("font_scale", s)?.apply()
    }

    @JvmName("updateGlass")
    fun setGlass(on: Boolean) {
        glass = on
        prefs?.edit()?.putBoolean("glass_ui", on)?.apply()
    }

    /** بازگرداندن تنظیمات ظاهری به حالت پیش‌فرض (در ریست برنامه). */
    fun resetAppearance() {
        setThemeMode(ThemeMode.SYSTEM)
        setFont(AppFont.DEFAULT)
        setFontScale(1f)
        setGlass(GLASS_DEFAULT)
    }
}
