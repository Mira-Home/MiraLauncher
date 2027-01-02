package app.miralauncher.settings

import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.InsetDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.AbsListView
import android.widget.CheckedTextView
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.SwitchCompat
import androidx.appcompat.widget.Toolbar
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.recyclerview.widget.RecyclerView
import app.miralauncher.App
import app.miralauncher.LongScreenshots
import app.miralauncher.R
import app.miralauncher.model.P
import app.miralauncher.model.Prefs
import app.miralauncher.model.Support
import app.miralauncher.ui.Look
import app.miralauncher.ui.dp

/** A surface and what is written on it. All of it can be read, whatever colours it is made from. */
class Ink(val ground: Int, text: Int, accent: Int) {
    val text = readable(text, ground, 7.0)
    val dim = readable(ColorUtils.blendARGB(this.text, ground, .32f), ground, 4.5)
    val accent = readable(accent, ground, 4.5)
    val dark get() = Look.textOn(ground) == Color.WHITE

    override fun equals(other: Any?) = other is Ink && listOf(ground, text, dim, accent) == listOf(other.ground, other.text, other.dim, other.accent)
    override fun hashCode() = listOf(ground, text, dim, accent).hashCode()

    private companion object {
        /** Moves a colour towards black or white until it stands out enough, so that as much as possible is left of it. */
        fun readable(c: Int, on: Int, least: Double): Int {
            val solid = ColorUtils.setAlphaComponent(c, 255); val end = if (ColorUtils.calculateContrast(Color.WHITE, on) > ColorUtils.calculateContrast(Color.BLACK, on)) Color.WHITE else Color.BLACK
            return (0..20).map { ColorUtils.blendARGB(solid, end, it / 20f) }.firstOrNull { ColorUtils.calculateContrast(it, on) >= least } ?: end
        }
    }
}

/** The colours of the settings: [page] for what lies on the page, [bar] for the bar above it and for questions. */
data class Shades(val page: Ink, val bar: Ink) {
    companion object {
        /** Whether the wallpaper tells its colours here. */
        val wallpaper get() = Support.wallpaperColors

        /** Null for Mira's own colours, which come from its style. [p], [dark] and [wall] are for a look that is not in use: its settings, whether it is dark, and the main colour of its wallpaper. */
        fun of(c: Context, p: Prefs = App.of(c).prefs, dark: Boolean? = null, wall: Int? = null): Shades? {
            val app = App.of(c); val look = Look(app, p, dark, wall)
            return when (p[P.settingsColors]) {
                "MIRA" -> null
                "WALLPAPER" -> (wall ?: Look.wallpaperTint(app))?.let { t ->
                    val night = if (p[P.nightMode] == "OFF") Look.systemNight() else look.night; val end = if (night) 0xFF0C0D10.toInt() else Color.WHITE
                    val tint = ColorUtils.setAlphaComponent(t, 255); val text = if (night) Color.WHITE else 0xFF17181C.toInt()
                    val text2 = ColorUtils.blendARGB(text, tint, .12f)
                    Shades(Ink(ColorUtils.blendARGB(tint, end, if (night) .86f else .92f), text2, tint), Ink(ColorUtils.blendARGB(tint, end, if (night) .7f else .78f), text2, tint))
                }
                else -> if (touched(p, look)) mine(app, p, look) else null
            }
        }

        /** The colour that stands for what is chosen on the home screen, or null for Mira's own: that of the settings, unless those keep Mira's in any theme. */
        fun accent(c: Context): Int? { val app = App.of(c); val p = app.prefs; val look = Look(app, p)
            return (if (p[P.settingsColors] != "MIRA") of(c) else if (touched(p, look)) mine(app, p, look) else null)?.page?.accent }

        /** The same where it can be told from [ground]. */
        fun accent(c: Context, ground: Int): Int = accent(c)?.let { Ink(ground or 0xFF000000.toInt(), Look.textOn(ground), it).accent } ?: ORANGE
        /** Mira's own. */
        const val ORANGE = 0xFFE08A3C.toInt()

        /** Whether anything that the settings take their colours from is different from how Mira comes. */
        private fun touched(p: Prefs, look: Look) = look.drawer != P.drawerColor.default || look.night && look.search != P.searchColor.default || listOf(P.drawerCell.labelColor, P.folderBackground).any { p[it] != it.default }

        private fun stands(c: Int, on: Int) = ColorUtils.calculateContrast(ColorUtils.setAlphaComponent(c, 255), on)
        private fun mine(app: App, p: Prefs, look: Look): Shades {
            // Names on a card go by that, but the settings lie on what is behind it.
            val label = look.drawerCell(app, onCard = false).color
            fun dark(c: Int) = Look.textOn(c) == Color.WHITE
            // Most of the look decides, not the drawer alone: a drawer of another colour would turn everything here from dark to light. In most looks, the search is like the drawer.
            val others = listOf(look.search, look.folder, look.popup).filter { Color.alpha(it) > 0 }
            val dark = if (others.isEmpty()) !dark(label) else others.count(::dark) * 2 > others.size
            // Nothing but the wallpaper would be left of what can be seen through, and it is not behind the settings.
            val ground = (listOf(look.drawer) + others).firstOrNull { Color.alpha(it) >= 0x60 && dark(it) == dark }?.let { ColorUtils.setAlphaComponent(it, 255) } ?: if (dark) 0xFF17181D.toInt() else 0xFFF6F6F8.toInt()
            // Names on a drawer of another kind would be hard to read here.
            val text = label.takeIf { stands(it, ground) >= 3 } ?: Look.textOn(ground)
            // The folders' colour goes with the drawer's in most themes. Where it does not, or cannot be told from it, a shade of the drawer's does.
            val folder = ColorUtils.compositeColors(look.folder, ground)
            val bar = folder.takeIf { dark(it) == dark && ColorUtils.calculateContrast(it, ground) >= 1.08 } ?: ColorUtils.blendARGB(ground, if (dark) Color.WHITE else Color.BLACK, .07f)
            val accent = when {
                // The symbols' colour, unless that is lost on this ground: theirs is the tile.
                p[P.iconStyle] == "GLYPH" -> p[P.iconGlyph].takeIf { stands(it, ground) >= 3 } ?: listOf(p[P.iconGlyph], p[if (p[P.iconManyTiles]) P.iconTiles.first() else P.iconTile]).maxBy { stands(it, ground) }
                p[P.badgeColor] != P.badgeColor.default -> p[P.badgeColor]
                look.glass -> 0xFF3C6FB0.toInt()
                else -> ORANGE
            }
            return Shades(Ink(ground, text, accent), Ink(bar, text, accent))
        }
    }
}

