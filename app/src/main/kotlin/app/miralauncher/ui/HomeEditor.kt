package app.miralauncher.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.animation.doOnEnd
import app.miralauncher.R
import app.miralauncher.model.Action
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.settings.SettingsActivity
import app.miralauncher.str
import kotlin.math.abs

/**
 * What holding an empty spot opens: the home screen steps back a little, and what can be done with it stands below.
 * The pages can still be swiped through; a tap on the page goes back to it.
 */
@SuppressLint("ViewConstructor")
class HomeEditor(private val l: LauncherActivity, private val home: View, from: Float = 0f) : FrameLayout(l) {
    private val prefs = l.app.prefs
    private val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66FFFFFF; style = Paint.Style.STROKE; strokeWidth = dp(1.5f).toFloat() }
    private val star = button(R.drawable.ic_page_home, "") { prefs[P.defaultPage] = l.workspace.page; mark() }
    private val touch = GestureDetector(l, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapUp(e: MotionEvent): Boolean { l.closeEditor(); return true }
        override fun onFling(a: MotionEvent?, b: MotionEvent, vx: Float, vy: Float): Boolean {
            if (abs(vx) > abs(vy)) { if ((vx < 0) != rtl) l.workspace.next() else l.workspace.previous(); mark() } else if (vy > 0) l.closeEditor()
            return true
        }
    })

    init {
        setWillNotDraw(false)
        val locked = prefs[P.desktopLock]
        addView(LinearLayout(l).apply { gravity = Gravity.CENTER; addView(star, LinearLayout.LayoutParams(-2, -1)) }, LayoutParams(-1, dp(TOP), Gravity.TOP))
        addView(LinearLayout(l).apply {
            gravity = Gravity.CENTER
            // Longer words get more room, and what is left over is shared out.
            fun add(icon: Int, label: Int, act: () -> Unit) { val b = button(icon, str(label), act); addView(b, LinearLayout.LayoutParams((b.getChildAt(1) as NameText).need() + b.paddingLeft + b.paddingRight, -1, 1f)) }
            if (!locked) {
                add(R.drawable.ic_widgets, R.string.menu_widgets) { l.closeEditor(); l.openWidgets() }
                add(R.drawable.ic_pages, R.string.menu_edit_pages) { l.closeEditor(); l.openPreviews() }
            }
            add(R.drawable.ic_wallpaper, R.string.menu_wallpaper) { l.actions.run(Launchable.Do(Action.WALLPAPER)) }
            add(if (locked) R.drawable.ic_unlock else R.drawable.ic_lock, if (locked) R.string.menu_unlock else R.string.menu_lock) { l.closeEditor(); l.actions.run(Launchable.Do(Action.TOGGLE_LOCK)) }
            add(R.drawable.ic_settings, R.string.settings) { l.closeEditor(); l.startActivity(Intent(l, SettingsActivity::class.java)) }
        }, LayoutParams(-1, dp(BOTTOM), Gravity.BOTTOM))
        if (locked) star.visibility = INVISIBLE
        mark()
    }

    private fun button(icon: Int, label: String, act: () -> Unit) = LinearLayout(l).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; background = Look.pressable(Color.TRANSPARENT, dp(16).toFloat()); setPadding(dp(4), dp(12), dp(4), 0)
        addView(ImageView(l).apply { setImageResource(icon); imageTintList = ColorStateList.valueOf(Color.WHITE) }, LinearLayout.LayoutParams(dp(26), dp(26)))
        addView(NameText(l, 12f).apply { text = label; setTextColor(Color.WHITE); maxLines = 2; setPadding(0, dp(5), 0, 0) }, LinearLayout.LayoutParams(-2, -2))
        setOnClickListener { act() }
    }

    /** Says which page Home leads to, or offers to make it this one. */
    private fun mark() {
        val here = prefs[P.defaultPage] == l.workspace.page
        (star.getChildAt(1) as TextView).text = str(if (here) R.string.is_default_page else R.string.make_default_page)
        star.isEnabled = !here; star.alpha = if (here) 1f else .75f
    }

    /** Between the two rows of buttons, inside the system bars. */
    private fun scale(): Float = ((height - paddingTop - paddingBottom - dp(TOP + BOTTOM)).toFloat() / maxOf(1, height - paddingTop - paddingBottom)).coerceIn(.3f, 1f)

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); if (!going) go(1f) }

    /** How far the page has stepped back, from 0 to 1. The frame around it and the buttons come and go along with it. */
    var back = from; private set(v) {
        field = v
        val s = 1 + (scale() - 1) * v
        home.pivotX = home.width / 2f; home.pivotY = 0f
        home.scaleX = s; home.scaleY = s; home.translationY = (paddingTop + dp(TOP) - paddingTop * scale()) * v
        for (i in 0 until childCount) getChildAt(i).alpha = v
        invalidate()
    }
    private var moving: ValueAnimator? = null
    private var going = false

    private fun go(to: Float, then: () -> Unit = {}) {
        stop()
        val ms = l.look.ms(220)
        if (ms <= 0 || back == to) { back = to; then(); return }
        moving = ValueAnimator.ofFloat(back, to).apply { duration = ms; addUpdateListener { back = it.animatedValue as Float }; doOnEnd { back = to; then() }; start() }
    }

    /** Stays as it is, as another one goes on from here. */
    fun stop() { moving?.apply { removeAllListeners(); cancel() }; moving = null }

    /** Steps forward again; [then] is told when that is done. Nothing here can be touched any more. */
    fun leave(then: () -> Unit) { going = true; go(0f, then) }

    override fun dispatchTouchEvent(e: MotionEvent) = !going && super.dispatchTouchEvent(e)

    override fun onDraw(c: Canvas) {
        // The frame is laid around the page wherever that is right now.
        val s = home.scaleX; val w = width * s; val r = dp(18) * back
        val top = home.translationY + paddingTop * s
        val page = RectF((width - w) / 2, top, (width + w) / 2, top + (height - paddingTop - paddingBottom) * s)
        c.save(); c.clipOutPath(Path().apply { addRoundRect(page, r, r, Path.Direction.CW) }); c.drawColor(Color.argb((0x73 * back).toInt(), 0, 0, 0)); c.restore()
        frame.alpha = (0x66 * back).toInt()
        c.drawRoundRect(page, r, r, frame)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean = touch.onTouchEvent(e) || true

    private companion object { const val TOP = 72; const val BOTTOM = 108 }
}
