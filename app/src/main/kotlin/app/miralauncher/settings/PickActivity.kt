package app.miralauncher.settings

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.TransitionDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.widget.Toolbar
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.widget.TextViewCompat
import androidx.lifecycle.ViewModel
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.str
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.Look
import app.miralauncher.ui.Undo
import app.miralauncher.ui.dp

/** One of those to choose from. [thing] is what it stands for: null where the user can add one of their own. */
internal class Offer(val key: String, val name: String, val mine: Boolean, val inUse: Boolean, val thing: Any?)

/** What is offered on [PickActivity], and what can be done with it. */
internal abstract class Counter(protected val a: PickActivity) {
    abstract val title: Int; abstract val all: Int; abstract val mine: Int; abstract val ready: Int
    abstract fun offers(): List<Offer>
    /** Two with the same of this look the same. */
    abstract fun sameness(o: Offer): Any
    /** The same for the small ones. */
    open fun alike(o: Offer): Any = sameness(o)
    /** The wallpaper, and what lies on it. Not on the main thread. [small]: one among many. */
    abstract fun picture(o: Offer, w: Int, h: Int, small: Boolean = false): Pair<Bitmap?, Bitmap?>
    /** What moves on it, if anything does. */
    abstract fun moves(o: Offer): Pair<Any, (Context) -> View>?
    /** What it has the buttons in. Not on the main thread. */
    abstract fun accent(o: Offer): Int
    /** What is said below the name. */
    abstract fun line(o: Offer, to: FrameLayout)
    /** What can be chosen about it. [to] keeps its height whatever is in there. */
    open fun choices(o: Offer, to: FrameLayout) {}
    /** How much room that and [ways] take, in pixels. */
    abstract fun side(o: Offer): Int
    /** The two ways to look at it, if there are. */
    abstract fun ways(o: Offer): Ways?
    /** On the smallest of the pictures. */
    abstract fun tiny(o: Offer, w: Int, h: Int): Pair<Bitmap?, Bitmap?>
    /** What else there is a button for. */
    open fun more(): View? = null
    abstract fun words(o: Offer): Pair<Int, Boolean>
    /** All that the button may ever say. */
    abstract val said: List<Int>
    abstract fun use(o: Offer)
    abstract fun open(o: Offer)
    abstract fun add()
    abstract val adds: Int
    abstract fun menu(m: Menu, o: Offer?)
    /** More of them that only some other app can put on. */
    open fun others(): Pair<Int, List<Shelf.Entry>>? = null

    /** Each has an id, a sign and a name. [words]: shorter names, which are seen in place of the signs if there is room. */
    class Ways(val first: Triple<Int, Int, Int>, val second: Triple<Int, Int, Int>, val onSecond: Boolean, val words: Pair<Int, Int>? = null, val turn: (Boolean) -> Unit)
}

/** What the user has chosen on the page so far. It stays when the phone is turned, and goes with the page. */
internal class Picked : ViewModel() {
    var key: String? = null; var all = false
    /** Which look of a theme is shown, by its key. */
    val looks = HashMap<String, Int>()
    /** As it is in the dark, or by day. Null: as it would be now. */
    var dark: Boolean? = null
    /** What a theme is not to change. */
    var leave: Set<String>? = null; var wallpaper = true
    /** Wallpapers that are not to move, by their key. */
    val still = HashSet<String>(); var lock = false
}

/** Themes, or wallpapers, each on a phone of its own. The next one comes with a swipe. */
class PickActivity : ShadedActivity() {
    internal val picked by viewModels<Picked>()
    private val walls get() = intent.getBooleanExtra(EXTRA_WALLS, false)
    private lateinit var counter: Counter
    private var list: List<Offer> = emptyList(); internal var reading = false
    internal val undo by lazy { Undo(this) }

    // The page is dark, so that whatever is shown stands out, and its buttons go with that.
    private var tone = Shades.ORANGE
    override fun colours(c: Context) = Shades(Ink(GROUND, Color.WHITE, tone), Ink(BAR, Color.WHITE, tone))

