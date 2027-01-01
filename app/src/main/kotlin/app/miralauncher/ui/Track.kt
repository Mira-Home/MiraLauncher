package app.miralauncher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.SystemClock
import android.text.format.DateUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import app.miralauncher.R
import app.miralauncher.str

/** How far the track of [player], which takes [length] milliseconds, has come. Can be moved if the player allows that. Time runs from left to right in every language. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class Track(private val c: Context, private val player: MediaController, private val length: Long, private val fg: Int) : LinearLayout(c) {
    private var held = false
    private val next = Runnable { follow() }
    private fun time(size: Int) = TextView(c).apply { textSize = 12f; setTextColor(fg); alpha = .7f; gravity = size; minWidth = dp(36); maxLines = 1; fontFeatureSettings = "tnum"; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
    private val at = time(Gravity.END); private val all = time(Gravity.START).apply { text = clock(length) }
    private val bar = SeekBar(c).apply {
        max = (length / 1000).toInt().coerceAtLeast(1); contentDescription = c.str(R.string.track_position); splitTrack = false; background = null
        progressTintList = ColorStateList.valueOf(fg); thumbTintList = ColorStateList.valueOf(fg); progressBackgroundTintList = ColorStateList.valueOf(ColorUtils.setAlphaComponent(fg, 120))
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, v: Int, user: Boolean) { if (!user) return; at.text = clock(v * 1000L); if (!held) go(v) } // not held: by a key or a screen reader
            override fun onStartTrackingTouch(s: SeekBar) { held = true }
            override fun onStopTrackingTouch(s: SeekBar) { held = false; go(s.progress) }
        })
        // The page behind it would take a finger that moves sideways for a swipe.
        setOnTouchListener { v, e -> if (e.actionMasked == MotionEvent.ACTION_DOWN && v.isEnabled) v.parent.requestDisallowInterceptTouchEvent(true); false }
    }
    private fun clock(ms: Long): String = DateUtils.formatElapsedTime(ms / 1000)

    init {
        layoutDirection = View.LAYOUT_DIRECTION_LTR; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(8), 0, 0)
        addView(at); addView(bar, LayoutParams(0, dp(32), 1f)); addView(all); follow()
    }

    private fun go(seconds: Int) { player.transportControls.seekTo(seconds * 1000L); removeCallbacks(next); postDelayed(next, 1000) }

    /** Players say where they are now and then. In between, it follows from how fast they play. */
    fun follow() {
        removeCallbacks(next); val s = player.playbackState ?: return
        bar.isEnabled = s.actions and PlaybackState.ACTION_SEEK_TO != 0L
        val runs = s.state == PlaybackState.STATE_PLAYING
        if (!held) {
            val now = (s.position + if (runs && s.lastPositionUpdateTime > 0) ((SystemClock.elapsedRealtime() - s.lastPositionUpdateTime) * s.playbackSpeed).toLong() else 0L).coerceIn(0, length)
            bar.progress = (now / 1000).toInt(); at.text = clock(now)
        }
        if (runs && isAttachedToWindow) postDelayed(next, 1000)
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); follow() }
    override fun onDetachedFromWindow() { removeCallbacks(next); super.onDetachedFromWindow() }
}
