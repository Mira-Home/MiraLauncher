package org.quoinlauncher.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.quoinlauncher.model.P

class MenuRow(val label: String, val icon: Bitmap? = null, val act: () -> Unit)

/** Long-press menu. It lives in the launcher window so a drag can continue underneath it. */
@SuppressLint("ViewConstructor")
class PopupMenu(private val l: LauncherActivity, rows: List<MenuRow>, private val x0: Int, private val top: Int, private val bottom: Int) : ScrollView(l) {
    init {
        val bg = l.look.popup
        val r = dp(l.app.prefs[P.popupRadius]).toFloat()
        background = Look.rounded(bg, r); elevation = dp(10).toFloat(); clipToOutline = true
        val col = LinearLayout(l).apply { orientation = LinearLayout.VERTICAL }
        for (row in rows) col.addView(TextView(l).apply {
            text = row.label; textSize = 15f; setTextColor(Look.textOn(bg)); gravity = Gravity.CENTER_VERTICAL; maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(16), 0, dp(16), 0); compoundDrawablePadding = dp(12)
            row.icon?.let { setCompoundDrawablesRelative(BitmapDrawable(resources, it).apply { setBounds(0, 0, dp(28), dp(28)) }, null, null, null) }
            background = Look.pressable(bg, 0f)
            setOnClickListener { l.closePopup(); row.act() }
        }, LinearLayout.LayoutParams(dp(230), dp(46)))
        addView(col)
    }

    /** Above the icon if it fits there, otherwise below it. */
    fun show(root: ViewGroup, insetTop: Int, insetBottom: Int) {
        measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val room = root.height - insetTop - insetBottom - dp(16)
        val h = minOf(measuredHeight, room)
        root.addView(this, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, h))
        x = (x0 - measuredWidth / 2f).coerceIn(dp(8).toFloat(), maxOf(dp(8), root.width - measuredWidth - dp(8)).toFloat())
        val above = top - h - dp(6)
        val below = bottom + dp(6)
        y = when {
            above >= insetTop + dp(8) -> above
            below + h <= root.height - insetBottom - dp(8) -> below
            else -> insetTop + dp(8)
        }.toFloat()
        val ms = l.look.ms(140)
        if (ms > 0) { alpha = 0f; scaleX = .9f; scaleY = .9f; animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(ms).start() }
    }
}
