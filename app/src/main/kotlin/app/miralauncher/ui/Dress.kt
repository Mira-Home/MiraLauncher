package app.miralauncher.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.SparseIntArray
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.AdapterView
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.Space
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import app.miralauncher.App
import app.miralauncher.icons.Cast
import app.miralauncher.icons.IconStyle
import app.miralauncher.icons.Through
import app.miralauncher.model.P
import app.miralauncher.settings.Shades

/** What a drawing looks like from afar: its mean [color], how much of its room it takes up, whether it is as [smooth] as a wall, whether it is all of [one] colour, whether there are [marks] on it, such as a logo, and whether there is something [faint], such as a grey disc on grey. */
internal class Sight(val color: Int, val cover: Float, val smooth: Boolean, val one: Boolean, val marks: Boolean, val faint: Boolean) {
    companion object {
        private const val N = 32; private const val EDGE = 4
        /** Null if there is nothing to be seen. Somebody else's drawing may do as it likes, so one that fails counts as a picture. */
        fun of(w: Int, h: Int, draw: (Canvas) -> Unit): Sight? {
            if (w <= 0 || h <= 0) return null
            val b = createBitmap(N, N); val px = IntArray(N * N)
            try { draw(Canvas(b).apply { scale(N / w.toFloat(), N / h.toFloat()) }) } catch (_: RuntimeException) { return Sight(Color.GRAY, 1f, smooth = false, one = false, marks = true, faint = true) }
            b.getPixels(px, 0, N, 0, 0, N, N); val seen = px.filter { Color.alpha(it) > 12 }; if (seen.size < 6) return null
            val sum = seen.sumOf { Color.alpha(it) }; fun mean(f: (Int) -> Int) = seen.sumOf { f(it) * Color.alpha(it) } / sum
            val c = Color.argb(sum / seen.size, mean(Color::red), mean(Color::green), mean(Color::blue)); var pairs = 0; var rough = 0
            // The outermost points are left out: there may be an outline, or a rounded corner.
            for (y in EDGE until N - EDGE) for (x in EDGE until N - EDGE) for (o in intArrayOf(1, N)) {
                val a = px[y * N + x]; val z = px[y * N + x + o]; pairs++; if (apart(a, z) > 30) rough++
            }
            // An edge, however weak, unlike a colour that slowly turns into another.
            var edges = 0
            for (y in EDGE until N - EDGE) for (x in EDGE until N - EDGE) for (o in intArrayOf(1, N)) {
                val a = px[y * N + x - o]; val m = px[y * N + x]; val z = px[y * N + x + o]
                if (Color.alpha(a) > 200 && Color.alpha(m) > 200 && Color.alpha(z) > 200 && abs(Color.green(a) + Color.green(z) - 2 * Color.green(m)) > 7) edges++
            }
            val solid = seen.filter { Color.alpha(it) > 90 }.ifEmpty { seen }
            return Sight(c, seen.size / (N * N).toFloat(), rough < pairs * .03f, solid.count { apart(it or Color.BLACK, c or Color.BLACK) < 44 } > solid.size * .9f, rough > 0, edges > 7)
        }
        private fun apart(a: Int, b: Int) = maxOf(abs(Color.alpha(a) - Color.alpha(b)), if (Color.alpha(a) < 40 || Color.alpha(b) < 40) 0 else maxOf(abs(Color.red(a) - Color.red(b)), abs(Color.green(a) - Color.green(b)), abs(Color.blue(a) - Color.blue(b))))
    }
}

/**
 * Has a widget of another app look as if it belonged to the theme. The app sets up its views from afar and may change them at any time, so this goes
 * over them again before they are drawn whenever something has changed. It remembers what was the app's own doing.
 *
 * The background becomes a [panel] of the theme. Writing and plain symbols take on [ink], as strong or as faint as they were before. What has a colour
 * keeps it if it can be told from the [ground]. With glass, small drawings such as those of the weather are made of it too. Photos stay as they are, and so
 * does a widget that is nothing but a picture. One without a background gets none, and where parts of it have their own, each of those becomes one of the theme.
 */