/** A screen of the settings. It wears the user's colours if they want that: see [Shades]. */
abstract class ShadedActivity : AppCompatActivity(), SharedPreferences.OnSharedPreferenceChangeListener {
    @RequiresApi(28) override fun getMainExecutor() = LongScreenshots.guard(super.getMainExecutor())

    var shades: Shades? = null; private set
    private var brush: Brush? = null
    /** Whose colours these are: the user's, unless the page is about something else. */
    protected open fun colours(c: Context): Shades? = Shades.of(c)

    override fun attachBaseContext(base: Context) {
        shades = colours(base)
        // What is not coloured here, such as a keyboard's field, then at least has the right one of Android's two looks.
        // A screen that starts anew has the one it had before, so it has to be told even if the phone decides.
        delegate.localNightMode = shades.let { if (it == null) AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM else if (it.page.dark) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO }
        super.attachBaseContext(base)
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val s = shades
        if (s != null) {
            paint(s); brush = window.shade(s.page, s.bar)
            supportFragmentManager.registerFragmentLifecycleCallbacks(object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentStarted(m: FragmentManager, f: Fragment) { (f as? DialogFragment)?.dialog?.shade() }
            }, true)
        }
        window.decorView.viewTreeObserver.addOnPreDrawListener { inLine(window.decorView); heading.fits() }
        App.of(this).prefs.sp.registerOnSharedPreferenceChangeListener(this)
    }

    private val heading = Heading(this)
    override fun onTitleChanged(title: CharSequence?, color: Int) { heading.anew(); super.onTitleChanged(title, color) }

    private fun paint(s: Shades) {
        window.ground(s.page.ground); supportActionBar?.setBackgroundDrawable(ColorDrawable(s.bar.ground))
        @Suppress("DEPRECATION") if (Build.VERSION.SDK_INT < 35) window.statusBarColor = if (supportActionBar == null) s.page.ground else s.bar.ground
    }

    /**
     * Goes over to other colours, for what is put on the page from now on. False if the screen starts anew for them: what Android draws
     * by itself, such as a menu, can only go from light to dark that way.
     */
    protected fun wear(s: Shades?): Boolean {
        val was = shades; val b = brush; if (s == was) return true
        if (s == null || was == null || b == null || s.page.dark != was.page.dark) { window.decorView.run { removeCallbacks(anew); post(anew) }; return false }
        shades = s; paint(s); b.page = s.page; b.bar = s.bar; b.anew(window.decorView)
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = !s.bar.dark
        return true
    }
    private val anew = Runnable { again() }
    /** Starts anew in its present colours. Only the page in front does: one that something else is opening over does so when it is back, see [onResume]. */
    private fun again() { if (!isFinishing && !isDestroyed && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) recreate() }

    /** What is asked over this page. It goes when the page does, or its window would stay behind: Android 8 could go on
     * sending it what the user types and taps, and take Mira for frozen. */
    internal val asked = LinkedHashSet<Dialog>()

    /** Android puts a text on the side where its own script begins. Among Arabic lines, an English name belongs with them, and the other way round. */
    private fun inLine(v: View) {
        if (v is ViewGroup) for (i in 0 until v.childCount) inLine(v.getChildAt(i))
        if (v !is TextView || v.textAlignment != View.TEXT_ALIGNMENT_GRAVITY) return
        val side = v.gravity
        v.textAlignment = when (side and Gravity.RELATIVE_HORIZONTAL_GRAVITY_MASK) { Gravity.START -> View.TEXT_ALIGNMENT_VIEW_START; Gravity.END -> View.TEXT_ALIGNMENT_VIEW_END; else -> return }
        // A text that already has its lines keeps them as they were, until its gravity changes.
        v.gravity = Gravity.CENTER; v.gravity = side
    }

    override fun onDestroy() { asked.toList().forEach { if (it.isShowing) it.dismiss() }; asked.clear(); App.of(this).prefs.sp.unregisterOnSharedPreferenceChangeListener(this); super.onDestroy(); Shelf.closed(); Turntable.closed() }

    override fun onStart() { super.onStart(); open++; Shelf.entered() }
    /** One page starts before the other stops, so there is none left only when the user has gone elsewhere. */
    override fun onStop() { super.onStop(); if (--open == 0 && !isChangingConfigurations) Shelf.left() }
    private companion object { var open = 0 }

    // Something set on this page or, before it came back, on another.
    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) { window.decorView.run { removeCallbacks(check); post(check) } }
    private val check = Runnable { if (!isFinishing && !isDestroyed && colours(this) != shades) again() }
    override fun onResume() { super.onResume(); App.of(this).turn(); window.decorView.post(check) }
}