    private lateinit var bar: Toolbar; private lateinit var mist: ImageView; private lateinit var body: ScrollView; private lateinit var table: Turntable; private lateinit var strip: Strip; private var shelves: Shelves? = null
    private lateinit var name: TextView; private lateinit var line: FrameLayout; private lateinit var choices: FrameLayout; private lateinit var ways: LinearLayout; private lateinit var use: TextView
    private val now get() = list.getOrNull(table.chosen)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state); counter = if (walls) PickWallpaper(this) else PickTheme(this)
        if (state == null) { Mine.tidy(this); app.miralauncher.alive.Film.tidy(this); if (intent.getBooleanExtra(EXTRA_BACK, false)) before?.let { picked.key = it } }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION") if (Build.VERSION.SDK_INT < 35) { window.statusBarColor = 0; window.navigationBarColor = 0 }
        WindowInsetsControllerCompat(window, window.decorView).run { isAppearanceLightStatusBars = false; isAppearanceLightNavigationBars = false }
        setContentView(page()); setSupportActionBar(bar); supportActionBar?.setDisplayHomeAsUpEnabled(true); bare()
        onBackPressedDispatcher.addCallback(this, leaves)
        renew(picked.key); if (picked.all) all(true)
        Paper.look(this) { if (!isDestroyed) table.anew() }
    }
    private val leaves = object : OnBackPressedCallback(false) { override fun handleOnBackPressed() = all(false) }

    private fun bare() { bar.background = null; bar.setTag(R.id.shaded, null) }

    private fun page(): View {
        val low = resources.configuration.run { screenHeightDp < 480 && screenWidthDp > screenHeightDp }
        bar = Toolbar(this)
        mist = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(GROUND); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        table = Turntable(this, app.miralauncher.backup.Wallpapers.upright(this).let { (w, h) -> h / w.toFloat() }).apply { id = R.id.pick_table; minimumHeight = dp(if (low) 0 else 200); fill = ::fill; passes = ::passed; rests = { settled() }; tapped = ::tapped }
        name = words(22f).apply { id = R.id.pick_name; gravity = Gravity.CENTER_VERTICAL or Gravity.START; textAlignment = View.TEXT_ALIGNMENT_VIEW_START; typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL); maxLines = 1; ellipsize = TextUtils.TruncateAt.END; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 12, 22, 1, android.util.TypedValue.COMPLEX_UNIT_SP) }
        // These keep their height, so that nothing moves up or down on the way from one to the next.
        line = FrameLayout(this); choices = FrameLayout(this)
        ways = LinearLayout(this).apply { background = Look.rounded(SOFT, dp(24).toFloat()); setPadding(dp(3), dp(3), dp(3), dp(3)) }
        use = words(16f).apply { id = R.id.pick_use; typeface = android.graphics.Typeface.DEFAULT_BOLD; minHeight = dp(56); setPadding(dp(20), dp(8), dp(20), dp(8)) }
        strip = Strip(this) { i -> if (i == table.chosen && !table.busy && list.getOrNull(i)?.thing == null) counter.add() else table.go(i) }
        val scaled = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 1f, resources.displayMetrics)
        beside = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }; below = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = if (low) Gravity.CENTER_VERTICAL else Gravity.TOP
            addView(LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL
                addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(name, LinearLayout.LayoutParams(-1, (30 * scaled).toInt())); addView(line, LinearLayout.LayoutParams(-1, if (walls) maxOf(dp(48), (40 * scaled).toInt()) else (38 * scaled).toInt())) }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(beside, LinearLayout.LayoutParams(-2, -2)) }, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(24), dp(12), dp(24), 0) })
            addView(below, LinearLayout.LayoutParams(-1, dp(48)).apply { setMargins(dp(24), dp(4), dp(24), 0) })
            addView(strip, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(9); bottomMargin = dp(9) })
            addView(LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; counter.more()?.let { addView(it, LinearLayout.LayoutParams(dp(56), dp(56)).apply { marginEnd = dp(10) }) }; addView(use, LinearLayout.LayoutParams(0, -2, 1f)) }, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(24), 0, dp(24), dp(16)) })
        }
        body = ScrollView(this).apply { isFillViewport = true; id = R.id.pick_body }
        val both: View = if (low) LinearLayout(this).apply { addView(table, LinearLayout.LayoutParams(0, -1, 1f)); addView(body.apply { addView(panel) }, LinearLayout.LayoutParams(0, -1, 1f)) }
            else body.apply { addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(table, LinearLayout.LayoutParams(-1, 0, 1f)); addView(panel, LinearLayout.LayoutParams(-1, -2)) }) }
        front = both
        stage = FrameLayout(this).apply { addView(both, FrameLayout.LayoutParams(-1, -1)) }
        return FrameLayout(this).apply {
            setBackgroundColor(GROUND); addView(mist, FrameLayout.LayoutParams(-1, -1))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; val tall = android.util.TypedValue().let { theme.resolveAttribute(androidx.appcompat.R.attr.actionBarSize, it, true); android.util.TypedValue.complexToDimensionPixelSize(it.data, resources.displayMetrics) }
                addView(bar, LinearLayout.LayoutParams(-1, tall)); addView(stage, LinearLayout.LayoutParams(-1, 0, 1f))
                ViewCompat.setOnApplyWindowInsetsListener(this) { v, i -> val b = i.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()); v.setPadding(b.left, b.top, b.right, b.bottom); WindowInsetsCompat.CONSUMED }
            }, FrameLayout.LayoutParams(-1, -1))
        }
    }
    private lateinit var front: View; private lateinit var stage: FrameLayout
    internal fun words(size: Float) = TextView(this).apply { textSize = size; always(Color.WHITE); gravity = Gravity.CENTER }

    private lateinit var beside: LinearLayout; private lateinit var below: LinearLayout
    /** What can be switched is next to the name. Where that leaves too little room for it with any of them, it is below with all of them, so that nothing moves on the way from one to the next. */
    private fun arrange() {
        val r = resources.configuration; val low = r.screenHeightDp < 480 && r.screenWidthDp > r.screenHeightDp; val most = list.maxOfOrNull(counter::side) ?: 0
        val near = most == 0 || dp(r.screenWidthDp) / (if (low) 2 else 1) - dp(60) - most >= dp(110) * maxOf(1f, r.fontScale); below.visibility = if (near) View.GONE else View.VISIBLE
        val to = if (near) beside else below; if (ways.parent === to) return
        for (v in listOf(choices, ways)) (v.parent as? ViewGroup)?.removeView(v)
        to.addView(choices, LinearLayout.LayoutParams(if (near) -2 else 0, dp(48), if (near) 0f else 1f)); to.addView(ways, LinearLayout.LayoutParams(-2, dp(48)).apply { marginStart = dp(8) })
    }

    // ---- What is shown ----

    /** Looks anew at what there is. [to]: what is to be in the middle, or else what is in use. */
    internal fun renew(to: String? = now?.key, at: Int? = null) {
        list = counter.offers(); val first = list.indexOfFirst { it.key == to }.takeIf { it >= 0 } ?: at ?: list.indexOfFirst { it.inUse }.takeIf { it >= 0 } ?: list.indexOfFirst { it.thing != null }.coerceAtLeast(0)
        arrange(); table.show(list.size, first); strip.show(list.map(::tiny), table.chosen); passed(table.chosen); settled(); shelves?.let { all(true) }
    }
    /** The same one, after something about it was changed. */
    internal fun changed() { table.anew(); strip.show(list.map(::tiny), table.chosen); passed(table.chosen); settled() }

    private fun small(o: Offer) = Shelf.Entry(o.name, "pick" to counter.alike(o), inUse = o.inUse, draw = if (o.thing == null) null else { w, h -> flat(counter.picture(o, w, h, small = true), w, h) }) { }
    private fun tiny(o: Offer) = Shelf.Entry(o.name, "tiny" to counter.alike(o), inUse = o.inUse, draw = if (o.thing == null) null else { w, h -> flat(counter.tiny(o, w, h), w, h) }) { }
    private fun flat(p: Pair<Bitmap?, Bitmap?>, w: Int, h: Int) = p.let { (a, b) -> createBitmap(w, h).also { to -> val c = Canvas(to); for (x in listOfNotNull(a, b)) cover(c, x, w, h) } }
    private fun cover(c: Canvas, b: Bitmap, w: Int, h: Int) { val s = maxOf(w / b.width.toFloat(), h / b.height.toFloat()); val x = b.width * s; val y = b.height * s; c.drawBitmap(b, null, android.graphics.RectF((w - x) / 2, (h - y) / 2, (w + x) / 2, (h + y) / 2), Paint(Paint.FILTER_BITMAP_FLAG)) }

    private fun fill(p: Phone) { val o = list.getOrNull(p.at) ?: return; if (o.thing == null) return p.hollow(); val w = p.measuredWidth; val h = p.measuredHeight; Turntable.paint(p, counter.sameness(o)) { counter.picture(o, w, h) } }

    private fun passed(i: Int) {
        val o = list.getOrNull(i) ?: return; picked.key = o.key; before = o.key; strip.choose(i); name.text = o.name
        line.removeAllViews(); counter.line(o, line); choices.removeAllViews(); counter.choices(o, choices)
        table.contentDescription = listOfNotNull(o.name, str(R.string.theme_in_use).takeIf { o.inUse }).joinToString(", ")
        val w = counter.ways(o); ways.visibility = if (w == null) View.GONE else View.VISIBLE; if (w == null) ways.removeAllViews() else turnWays(w)
        val (said, can) = counter.words(o); use.text = str(said); use.isEnabled = can; use.setOnClickListener { now?.let { if (it.thing == null) counter.add() else counter.use(it) } }; dress()
        // What is behind everything, and the colour of the buttons, take a moment.
        if (o.thing == null) return
        val key = counter.sameness(o); airs[key]?.let { return air(it) }
        Turntable.later(table, { val (p, _) = counter.picture(o, 54, 96, small = true); (p?.let(::mist)) to counter.accent(o) }) { if (airs.size > 60) airs.clear(); airs[key] = it; if (!isDestroyed && now?.let { n -> n.thing != null && counter.sameness(n) == key } == true) air(it) }
    }
    private val airs = HashMap<Any, Pair<Bitmap?, Int>>(); private var aired: Bitmap? = null
    private fun air(x: Pair<Bitmap?, Int>) {
        if (x.first !== aired) { val from = mist.drawable.let { (it as? TransitionDrawable)?.getDrawable(1) ?: it ?: android.graphics.drawable.ColorDrawable(GROUND) }; aired = x.first
            val to = x.first?.let { BitmapDrawable(resources, it) } ?: android.graphics.drawable.ColorDrawable(GROUND)
            mist.setImageDrawable(TransitionDrawable(arrayOf(from, to)).apply { isCrossFadeEnabled = false; startTransition(260) }) }
        if (x.second == tone) return; tone = x.second; wear(colours(this)); bare(); now?.let { o -> dress(); line.removeAllViews(); counter.line(o, line); choices.removeAllViews(); counter.choices(o, choices); counter.ways(o)?.let(::turnWays) }
    }
    internal val accent get() = shades?.page?.accent ?: tone

    private fun dress() { val on = use.isEnabled; use.always(if (on) Look.textOn(accent) else 0xB0FFFFFF.toInt()); use.background = if (on) Look.pressable(accent, dp(28).toFloat()) else Look.rounded(SOFT, dp(28).toFloat()) }

    /** The short names, if both of them fit beside a name. */
    private fun said(w: Counter.Ways) = w.words?.let { (a, b) -> listOf(str(a), str(b)) }?.takeIf { l -> l.maxOf { waysInk.measureText(it) } <= dp(64) }
    private val waysInk by lazy { words(14f).apply { typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL) }.paint }
    internal fun wide(w: Counter.Ways) = dp(16) + (said(w)?.sumOf { (waysInk.measureText(it) + .5f).toInt() + dp(36) } ?: (2 * dp(48)))
    private fun turnWays(w: Counter.Ways) {
        ways.removeAllViews(); val said = said(w)
        for ((i, x) in listOf(w.first, w.second).withIndex()) { val (id, sign, name) = x; val on = (i == 1) == w.onSecond; val ink = if (on) Look.textOn(accent) else -1; val act = { if (!on) w.turn(i == 1) }
            val v = said?.let { l -> words(14f).apply { text = l[i]; typeface = waysInk.typeface; always(ink); setPadding(dp(18), 0, dp(18), 0); contentDescription = str(name); background = Look.pressable(if (on) accent else 0, dp(21).toFloat()); setOnClickListener { act() } } } ?: round(sign, name, if (on) accent else 0, ink, act)
            ways.addView(v.apply { this.id = id; isSelected = on }, LinearLayout.LayoutParams(if (said == null) dp(48) else -2, -1).apply { if (i == 1) marginStart = dp(2) }) }
    }
    internal fun round(sign: Int, name: Int, ground: Int, ink: Int, act: () -> Unit) = ImageView(this).apply { setImageResource(sign); imageTintList = ColorStateList.valueOf(ink); scaleType = ImageView.ScaleType.CENTER; contentDescription = str(name); androidx.appcompat.widget.TooltipCompat.setTooltipText(this, str(name)); background = Look.pressable(ground, dp(28).toFloat()); setOnClickListener { act() } }

    /** Only the one in the middle moves. */
    private fun settled() { val o = now ?: return; val m = counter.moves(o).takeIf { o.thing != null }; for (i in 0 until table.childCount) (table.getChildAt(i) as Phone).let { if (it.at != table.chosen) it.move(null, null) else it.move(m?.first, m?.second) } }

    private fun tapped() { val o = now ?: return; if (o.thing == null) counter.add() else counter.open(o) }

    // ---- All of them at once ----

    internal fun openAll() = all(true)
    private fun all(on: Boolean) {
        picked.all = on; leaves.isEnabled = on; shelves?.let(stage::removeView); shelves = null; front.visibility = if (on) View.INVISIBLE else View.VISIBLE; mist.alpha = if (on) 0f else 1f
        front.importantForAccessibility = if (on) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        if (on) {
            fun entry(i: Int) = list[i].let { o -> small(o).let { e -> Shelf.Entry(if (o.thing == null) str(counter.adds) else o.name, e.key, inUse = o.inUse, draw = e.draw) { if (o.thing == null) counter.add() else { all(false); table.go(i, quick = true) } } } }
            val (mine, ready) = list.indices.partition { list[it].mine }; val plus = Shelf.Entry(str(counter.adds), "plus", draw = null) { counter.add() }
            shelves = Shelves(this, listOfNotNull(str(counter.mine) to (mine.filter { list[it].thing != null }.map(::entry) + plus), str(counter.ready) to ready.map(::entry), counter.others()?.let { (t, l) -> str(t) to l }), accent).also { stage.addView(it, FrameLayout.LayoutParams(-1, -1)); it.alpha = 0f; it.animate().alpha(1f).setDuration(160) }
        }
        title = str(if (on) counter.all else counter.title); invalidateOptionsMenu()
    }

    override fun onCreateOptionsMenu(m: Menu): Boolean {
        title = str(if (picked.all) counter.all else counter.title); if (picked.all) return true
        m.add(R.string.see_all).setIcon(R.drawable.ic_page_drawer).setIconTintList(ColorStateList.valueOf(-1)).setShowAsActionFlags(MenuItem.SHOW_AS_ACTION_ALWAYS).setOnMenuItemClickListener { all(true); true }
        counter.menu(m, null); return true
    }
    override fun onOptionsItemSelected(i: MenuItem): Boolean = if (i.itemId == android.R.id.home) true.also { onBackPressedDispatcher.onBackPressed() } else super.onOptionsItemSelected(i)
    internal val chosen get() = now; internal val at get() = table.chosen
    /** Only whether it moves is another now. */
    internal fun turned() = settled()

    // ---- Away and back ----

    override fun onResume() {
        super.onResume(); val w = want; want = null; if (left || w != null) renew(w ?: picked.key); left = false; invalidateOptionsMenu()
        app.miralauncher.backup.Themes(App.of(this)).answered({ lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) }, ::hung)
    }
    private var left = false
    override fun onStop() { super.onStop(); left = true }
    override fun onDestroy() { if (isFinishing) { Mine.tidy(this); app.miralauncher.alive.Film.tidy(this) }; super.onDestroy() }
    internal fun hung(ok: Boolean) { if (!ok) toast(R.string.theme_wallpaper_failed) else if (!isDestroyed) renew() }
    internal fun toast(s: Int) = toast(App.of(this).str(s))
    internal fun toast(s: String) = Toast.makeText(applicationContext, s, Toast.LENGTH_SHORT).show()
    /** Any other app may be missing, or may not want to be opened. */
    internal fun start(i: Intent) = try { startActivity(i) } catch (_: android.content.ActivityNotFoundException) { toast(R.string.no_app_opens) } catch (_: SecurityException) { toast(R.string.no_app_opens) }

    internal val photo = registerForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) when (val c = counter) { is PickWallpaper -> c.photo(uri); is PickTheme -> c.picture(uri) } }
    internal val film = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? -> if (uri != null) (counter as? PickWallpaper)?.film(uri) }

    companion object {
        private const val EXTRA_WALLS = "walls"; private const val EXTRA_BACK = "back"
        internal const val GROUND = 0xFF12151C.toInt(); internal const val BAR = 0xFF232732.toInt(); internal const val SOFT = 0x2EFFFFFF
        /** What was in the middle last, for the way back from the home screen. */
        private var before: String? = null
        /** What was just added elsewhere, to be shown next. */
        internal var want: String? = null
        fun intent(c: Context, walls: Boolean, back: Boolean = false) = Intent(c, PickActivity::class.java).putExtra(EXTRA_WALLS, walls).putExtra(EXTRA_BACK, back)

        /** A picture of which only the colours are left, and dark enough for white words. */
        internal fun mist(b: Bitmap): Bitmap {
            val w = 18; val h = 32; var px = IntArray(w * h); b.copy(Bitmap.Config.ARGB_8888, false).scale(w, h).getPixels(px, 0, w, 0, 0, w, h)
            repeat(3) { val to = IntArray(w * h)
                for (y in 0 until h) for (x in 0 until w) { var r = 0; var g = 0; var bl = 0; for (j in -1..1) for (i in -1..1) { val p = px[(y + j).coerceIn(0, h - 1) * w + (x + i).coerceIn(0, w - 1)]; r += Color.red(p); g += Color.green(p); bl += Color.blue(p) }; to[y * w + x] = Color.rgb(r / 9, g / 9, bl / 9) }
                px = to }
            for (i in px.indices) px[i] = ColorUtils.blendARGB(px[i], Color.BLACK, .62f).let { p -> val l = ColorUtils.calculateLuminance(p); if (l > .09) ColorUtils.blendARGB(p, Color.BLACK, .3f) else p }
            return createBitmap(w, h).also { it.setPixels(px, 0, w, 0, 0, w, h) }.scale(w * 6, h * 6)
        }
    }
}