class Dress(internal val ground: Int, private val ink: Int, private val accent: Int, /** The wallpaper, and what is written on that. */ private val paper: Int, private val home: Int, /** The colour of a panel, or null for glass, which is more than a colour. */ private val plain: Int?,
            /** The app's other colours, if it takes those from Android, or null to leave them. */ val palette: SparseIntArray?, /** Whether small drawings are made of glass: true in their own colours, false clear, and null not at all. */ private val pictures: Boolean?,
            /** Whether glass right on the wallpaper bends that. */ private val bends: Boolean, /** Different if anything about it is. */ val key: Any, private val panel: () -> Drawable) {
    /** What was done to one view, and what it was like before. */
    private class Worn {
        var back: Drawable? = null; var backSeen: Sight? = null; var backTint: ColorStateList? = null; var backWas: ColorStateList? = null
        var picture: Drawable? = null; var pictureSeen: Sight? = null; var pictureTint: ColorStateList? = null; var tintWas: ColorStateList? = null; var hidden = false; var filter: Any? = null
        var text: ColorStateList? = null; var textWas: ColorStateList? = null; var hint: ColorStateList? = null; var hintWas: ColorStateList? = null; var words: CharSequence? = null; var signs: Drawable? = null
        /** The panel, for the view that it lies behind, or nothing for others that lay there. */ var panel: Drawable? = null
    }
    private val worn = WeakHashMap<View, Worn>()
    private fun of(v: View) = worn.getOrPut(v) { Worn() }

    /** Everything that lies behind the rest, from the lowest. */
    private val grounds = ArrayList<Pair<View, Int>>()
    /** A picture that covers what is under it. What comes after that was made for it. */
    private var cover: View? = null
    private var reached = false
    /** Whether there is only the wallpaper behind it, of which no more is known than its main colour. */
    private var bare = false

    /** Whether [host] has a background of the theme now. */
    fun over(host: ViewGroup): Boolean {
        val root = host.getChildAt(0) ?: return false; if (root.width == 0 || root.height == 0) return false
        grounds.clear(); cover = null; reached = false; room.setEmpty(); measure(root, 0, 0)
        search(root, root.findViewById(android.R.id.background))
        bare = grounds.isEmpty(); if (pictures != null) least = colourful(root)
        if (bare) {
            // Right on the wallpaper it is written as the names of the icons are.
            if (cover == null) walk(root, null, paper, home); return false
        }
        lay(grounds[0].first); for ((v, _) in grounds.drop(1)) clear(v)
        val was = grounds.fold(null as Int?) { under, (_, c) -> ColorUtils.compositeColors(c, under ?: if (Color.alpha(c) > 170) c or Color.BLACK else ground) }
        walk(root, was, ground, ink); return true
    }

    // ---- What lies behind everything --------------------------------------------------------------------------------

    /** Where there is anything to be seen. That can be a good deal less than the room that the widget has. */
    private val room = Rect()
    private fun measure(v: View, x: Int, y: Int) {
        if (v.visibility != View.VISIBLE || v.alpha < .05f) return
        val l = x + v.left; val t = y + v.top
        val something = when (v) { is AdapterView<*> -> true; is ViewGroup, is Space -> false; is TextView -> v.text.isNotEmpty() || !v.hint.isNullOrEmpty(); is ImageView -> v.drawable != null; else -> v.javaClass != View::class.java }
        if (something || v.background != null && back(v) != null) room.union(l, t, l + v.width, t + v.height)
        if (v is ViewGroup && v !is AdapterView<*>) for (i in 0 until v.childCount) measure(v.getChildAt(i), l - v.scrollX, t - v.scrollY)
    }
    private fun covers(v: View) = v.width >= room.width() * .8f && v.height >= room.height() * .6f
    private fun holds(v: View, x: View?): Boolean { var p: Any? = x; while (p is View) { if (p === v) return true; p = p.parent }; return false }

    /** Goes from the lowest view up. False once there is a picture that covers the rest. [marked]: what the app says is the background. */
    private fun search(v: View, marked: View?): Boolean {
        if (v.visibility != View.VISIBLE || v.alpha < .05f) return true
        if (!covers(v) && !holds(v, marked)) return true
        val w = of(v); val own = covers(v) || v === marked
        if (own) back(v)?.let { s ->
            if (!s.smooth) { cover = v; return false }
            if (s.cover > .7f) grounds += v to s.color
        }
        if (own && v is ImageView && v.drawable != null) picture(v)?.let { s ->
            if (s.cover > .7f) if (s.smooth) { grounds += v to s.color; w.hidden = true } else { cover = v; return false }
        }
        if (v is ViewGroup && v !is AdapterView<*>) for (i in 0 until v.childCount) if (!search(v.getChildAt(i), marked)) return false
        return true
    }

    /** What the app had as the background of [v]. */
    private fun back(v: View): Sight? {
        val w = of(v); val b = v.background
        if (b != null && b === w.panel) return w.backSeen
        if (b !== w.back || v.backgroundTintList !== w.backTint && v.backgroundTintList !== w.backWas) {
            w.back = b; w.backTint = null; w.backWas = v.backgroundTintList; w.panel = null
            w.backSeen = b?.let { d -> d.setBounds(0, 0, v.width, v.height); Sight.of(v.width, v.height) { c -> show(d, c) } }
        }
        return w.backSeen
    }
    /** What [v] shows in the room it has. */
    private fun picture(v: ImageView): Sight? {
        val w = of(v); val d = v.drawable
        if (d !== w.picture || w.pictureTint == null && w.filter == null && v.colorFilter !== null && w.pictureSeen == null) {
            if (w.pictureTint != null && v.imageTintList === w.pictureTint) v.imageTintList = w.tintWas
            w.picture = d; w.pictureTint = null; w.hidden = false; w.filter = null
            w.pictureSeen = d?.let { Sight.of(v.width, v.height) { c -> c.translate(v.paddingLeft.toFloat(), v.paddingTop.toFloat()); v.imageMatrix?.let(c::concat); show(it, c) } }
        }
        return w.pictureSeen
    }

    /** Puts the panel in the place of what is behind everything. */
    private fun lay(v: View) {
        val w = of(v); if (v is ImageView && w.hidden) v.imageAlpha = 0
        if (v.background == null || v.background !== w.panel) { w.panel = panel(); v.background = w.panel; v.backgroundTintList = null }
        if (v.outlineProvider !== ViewOutlineProvider.BACKGROUND) v.outlineProvider = ViewOutlineProvider.BACKGROUND
        if (!v.clipToOutline) v.clipToOutline = true
    }
    private fun clear(v: View) {
        val w = of(v); if (v is ImageView && w.hidden) v.imageAlpha = 0
        if (v.background != null && v.background !== w.panel) { w.panel = ColorDrawable(Color.TRANSPARENT); v.background = w.panel }
    }

    // ---- What lies on it --------------------------------------------------------------------------------------------

    /** [was]: what was behind [v] before, if known. [on]: what is behind it now, and [ink]: what is written with there. */
    private fun walk(v: View, was: Int?, on: Int, ink: Int) {
        if (v === cover) reached = true
        if (reached || v.visibility == View.GONE) return
        var before = was; var now = on; var pen = ink; val w = of(v)
        if (v.background != null && (bare || v.background !== w.panel)) back(v)?.let { s ->
            val old = ColorUtils.compositeColors(s.color, was ?: on); before = old
            when {
                !s.smooth || s.marks -> { now = old; pen = Look.textOn(old) }
                !neutral(s.color) -> { now = ColorUtils.compositeColors(s.color, on); pen = Look.textOn(now) }
                // One of several backgrounds, each for a part of it.
                bare && was == null && Color.alpha(s.color) > 90 -> { if (plain == null) lay(v) else tint(v, plain); now = ground; pen = this.ink }
                else -> {
                    val c = veil(ColorUtils.calculateContrast(old, (was ?: on) or Color.BLACK), ink); now = ColorUtils.compositeColors(c, on); pen = if (Color.alpha(c) > 128) Look.textOn(now) else ink
                    tint(v, c)
                }
            }
        }
        when (v) {
            is TextView -> write(v, before, now, pen)
            is ImageView -> if (!w.hidden) sign(v, before, now, pen)
            is ProgressBar -> fill(v, now, pen)
            is ViewGroup -> {
                var plate: View? = null
                for (i in 0 until v.childCount) {
                    val x = v.getChildAt(i); val p = plate
                    if (p != null && x.left >= p.left && x.top >= p.top && x.right <= p.right && x.bottom <= p.bottom) walk(x, of(p).pictureSeen?.color, ground, this.ink) else walk(x, before, now, pen)
                    if (before == null && x is ImageView && plate(x)) plate = x
                }
            }
            else -> drawn(v, before, now, pen)
        }
    }
    private fun tint(v: View, c: Int) {
        val w = of(v); if (v.backgroundTintList == null || v.backgroundTintList !== w.backTint || w.backTint?.defaultColor != c) { w.backTint = ColorStateList.valueOf(c); v.backgroundTintList = w.backTint }
    }
    /** Whether [v] is there for others to lie on, right on the wallpaper. */
    private fun plate(v: ImageView) = bare && v.visibility == View.VISIBLE && picture(v)?.let { it.smooth && !it.marks && it.cover > .7f && neutral(it.color) && Color.alpha(it.color) > 90 && (!it.faint || bears(v)) } == true
    /** Whether something else of the widget lies on [v]. */
    private fun bears(v: View): Boolean {
        val p = v.parent as? ViewGroup ?: return false
        return (p.indexOfChild(v) + 1 until p.childCount).any { p.getChildAt(it).let { x -> x.visibility == View.VISIBLE && x.width > 0 && x.left >= v.left && x.top >= v.top && x.right <= v.right && x.bottom <= v.bottom } }
    }

    /** A clock with hands, or whatever else draws itself, if that is in black, white or grey. */
    private fun drawn(v: View, was: Int?, on: Int, pen: Int) {
        val w = of(v); if (v.width == 0 || v.height == 0 || v.background != null) return
        if (w.filter == null) { w.pictureSeen = Sight.of(v.width, v.height, v::draw); w.filter = 0 }
        val s = w.pictureSeen?.takeIf { it.one && neutral(it.color) } ?: return; val to = turned(s.color or Color.BLACK, was, on, pen)
        if (w.filter != to) { w.filter = to; v.setLayerType(View.LAYER_TYPE_HARDWARE, Paint().apply { colorFilter = PorterDuffColorFilter(to, PorterDuff.Mode.SRC_IN) }) }
    }

    /** Something neutral that stood out from what was behind it by [much] does so again: a little, or as much as writing does. */
    private fun veil(much: Double, ink: Int) = ColorUtils.setAlphaComponent(ink, when { much < 1.04 -> 0; much < 1.3 -> 0x1A; much < 2.5 -> 0x2B; much < 5 -> 0x59; else -> 0xE6 })
    /** Whether it passes for a grey, as many that are a little blue do. */
    private fun neutral(c: Int): Boolean { ColorUtils.colorToLAB(c, lab); return hypot(lab[1], lab[2]) < 15 }
    private val lab = DoubleArray(3)

    /** What [c] becomes, which was on [was] and is on [on] now. */
    private fun turned(c: Int, was: Int?, on: Int, pen: Int, /** How much of it has to stand out: small words need more than pictures. */ least: Double = SEEN): Int {
        if (Color.alpha(c) == 0) return c
        fun reads(x: Int) = ColorUtils.calculateContrast(ColorUtils.compositeColors(x, on), on)
        if (!neutral(c)) return if (bare) c else (0..10).map { ColorUtils.blendARGB(c, ColorUtils.setAlphaComponent(pen, Color.alpha(c)), it / 10f) }.firstOrNull { reads(it) >= least } ?: pen
        val a = when (stood(c, was)) { in .85..9.0 -> 1f; in .62..1.0 -> .8f; in .35..1.0 -> .66f; else -> .4f }
        return generateSequence(a) { it + .1f }.takeWhile { it < 1 }.map { ColorUtils.setAlphaComponent(pen, (Color.alpha(pen) * it).toInt()) }.firstOrNull { a < .5f || reads(it) >= maxOf(3.5, least) } ?: pen
    }

    /** How much writing in [c] stood out from [was], where 1 is as much as black or white would have: on some grounds that is not a lot. */
    private fun stood(c: Int, was: Int?): Double {
        if (was == null) return Color.alpha(c) / 255.0
        val on = was or Color.BLACK; val seen = ColorUtils.compositeColors(c, on); val end = if (ColorUtils.calculateLuminance(seen) > ColorUtils.calculateLuminance(on)) Color.WHITE else Color.BLACK
        return ln(ColorUtils.calculateContrast(seen, on)) / ln(maxOf(1.05, ColorUtils.calculateContrast(end, on)))
    }

    private fun write(v: TextView, was: Int?, on: Int, pen: Int) {
        val w = of(v); if (v.textColors !== w.text) w.textWas = v.textColors
        val own = w.textWas ?: return; val least = if (v.textSize < LARGE * v.resources.displayMetrics.density) READS.toDouble() else SEEN
        val to = turned(own.defaultColor, was, on, pen, least)
        if (v.currentTextColor != to) { w.text = ColorStateList.valueOf(to); v.setTextColor(w.text) }
        // What stands in a field for as long as it is empty has a colour of its own.
        if (!v.hint.isNullOrEmpty()) {
            if (v.hintTextColors !== w.hint) w.hintWas = v.hintTextColors
            w.hintWas?.let { h -> val c = turned(h.defaultColor, was, on, pen, least); if (v.currentHintTextColor != c) { w.hint = ColorStateList.valueOf(c); v.setHintTextColor(w.hint) } }
        }
        val t = v.text
        // Single words may have a colour of their own.
        if (t is Spanned && t !== w.words) t.getSpans(0, t.length, ForegroundColorSpan::class.java).let { all ->
            val new = all.map { it to turned(it.foregroundColor, was, on, pen, least) }.filter { (s, c) -> s.foregroundColor != c }
            if (new.isNotEmpty()) v.text = SpannableStringBuilder(t).apply { for ((s, c) in new) { val at = Triple(getSpanStart(s), getSpanEnd(s), getSpanFlags(s)); removeSpan(s); setSpan(ForegroundColorSpan(c), at.first, at.second, at.third) } }
            w.words = v.text
        }
        val d = v.compoundDrawablesRelative.firstOrNull { it != null } ?: return
        if (d !== w.signs) { w.signs = d; val r = d.bounds; Sight.of(r.width(), r.height()) { c -> c.translate(-r.left.toFloat(), -r.top.toFloat()); show(d, c) }?.takeIf { it.one }?.let { s -> v.compoundDrawableTintList = ColorStateList.valueOf(turned(s.color or Color.BLACK, was, on, pen)) } }
    }

    /** A symbol of one colour is as good as writing. Anything else is a picture. */
    private fun sign(v: ImageView, was: Int?, on: Int, pen: Int) {
        if (glaze(v, on, pen)) return
        val w = of(v); val lies = was == null && plate(v); if (lies && plain == null) { w.hidden = true; lay(v); return }
        val s = picture(v)?.takeIf { it.one || lies } ?: return; val c = s.color or Color.BLACK
        // A tint would take what is drawn on it along.
        if (s.cover > .9f && (s.marks || s.faint && !bears(v))) return
        val to = if (lies && plain != null) plain else if (s.cover > .9f && neutral(c)) veil(ColorUtils.calculateContrast(ColorUtils.compositeColors(s.color, (was ?: on) or Color.BLACK), (was ?: on) or Color.BLACK), pen) else turned(c, was, on, pen)
        // What the app does with setColorFilter comes before any tint.
        if (v.colorFilter != null) { if (v.colorFilter !== w.filter) { v.setColorFilter(to, PorterDuff.Mode.SRC_IN); w.filter = v.colorFilter } }
        else if (v.imageTintList == null || v.imageTintList !== w.pictureTint || w.pictureTint?.defaultColor != to) { if (v.imageTintList !== w.pictureTint) w.tintWas = v.imageTintList; w.pictureTint = ColorStateList.valueOf(to); v.imageTintList = w.pictureTint }
    }

    /** How large what [v] shows is there. */
    private fun size(v: ImageView): Float { val r = RectF((v.drawable ?: return 0f).bounds); v.imageMatrix.mapRect(r); return maxOf(r.width(), r.height()) }
    /** Whether [v] has a small drawing rather than a photo. */
    private fun drawing(v: ImageView) = v.drawable !is android.graphics.drawable.Animatable && size(v) in v.dp(20).toFloat()..v.dp(140).toFloat() && picture(v)?.let { it.cover <= .8f } == true
    private fun plain(s: Sight) = s.one && neutral(s.color)
    /** The size of the smallest drawing that has any colour, if there is one: next to a yellow sun, a grey cloud is no symbol. */
    private fun colourful(v: View): Float = when {
        v.visibility != View.VISIBLE -> Float.MAX_VALUE
        v is ImageView -> if ((v.drawable as? Piece)?.plain == false || v.drawable !is Piece && drawing(v) && picture(v)?.let(::plain) == false) size(v) else Float.MAX_VALUE
        v is ViewGroup && v !is AdapterView<*> -> (0 until v.childCount).minOfOrNull { colourful(v.getChildAt(it)) } ?: Float.MAX_VALUE
        else -> Float.MAX_VALUE
    }
    private var least = Float.MAX_VALUE

    /**
     * Makes a small drawing in [v], such as one of the weather, of glass. Not what is thin, a photo, or a plain symbol, which has to be seen as well as
     * writing: one to be tapped, one on a surface of its own, or one no larger than symbols are.
     */
    private fun glaze(v: ImageView, on: Int, pen: Int): Boolean {
        val own = pictures ?: return false; val here = on == paper || on == ground
        (v.drawable as? Piece)?.let { if (here) it.bends = bends && bare else v.setImageDrawable(it.of) }; if (!here || v.drawable is Piece) return here
        if (!drawing(v)) return false; val plain = plain(picture(v)!!); if (plain && (v.isClickable || size(v).let { it < v.dp(28) && it < least * .8f })) return false
        val p = Piece(v.drawable, v, own, ColorUtils.calculateLuminance(pen) < .4, plain); if (!p.cast(RectF(v.drawable.bounds).also { v.imageMatrix.mapRect(it) })) return false
        p.bends = bends && bare; v.setImageDrawable(p); return true
    }
    /** A drawing of the app's in glass, which takes up as much room as that. */
    internal class Piece(val of: Drawable, private val v: ImageView, private val own: Boolean, private val dark: Boolean, val plain: Boolean) : Drawable() {
        /** Whether the wallpaper is right behind it. */
        var bends = false; set(b) { if (field != b) { field = b; invalidateSelf() } }
        private val turn = Matrix(); private val r = RectF(); private val paint = Paint(Paint.FILTER_BITMAP_FLAG); private var full = 255; private var cast: Cast? = null
        /** Whether it can be made of glass where it takes up [r]. */
        fun cast(r: RectF): Boolean {
            val b = of.bounds; val dp = v.resources.displayMetrics.density; if (b.isEmpty || r.isEmpty) return false
            val k = minOf(if (dp < 2.5f) 2f else 1f, 220 / maxOf(r.width(), r.height())); val to = createBitmap((r.width() * k).toInt().coerceAtLeast(1), (r.height() * k).toInt().coerceAtLeast(1))
            try { Canvas(to).let { c -> c.scale(to.width / b.width().toFloat(), to.height / b.height().toFloat()); c.translate(-b.left.toFloat(), -b.top.toFloat()); show(of, c) } } catch (_: RuntimeException) { return false }
            cast = Cast.of(to, dp * k, own, dark); return cast != null
        }
        override fun getIntrinsicWidth() = of.intrinsicWidth; override fun getIntrinsicHeight() = of.intrinsicHeight
        /** Some apps have all the weather there is in one drawing, and only say which it is now. */
        override fun onLevelChange(level: Int): Boolean { if (!of.setLevel(level)) return false; r.set(bounds); v.imageMatrix.mapRect(r); cast(r); invalidateSelf(); return true }
        override fun draw(c: Canvas) {
            val made = cast ?: return of.draw(c); r.set(bounds); v.imageMatrix.mapRect(r); r.offset(v.paddingLeft.toFloat(), v.paddingTop.toFloat()); c.save()
            // What is behind it goes by where it is in the view.
            if (!v.imageMatrix.isIdentity && v.imageMatrix.invert(turn)) c.concat(turn); c.translate(-v.paddingLeft.toFloat(), -v.paddingTop.toFloat()); if (full < 255) c.saveLayerAlpha(null, full)
            if (bends) App.of(v.context).backdrop.under(c, v, r, made); c.drawBitmap(made.light, null, r, paint); if (full < 255) c.restore(); c.restore()
        }
        override fun setAlpha(a: Int) { full = a; invalidateSelf() }
        override fun getAlpha() = full
        override fun setColorFilter(f: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }

    private fun fill(v: ProgressBar, on: Int, pen: Int) {
        val w = of(v); if (w.pictureTint != null && (v.progressTintList === w.pictureTint || v.indeterminateTintList === w.pictureTint)) return
        val t = ColorStateList.valueOf(turned(v.progressTintList?.defaultColor?.takeIf { !neutral(it) } ?: accent, null, on, pen)); w.pictureTint = t
        if (v.isIndeterminate) v.indeterminateTintList = t else { v.progressTintList = t; v.progressBackgroundTintList = ColorStateList.valueOf(ColorUtils.setAlphaComponent(pen, 0x33)) }
    }

    companion object {
        const val OWN = "OWN"; const val THEME = "THEME"; const val GLASS = "GLASS"; const val GLASS_COLOR = "GLASS_COLOR"
        val all = listOf(OWN, THEME, GLASS, GLASS_COLOR)
        /** Whether this is glass whatever the theme. */
        fun glassy(style: String?) = style == GLASS || style == GLASS_COLOR

        /**
         * For a widget in the home screen's [look], or null if it stays as its app made it. [style]: what the user has chosen.
         * [behind]: draws what is seen through glass on which words in a colour have to be read.
         */
        fun of(c: Context, look: Look, style: String, behind: ((Int) -> Through)? = null): Dress? {
            if (style != THEME && !glassy(style)) return null
            val app = App.of(c); val r = c.dp(app.prefs[P.widgetRadius]).toFloat()
            // Themes choose the folders' colour so that names on it can be read. Where that is as good as nothing, the menus' takes its place.
            val plain = if (Color.alpha(look.folder) > 40) look.folder else look.popup
            val glass = glassy(style) || look.glassy(plain); val from = if (glassy(style)) look.thick(plain, clear = true) else look.thick(plain)
            val paper = look.seen(Color.TRANSPARENT) or Color.BLACK
            fun on(x: Int) = ColorUtils.compositeColors(x, paper)
            // As much of the wallpaper as words allow, should all of it be seen the way it is.
            val color = if (!glass || Look.seeThrough(from)) from else (0x8C..0xF0 step 10).map { ColorUtils.setAlphaComponent(from, it) }.let { all -> all.firstOrNull { ColorUtils.calculateContrast(Look.textOn(from), on(it)) >= 4.5 } ?: all.last() }
            val seen = on(color); val ink = if (style == THEME && plain == look.folder) look.folderCell(c).color else if (color == from) Look.textOn(seen) else Look.textOn(from)
            val ground = if (glass) app.backdrop.through(seen, ink, READS)?.let { ColorUtils.compositeColors(ColorUtils.setAlphaComponent(color, (Color.alpha(color) * THIN).toInt()), it) } ?: seen else seen; val accent = Shades.of(c)?.page?.accent ?: if (look.night) 0xFFFFB877.toInt() else 0xFFB4601B.toInt()
            val home = look.desktop(c).color
            // To go with the theme is to go with its icons.
            val pictures = when (if (style == THEME) app.prefs[P.iconStyle] else style) { "LIQUID", "GLASS" -> false; "GLASS_COLOR" -> true; else -> null }
            return Dress(ground, ink, accent, paper, home, color.takeIf { !glass }, if (style == THEME) palette(accent) else null, pictures, behind != null, listOf(style, pictures, color, paper, home, if (glass) 0 else ground, ink, accent, r, glass)) {
                if (glass) IconStyle.Panel(color, FloatArray(8) { r }, c.dp(54).toFloat(), through = behind?.invoke(ink), thin = THIN) else look.panel(color, r)
            }
        }
        /** Pictures that only the graphics chip has cannot be drawn elsewhere. */
        private fun show(d: Drawable, c: Canvas) {
            val b = (d as? BitmapDrawable)?.bitmap
            if (b == null || b.config != Bitmap.Config.HARDWARE) d.draw(c) else b.copy(Bitmap.Config.ARGB_8888, false)?.let { c.drawBitmap(it, null, d.bounds, null) }
        }
        /** How far words stand out from glass, and how much of its own colour that keeps, as for folders. */
        const val READS = 5f; private const val THIN = .15f
        /** Enough for what is large, and from how many dp on words are that. */
        private const val SEEN = 3.3; private const val LARGE = 24

        /** Android's own shades, from which many apps take their colours, all in the hue of [accent]. */
        fun palette(accent: Int) = SparseIntArray().apply {
            if (android.os.Build.VERSION.SDK_INT < 31) return@apply
            val lab = DoubleArray(3); ColorUtils.colorToLAB(accent, lab)
            for ((first, much) in listOf(android.R.color.system_neutral1_0 to .08, android.R.color.system_neutral2_0 to .16, android.R.color.system_accent1_0 to 1.0, android.R.color.system_accent2_0 to .4, android.R.color.system_accent3_0 to .7))
                SHADES.forEachIndexed { i, dark -> val l = 100 - dark / 10.0; val k = much * minOf(1.0, .12 + l * (100 - l) / 1500); put(first + i, ColorUtils.LABToColor(l, lab[1] * k, lab[2] * k)) }
        }
        private val SHADES = intArrayOf(0, 10, 50, 100, 200, 300, 400, 500, 600, 700, 800, 900, 1000)
    }
}
