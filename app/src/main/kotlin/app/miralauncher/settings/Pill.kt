package app.miralauncher.settings

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.RippleDrawable
import android.widget.Button
import androidx.core.graphics.ColorUtils
import app.miralauncher.R
import app.miralauncher.ui.Look
import app.miralauncher.ui.dp

/** A button with round ends: filled with the accent colour for the way on ([main]), and in a shade of its page for everything else. */
fun Context.pill(words: CharSequence, main: Boolean = false, act: Button.() -> Unit) = Button(this, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
    text = words; isAllCaps = false; textSize = 15f; setPadding(dp(22), dp(10), dp(22), dp(10)); minimumHeight = dp(48); minHeight = dp(48)
    val accent = colorOf(androidx.appcompat.R.attr.colorAccent)
    val ink = if (main) Look.textOn(accent) else colorOf(android.R.attr.textColorPrimary) or (0xFF shl 24)
    val states = arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf())
    setTextColor(ColorStateList(states, intArrayOf(ColorUtils.setAlphaComponent(ink, 0x61), ink)))
    val ground = if (main) accent else ColorUtils.setAlphaComponent(ink, 0x17)
    background = RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(ink, 0x28)), Look.rounded(ground, dp(24).toFloat()), Look.rounded(Color.WHITE, dp(24).toFloat()))
    // It has its colours already: see Brush.
    setTag(R.id.shaded, true); setTag(R.id.shaded_text, textColors)
    setOnClickListener { act() }
}