internal val Context.screen: ShadedActivity? get() = generateSequence(this) { (it as? ContextWrapper)?.baseContext }.firstOrNull { it is ShadedActivity } as? ShadedActivity

/** The colours that apply here: those of the page, or in a question its own. Null for Mira's. */
val Context.paint: Ink? get() = screen?.shades?.let { if (this is ShadedActivity) it.page else it.bar }

/** A colour for words that is not to be changed, such as for those on a coloured button. */
fun TextView.always(c: ColorStateList) { setTextColor(c); setTag(R.id.shaded_text, textColors) }
fun TextView.always(c: Int) = always(ColorStateList.valueOf(c))

/** The colour of the page. */
fun Context.ground(): Int = screen?.shades?.page?.ground ?: obtainStyledAttributes(intArrayOf(android.R.attr.windowBackground)).run { getColor(0, 0).also { recycle() } }

/** A colour of the theme, or what the user's own colours have in its place. */
fun Context.colorOf(attr: Int): Int {
    paint?.run { when (attr) { android.R.attr.textColorPrimary -> return text; android.R.attr.textColorSecondary -> return dim; android.R.attr.colorAccent, androidx.appcompat.R.attr.colorAccent -> return accent } }
    return android.util.TypedValue().let { v -> theme.resolveAttribute(attr, v, true); if (v.resourceId != 0) getColorStateList(v.resourceId).defaultColor else v.data }
}

/** A question of the settings, in their colours. */
class Question(c: Context) : AlertDialog.Builder(c) {
    override fun create() = super.create().also { it.shade(); it.over(context) }
}

/** Goes when the page does that it was opened on. */
fun <D : Dialog> D.over(c: Context): D = also { d -> c.screen?.asked?.run { removeAll { !it.isShowing }; add(d) } }

/** Gives a dialog the colours of the screen below it. */
fun Dialog.shade() {
    val w = window ?: return; val s = context.screen?.shades
    w.decorView.viewTreeObserver.addOnPreDrawListener { more(w.decorView, s?.bar?.dim ?: context.colorOf(android.R.attr.textColorSecondary)); true }
    if (s == null) return
    w.setBackgroundDrawable(InsetDrawable(Look.rounded(s.bar.ground, context.dp(26).toFloat()), context.dp(20), context.dp(16), context.dp(20), context.dp(16)))
    w.shade(s.bar, s.bar)
}

/** Shows that there is more than what is in view: its end fades, and the bar at the side stays. */
private fun more(v: View, color: Int) {
    if (v is ScrollView || v is NestedScrollView || v is AbsListView || v is RecyclerView) {
        if (v.getTag(R.id.shaded) != null) return
        v.setTag(R.id.shaded, true); v.isVerticalFadingEdgeEnabled = true; v.setFadingEdgeLength(v.context.dp(36))
        // Before Android 10, one that comes without a bar cannot be given one.
        if (Build.VERSION.SDK_INT >= 29) { v.verticalScrollbarThumbDrawable = Look.rounded(color, v.context.dp(2).toFloat()); v.scrollBarSize = v.context.dp(4); v.isVerticalScrollBarEnabled = true }
        if (v.isVerticalScrollBarEnabled) v.isScrollbarFadingEnabled = false
    } else if (v is ViewGroup) for (i in 0 until v.childCount) more(v.getChildAt(i), color)
}

