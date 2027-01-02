package com.pisces312.streamclip.util

import android.app.Activity
import android.content.Context
import android.os.Build
import com.google.android.material.color.DynamicColors
import com.pisces312.streamclip.R

/** Persisted appearance preferences shared by every BaseActivity. */
object AppearanceManager {
    private const val PREFS = "streamclip_appearance"
    enum class Mode { DARK, SOFT, LIGHT }
    enum class Accent { INDIGO, TEAL, BLUE, AMBER, ROSE }
    enum class Style { STUDIO, CLASSIC }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun mode(context: Context) = Mode.entries.firstOrNull {
        it.name == prefs(context).getString("mode", null)
    } ?: Mode.DARK
    fun accent(context: Context) = Accent.entries.firstOrNull {
        it.name == prefs(context).getString("accent", null)
    } ?: Accent.INDIGO
    fun style(context: Context) = Style.entries.firstOrNull {
        it.name == prefs(context).getString("style", null)
    } ?: Style.STUDIO
    fun usesDynamic(context: Context) = prefs(context).getBoolean("dynamic", false)
    fun dynamicAvailable() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && DynamicColors.isDynamicColorAvailable()
    fun setMode(context: Context, mode: Mode) { prefs(context).edit().putString("mode", mode.name).apply() }
    fun setAccent(context: Context, accent: Accent) { prefs(context).edit().putString("accent", accent.name).apply() }
    fun setStyle(context: Context, style: Style) { prefs(context).edit().putString("style", style.name).apply() }
    fun setDynamic(context: Context, value: Boolean) { prefs(context).edit().putBoolean("dynamic", value).apply() }

    /** Apply before super.onCreate so both layout inflation and dialogs inherit the selected palette. */
    fun apply(activity: Activity) {
        val mode = mode(activity)
        activity.setTheme(when (mode) {
            Mode.LIGHT -> R.style.Theme_StreamClip_Light
            Mode.SOFT -> R.style.Theme_StreamClip_Soft
            Mode.DARK -> R.style.Theme_StreamClip
        })
        val light = mode == Mode.LIGHT
        if (usesDynamic(activity) && dynamicAvailable()) {
            DynamicColors.applyToActivityIfAvailable(activity)
        } else {
            val overlay = when (accent(activity)) {
                Accent.INDIGO -> if (light) R.style.Overlay_StreamClip_IndigoLight else R.style.Overlay_StreamClip_IndigoDark
                Accent.TEAL -> if (light) R.style.Overlay_StreamClip_TealLight else R.style.Overlay_StreamClip_TealDark
                Accent.BLUE -> if (light) R.style.Overlay_StreamClip_BlueLight else R.style.Overlay_StreamClip_BlueDark
                Accent.AMBER -> if (light) R.style.Overlay_StreamClip_AmberLight else R.style.Overlay_StreamClip_AmberDark
                Accent.ROSE -> if (light) R.style.Overlay_StreamClip_RoseLight else R.style.Overlay_StreamClip_RoseDark
            }
            activity.theme.applyStyle(overlay, true)
        }
        if (style(activity) == Style.CLASSIC) {
            activity.theme.applyStyle(R.style.Overlay_StreamClip_Classic, true)
        }
    }
}