/**
 * Android can only take colours from a style, and styles cannot be made while an app runs. So whatever shows is recoloured just before it
 * is drawn, if it still has a colour of the style. That way it does not matter who made it or gives it new colours later.
 */
private fun Window.shade(page: Ink, bar: Ink): Brush {
    WindowInsetsControllerCompat(this, decorView).isAppearanceLightStatusBars = !bar.dark
    val brush = Brush(context, page, bar)
    decorView.viewTreeObserver.addOnPreDrawListener { brush.over(decorView, false); true }
    return brush
}

private class Brush(c: Context, var page: Ink, var bar: Ink) {
    private val from = listOf(android.R.attr.textColorPrimary, android.R.attr.textColorSecondary, android.R.attr.textColorTertiary).map { a -> c.obtainStyledAttributes(intArrayOf(a)).run { getColor(0, 0).also { recycle() } } }
    private val accents = listOf(androidx.appcompat.R.attr.colorAccent).map { a -> c.obtainStyledAttributes(intArrayOf(a)).run { getColor(0, 0).also { recycle() } } } + c.getColor(R.color.card_accent)

    /** Has the bar at the top painted again, in other colours than before. */
    fun anew(v: View, onBar: Boolean = false) {
        val top = onBar || v is Toolbar
        if (top) { v.setTag(R.id.shaded, null); if (v is ImageView) v.imageTintList = null }
        if (v is ViewGroup) for (i in 0 until v.childCount) anew(v.getChildAt(i), top)
    }

    fun over(v: View, onBar: Boolean) {
        if (v.visibility == View.GONE || v is Hole) return
        val top = onBar || v is Toolbar
        if (v is Toolbar && v.getTag(R.id.shaded) == null) { v.setTag(R.id.shaded, true); v.setTitleTextColor(bar.text); v.setSubtitleTextColor(bar.dim); listOf(v.navigationIcon, v.overflowIcon).forEach { it?.mutate()?.setTint(bar.text) } }
        when (v) {
            is TextView -> text(v, if (top) bar else page, top)
            is ImageView -> if (top && v.imageTintList == null) v.imageTintList = ColorStateList.valueOf(bar.text)
            is SeekBar -> once(v) { val a = ColorStateList.valueOf(page.accent); v.progressTintList = a; v.thumbTintList = a; v.progressBackgroundTintList = ColorStateList.valueOf(page.dim) }
            is ProgressBar -> once(v) { ColorStateList.valueOf(page.accent).let { v.indeterminateTintList = it; v.progressTintList = it } }
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) over(v.getChildAt(i), top)
    }

    private inline fun once(v: View, f: () -> Unit) { if (v.getTag(R.id.shaded) == null) { v.setTag(R.id.shaded, true); f() } }

    private fun text(v: TextView, p: Ink, all: Boolean) {
        // Lists use their lines again and give them the style's colours each time, so that this is looked at every time.
        if (v.textColors !== v.getTag(R.id.shaded_text)) {
            val now = v.textColors.defaultColor
            val to = when { all || now == from[0] -> p.text; now == from[1] || now == from[2] -> p.dim; now in accents -> p.accent; else -> null }
            if (to != null) { val l = states(to); v.setTextColor(l); v.setTag(R.id.shaded_text, v.textColors) }
            if (v is EditText) v.setHintTextColor(p.dim)
        }
        when (v) {
            is SwitchCompat -> once(v) { v.thumbTintList = checked(p.accent, if (p.dark) ColorUtils.blendARGB(p.ground, Color.WHITE, .6f) else Color.WHITE); v.trackTintList = checked(ColorUtils.setAlphaComponent(p.accent, 0x66), ColorUtils.setAlphaComponent(p.text, 0x40)) }
            is CompoundButton -> once(v) { v.buttonTintList = checked(p.accent, p.dim) }
            is CheckedTextView -> once(v) { checked(p.accent, p.dim).let { v.checkMarkTintList = it; v.compoundDrawableTintList = it } }
            // One that has a sheet of its own already has the right colour.
            is EditText -> if (v.background !is GradientDrawable) once(v) { v.backgroundTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()), intArrayOf(p.accent, p.dim)) }
            is android.widget.Button -> once(v) { v.backgroundTintList = ColorStateList.valueOf(ColorUtils.blendARGB(p.ground, p.text, .12f)) }
        }
    }

    private fun states(c: Int) = ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()), intArrayOf(ColorUtils.setAlphaComponent(c, 0x61), c))
    private fun checked(on: Int, off: Int) = ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(ColorUtils.setAlphaComponent(off, 0x61), on, off))
}
