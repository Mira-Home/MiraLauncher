package app.miralauncher.settings

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.os.Bundle
import android.util.LruCache
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.viewModels
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModel
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.icons.IconShapes
import app.miralauncher.icons.Icons
import app.miralauncher.icons.Looks
import app.miralauncher.icons.Studio
import app.miralauncher.model.P
import app.miralauncher.model.Pref
import app.miralauncher.model.Prefs
import app.miralauncher.model.Shapes
import app.miralauncher.str
import app.miralauncher.ui.Look
import app.miralauncher.ui.dp

/** Where the user is in the studio. It stays when the phone is turned. */
internal class AtBench : ViewModel() { var tab = 0; var layers = false; var corner = -1; var begun = false }

/** Icons of the user's own design, with a preview above and everything that can be changed about them in tabs below, from the shape at the back to the filter in front. What is changed here is what icons look like from then on. */
class IconStudio : ShadedActivity() {
    private val at by viewModels<AtBench>()
    private val app get() = App.of(this); private val past get() = Past.of(app)
    private var tone = Shades.ORANGE
    override fun colours(c: Context): Shades { tone = Shades.accent(c, PAGE); return Shades(Ink(PAGE, Color.WHITE, tone), Ink(PickActivity.BAR, Color.WHITE, tone)) }

    /** What a finger is moving just now, and is not set yet. */
    private var over: Map<String, Any?> = emptyMap()
    private val p get() = if (over.isEmpty()) app.prefs else Prefs(this, over)

    private lateinit var bits: Bits; private lateinit var scene: IconScene; private lateinit var tabs: TabBar; private lateinit var panel: LinearLayout; private lateinit var body: ScrollView; private lateinit var head: LinearLayout
    private lateinit var said: TextView; private lateinit var column: LinearLayout; private lateinit var ways: LinearLayout; private lateinit var back: ImageView; private lateinit var forth: ImageView
    private val apps by lazy { (app.apps.frequent(12) + app.apps.visible()).distinctBy { it.key }.take(8) }

    /** The settings that each tab is about. */
    private class Part(val name: Int, val sign: Int, val prefs: List<Pref<*>>)
    private val all = listOf(
        Part(R.string.bench_start, R.drawable.ic_star, emptyList()),
        Part(R.string.bench_shape, 0, listOf(P.iconShape) + P.iconDials.values + P.corners + P.cornerSizes + P.iconShaping.run { counts.values + listOf(depth, turn, tip, pebble) }),
        Part(R.string.background, 0, listOf(P.studioTile, P.iconTile, P.studioGlass, P.studioDense, P.studioBlur, P.studioBend, P.studioShine) + P.iconTiles),
        Part(R.string.studio_texture, 0, listOf(P.studioTexture, P.studioTextureOn, P.studioGrain, P.studioStrength)),
        Part(R.string.studio_symbol, 0, listOf(P.studioInk, P.iconGlyph, P.studioLines, P.studioLine, P.studioSize, P.studioRelief, P.studioDepth)),
        Part(R.string.studio_edge, 0, listOf(P.studioEdge, P.studioEdgeWidth, P.studioEdgeColor)),
        Part(R.string.bench_filter, 0, listOf(P.studioFilter, P.studioFilterOn, P.studioMuch)),
    )

    override fun onCreate(state: Bundle?) {
        super.onCreate(state); bits = Bits(this, tone)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION") if (Build.VERSION.SDK_INT < 35) { window.statusBarColor = 0; window.navigationBarColor = 0 }
        WindowInsetsControllerCompat(window, window.decorView).run { isAppearanceLightStatusBars = false; isAppearanceLightNavigationBars = false }
        app.icons.refresh(); if (!at.begun) { at.begun = true; at.tab = intent.getIntExtra(EXTRA_TAB, 0).coerceIn(all.indices); if (intent.getBooleanExtra(EXTRA_GOES_ON, false)) past.note() else past.begin() }
        setContentView(page()); title = str(R.string.icon_studio); show(at.tab)
        Paper.look(this) { if (!isDestroyed) { scene.hang(); again() } }
    }
    override fun onResume() { super.onResume(); app.icons.held = true }
    override fun onPause() { app.icons.held = false; super.onPause() }
    override fun onStart() { super.onStart(); past.follow(steps) }
    override fun onStop() { past.leave(steps); super.onStop() }
    override fun onDestroy() { turn++; over = emptyMap(); super.onDestroy() }
    private val steps: () -> Unit = { again() }

    // ---- The page ----

    private fun page(): View {
        val r = resources.configuration; val low = r.screenHeightDp < 480 && r.screenWidthDp > r.screenHeightDp
        back = bits.round(R.drawable.ic_undo, R.string.undo) { past.undo() }; forth = bits.round(R.drawable.ic_redo, R.string.redo) { past.redo() }
        val bar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), 0, dp(4), 0)
            addView(bits.round(R.drawable.ic_back, androidx.appcompat.R.string.abc_action_bar_up_description) { onBackPressedDispatcher.onBackPressed() }, LinearLayout.LayoutParams(dp(48), dp(48)))
            addView(bits.words(20f).apply { text = str(R.string.icon_studio); gravity = Gravity.CENTER_VERTICAL or Gravity.START; maxLines = 1; ViewCompat.setAccessibilityHeading(this, true)
                androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 12, 20, 1, android.util.TypedValue.COMPLEX_UNIT_SP); setPaddingRelative(dp(8), 0, dp(4), 0) }, LinearLayout.LayoutParams(0, -1, 1f))
            addView(back.apply { id = R.id.bench_undo }, LinearLayout.LayoutParams(dp(48), dp(48))); addView(forth.apply { id = R.id.bench_redo }, LinearLayout.LayoutParams(dp(48), dp(48)))
            addView(bits.round(R.drawable.ic_more, R.string.more) {}.apply { id = R.id.bench_more; setOnClickListener { more(it) } }, LinearLayout.LayoutParams(dp(48), dp(48)))
        }
        scene = IconScene(this, bits).apply { id = R.id.bench_scene; contentDescription = str(R.string.preview); names = apps.map { it.label }; icons = arrayOfNulls(apps.size); layers = at.layers }
        tabs = TabBar(this, bits, all.map { str(it.name) }) { show(it) }.apply { id = R.id.bench_tabs }
        head = LinearLayout(this).apply { gravity = Gravity.CENTER }
        panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), 0, dp(8), dp(16)) }
        body = ScrollView(this).apply { id = R.id.bench_panel; addView(panel); isFillViewport = true }
        val under = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Bits.GROUND); setPadding(0, dp(8), 0, 0); addView(body, LinearLayout.LayoutParams(-1, 0, 1f)) }
        val high = tabHeight(); val deep = (r.screenHeightDp * .37f).coerceAtLeast(216f)
        val both = if (low) LinearLayout(this).apply {
            addView(stage(), LinearLayout.LayoutParams(0, -1, 1f).apply { setMargins(dp(12), dp(4), dp(12), dp(12)) })
            addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(tabs, LinearLayout.LayoutParams(-1, high)); addView(under, LinearLayout.LayoutParams(-1, 0, 1f)) }, LinearLayout.LayoutParams(0, -1, 1.2f))
        } else LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; addView(stage(), LinearLayout.LayoutParams(-1, 0, 1f).apply { setMargins(dp(16), 0, dp(16), dp(8)) })
            addView(tabs, LinearLayout.LayoutParams(-1, high)); addView(under, LinearLayout.LayoutParams(-1, dp(deep)))
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(PAGE); addView(bar, LinearLayout.LayoutParams(-1, dp(56))); addView(both, LinearLayout.LayoutParams(-1, 0, 1f))
            ViewCompat.setOnApplyWindowInsetsListener(this) { v, i -> val b = i.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()); v.setPadding(b.left, b.top, b.right, 0); under.setPadding(0, 0, 0, b.bottom); under.layoutParams = under.layoutParams.apply { if (!low) height = dp(deep) + b.bottom }; WindowInsetsCompat.CONSUMED }
        }
    }
    private fun dp(f: Float) = (f * resources.displayMetrics.density).toInt()
    /** Large text needs more. */
    private fun tabHeight() = dp(40) + (bits.words(12f).run { paint.fontMetricsInt.run { bottom - top } }) + dp(4)

    private fun stage() = FrameLayout(this).apply {
        addView(scene, FrameLayout.LayoutParams(-1, -1))
        column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS } // the tabs say the same
        addView(column, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.TOP).apply { topMargin = dp(72); marginEnd = dp(12) })
        ways = LinearLayout(context).apply { background = Look.rounded(DARK, dp(24).toFloat()); setPadding(dp(3), dp(3), dp(3), dp(3)) }
        said = bits.words(13f).apply { androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 10, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP); setShadowLayer(dp(2).toFloat(), 0f, dp(1).toFloat(), 0xB0000000.toInt()) }
        addView(LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL
            addView(ways, LinearLayout.LayoutParams(-2, -2)); addView(said, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginStart = dp(8); marginEnd = dp(8) }); addView(compare(), LinearLayout.LayoutParams(-2, -2)) }, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(dp(12), 0, dp(12), dp(8)) })
        scene.addOnLayoutChangeListener { _, _, t, _, b, _, ot, _, ob -> if (b - t != ob - ot) column.post { layered() } }
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility") // who cannot hold it gets the same from a tap
    private fun compare() = LinearLayout(this).apply {
        id = R.id.bench_compare; orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; contentDescription = str(R.string.bench_compare_about)
        addView(ImageView(context).apply { setImageResource(R.drawable.ic_compare); scaleType = ImageView.ScaleType.CENTER; background = Look.pressable(DARK, dp(20).toFloat()); isDuplicateParentStateEnabled = true }, LinearLayout.LayoutParams(dp(48), dp(40)))
        addView(bits.words(12f).apply { text = str(R.string.bench_compare); maxLines = 1; setPadding(0, dp(2), 0, 0); setShadowLayer(dp(2).toFloat(), 0f, dp(1).toFloat(), 0xB0000000.toInt()) }, LinearLayout.LayoutParams(-2, -2))
        setOnTouchListener { v, e -> when (e.actionMasked) { MotionEvent.ACTION_DOWN -> { v.isPressed = true; before(true) }; MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { v.isPressed = false; before(false) } }; true }
        setOnClickListener { before(true); removeCallbacks(away); postDelayed(away, 2000) }
    }
    private val away = Runnable { before(false) }
    private fun before(on: Boolean) { if (on == was) return; was = on; draw() }
    private var was = false

    private fun layered() {
        val open = at.layers; scene.layers = open; scene.chosen = at.tab - 1; column.visibility = if (open && scene.columned) View.VISIBLE else View.GONE
        ways.removeAllViews(); for ((name, on) in listOf(R.string.icons to !open, R.string.bench_layers to open)) ways.addView(bits.words(14f, if (on) Look.textOn(tone) else Color.WHITE).apply {
            id = if (name == R.string.icons) R.id.bench_icons else R.id.bench_layers; text = str(name); minHeight = dp(42); setPadding(dp(16), dp(4), dp(16), dp(4)); isSelected = on; accessibilityDelegate = OneOf(on); background = Look.pressable(if (on) tone else 0, dp(21).toFloat())
            setOnClickListener { if (!on) { at.layers = name != R.string.icons; layered(); draw() } } }, LinearLayout.LayoutParams(-2, -2))
        column.removeAllViews(); for (i in all.indices.reversed()) if (i > 0) column.addView(bits.words(12f, if (i == at.tab) Look.textOn(tone) else Color.WHITE).apply {
            text = str(all[i].name); id = LAYERS[i - 1]; gravity = Gravity.CENTER_VERTICAL; maxLines = 1; setPaddingRelative(dp(8), 0, dp(12), 0); compoundDrawablePadding = dp(6); background = Look.pressable(if (i == at.tab) tone else DARK, dp(16).toFloat())
            pictures[i]?.let { d -> d.constantState?.newDrawable(resources)?.let { it.setBounds(0, 0, dp(18), dp(18)); setCompoundDrawablesRelative(it, null, null, null) } }; setOnClickListener { show(i) } }, LinearLayout.LayoutParams(-1, minOf(dp(32), scene.step - dp(3))).apply { bottomMargin = scene.step - height })
        (column.layoutParams as FrameLayout.LayoutParams).let { if (it.topMargin != scene.above) { it.topMargin = scene.above; column.requestLayout() } }
    }

    private fun more(v: View) = PopupMenu(this, v).apply {
        menu.add(R.string.save_this_look).setOnMenuItemClickListener { SaveLook.ask(this@IconStudio, { }) { _, _ -> }; true }
        menu.add(R.string.undo_all).setEnabled(past.canReset).setOnMenuItemClickListener { past.reset(); true }
    }.show()

    // ---- What is seen ----

    private var turn = 0
    /** What the icons in sight are drawn for, and whether their layers are asked for as well. */
    private var shown: List<Any?>? = null; private var parts = false
    private var busy = false; private var newer = false
    private fun draw() {
        // What is under a finger changes faster than icons are drawn. The ones being drawn are seen first, and then only the newest.
        if (busy && over.isNotEmpty()) { newer = true; return }
        val now = if (was) Prefs(this, past.before) else p; val parted = over.isEmpty() && !was || at.layers
        val like = all.flatMap { it.prefs }.map { now[it] } + now[P.iconStyle] + now[P.monochrome] + now[P.iconPack] + Paper.now?.id
        if (like == shown && (parts || !parted)) return
        val other = like != shown; if (other) { parts = false; newer = false; turn++ }; shown = like; val mine = turn; val old = { turn != mine }
        if (other) { busy = true; app.icons.under(now, apps, old, { if (!old()) { busy = false; if (newer) { newer = false; draw() } } }) { i, b -> scene.icons[i] = b; scene.invalidate() } }
        val s = app.icons.size.toFloat(); val m = s * Icons.MARGIN; scene.size = s; scene.shape = IconShapes.path(now.shape(P.iconShape), s - 2 * m).apply { offset(m, m) }; scene.invalidate()
        // While a finger moves something, the tabs can wait.
        if (parted) parts = true
        if (parted) app.icons.inParts(asDesign(now), apps, old) { l -> scene.parts = l; scene.empty = asDesign(now).let { x -> setOfNotNull(Studio.Part.TEXTURE.takeIf { x[P.studioTexture] == "NONE" }, Studio.Part.EDGE.takeIf { x[P.studioEdge] == "NONE" }, Studio.Part.FILTER.takeIf { x[P.studioFilter] == "NONE" }) }; scene.invalidate(); if (over.isEmpty() && !was) picture(l) }
    }
    /** An icon that is as the app has it consists of one piece. */
    private fun asDesign(x: Prefs) = if (x[P.iconStyle] == Icons.STUDIO) x else Prefs(this, (if (x === app.prefs) emptyMap() else over) + began(x).mapKeys { it.key.key })

    private val pictures = HashMap<Int, Drawable>()
    private fun picture(l: Map<Studio.Part, Bitmap>) {
        pictures[1] = Outline(app.prefs.shape(P.iconShape)); for ((i, x) in listOf(2 to Studio.Part.TILE, 3 to Studio.Part.TEXTURE, 4 to Studio.Part.SYMBOL, 5 to Studio.Part.EDGE, 6 to Studio.Part.FILTER)) l[x]?.let { b ->
            val d = BitmapDrawable(resources, b); pictures[i] = if (x == Studio.Part.SYMBOL || x == Studio.Part.EDGE) LayerDrawable(arrayOf(Look.rounded(0xFF45414F.toInt(), dp(8).toFloat()).apply { if (x == Studio.Part.EDGE) setStroke(dp(3), 0xFF625D6E.toInt()) }, d)) else d }
        for ((i, t) in tabs.all.withIndex()) if (i == 0) t.picture.run { setImageResource(R.drawable.ic_star); imageTintList = android.content.res.ColorStateList.valueOf(if (at.tab == 0) tone else Color.WHITE) } else t.picture.setImageDrawable(pictures[i])
        if (at.layers) layered()
    }

    // ---- What is set ----

    /** What a design begins with that did not exist before the user changed something: what icons look like already. */
    private fun began(x: Prefs): Map<Pref<*>, Any> {
        val usual = P.studio.associateWith<Pref<*>, Any> { it.default }
        val like = when (x[P.iconStyle]) { "LIQUID" -> Looks.CLEAR; "GLASS" -> Looks.SMOKY; "GLASS_COLOR" -> Looks.COLORED; else -> null }
        return usual + (like?.settings ?: when {
            x[P.iconStyle] == "GLYPH" -> mapOf(P.studioTile to if (x[P.iconManyTiles]) "MANY" else "COLOR", P.studioInk to "COLOR")
            x[P.iconStyle] == "THEMED" || x[P.monochrome] -> app.icons.tones().let { (tile, ink) -> mapOf(P.studioTile to "COLOR", P.iconTile to tile, P.studioInk to "COLOR", P.iconGlyph to ink) }
            else -> mapOf(P.studioTile to "KEEP")
        }) + mapOf(P.iconStyle to Icons.STUDIO, P.monochrome to false)
    }

    /** Takes [what] over. If not [done], a finger is still moving it, and it is only shown. */
    private fun set(vararg what: Pair<Pref<*>, Any>, done: Boolean = true, design: Boolean = true) {
        val set = (if (design && app.prefs[P.iconStyle] != Icons.STUDIO) began(app.prefs) else emptyMap()) + what
        if (!done) { over = over + set.mapKeys { it.key.key }; return draw() }
        over = emptyMap(); val shape = set[P.iconShape]; app.prefs.putAll(set.filterKeys { it !== P.iconShape }.mapKeys { it.key.key }, clearFirst = false); if (shape != null) app.prefs[P.iconShape] = shape as String
        past.note(); again()
    }
    private val fresh = Runnable { if (!isDestroyed) { draw(); fill() } }
    /** Shows everything as it is now, once, whatever it was that changed. */
    private fun again() { window.decorView.run { removeCallbacks(fresh); post(fresh) } }

    private fun show(i: Int) { val other = i != at.tab; at.tab = i; tabs.choose(i); if (other) body.scrollTo(0, 0); layered(); tabs.all[0].picture.imageTintList = android.content.res.ColorStateList.valueOf(if (i == 0) tone else Color.WHITE); again() }

    private fun differs(x: Part) = Prefs(this, past.before).let { b -> x.prefs.any { app.prefs[it] != b[it] } }
    private fun fill() {
        for ((v, can) in listOf(back to past.canUndo, forth to past.canRedo)) { v.isEnabled = can; v.alpha = if (can) 1f else .35f }
        all.forEachIndexed { i, x -> tabs.changed(i, i > 0 && differs(x)) }
        head.removeAllViews(); val x = all[at.tab]
        if (at.tab == 0 && all.any(::differs) || at.tab > 0 && differs(x)) {
            head.addView(bits.words(13f, Bits.DIM).apply { text = str(R.string.bench_changed) }, LinearLayout.LayoutParams(-2, -2))
            head.addView(bits.words(13f, tone).apply { id = R.id.bench_reset; text = str(R.string.reset); minHeight = dp(40); minWidth = dp(48); setPadding(dp(12), 0, dp(12), 0); background = Look.pressable(0, dp(20).toFloat()); setOnClickListener { val b = Prefs(this@IconStudio, past.before); if (at.tab == 0) past.reset() else set(*x.prefs.map { it to b[it] }.toTypedArray(), design = false) } }, LinearLayout.LayoutParams(-2, -2))
        }
        val y = body.scrollY; panel.removeAllViews(); said.text = if (at.tab == 1) str(names().firstOrNull { it.first == family(p[P.iconShape]) }?.second ?: R.string.shape_default) else ""; said.maxLines = if (' ' in said.text) 2 else 1 // a single word is never broken
        when (at.tab) { 0 -> start(); 1 -> shape(); 2 -> ground(); 3 -> texture(); 4 -> symbol(); 5 -> edge(); 6 -> filter() }
        // It comes last, so that nothing moves when it does, and no room is kept for it before.
        if (head.childCount > 0) put(head, 12)
        body.post { body.scrollTo(0, y) }
    }
    private fun put(v: View, above: Int = 8) = panel.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = if (panel.childCount == 0) 0 else dp(above) })

    // ---- Pictures of what can be chosen ----

    private val made = LruCache<String, Bitmap>(120); private val last = HashMap<String, Bitmap>()
    /** What is being drawn already, and where it is to be seen. */
    private val coming = HashMap<String, ImageView?>()
    /** An app with each choice, and all else as it is now. Until they are drawn, those from before stay. */
    private fun choices(list: List<Triple<String, String, Studio.Design?>>, on: String?, act: (String) -> Unit) {
        val shape = app.prefs.shape(P.iconShape); val tab = at.tab; val views = arrayOfNulls<ImageView>(list.size); fun key(d: Studio.Design?) = "$shape $d ${Paper.now?.id}"
        put(bits.tiles(list.map { (id, name, d) -> Bits.Tile(name, id == on, (made[key(d)] ?: last["$tab $id"])?.let { BitmapDrawable(resources, it) }) { act(id) } }, 5) { i, v -> views[i] = v })
        val lack = list.indices.filter { list[it].third != null && made[key(list[it].third)] == null }; val anew = lack.filter { key(list[it].third) !in coming }
        for (i in lack) coming[key(list[i].third)] = views[i]
        if (anew.isNotEmpty()) app.icons.inDesigns(apps, anew.map { list[it].third!! }) { n, b -> val i = anew[n]; val k = key(list[i].third); made.put(k, b); last["$tab ${list[i].first}"] = b; coming.remove(k)?.setImageBitmap(b) }
    }
    private fun now() = Studio.design { x -> began.takeIf { app.prefs[P.iconStyle] != Icons.STUDIO }?.get(x) ?: app.prefs[x] }
    private val began get() = began(app.prefs)

    private fun start() {
        val looks = Looks.entries.filter { it != Looks.WALLPAPER || Paper.now?.picture != null }; val own = app.prefs[P.iconStyle] == Icons.STUDIO
        val on = if (own) looks.firstOrNull { it.on(app.prefs) }?.name else if (app.prefs[P.iconStyle] == "NORMAL" && !app.prefs[P.monochrome]) AS_IS else null
        choices(listOf(Triple(SURPRISE, str(R.string.studio_surprise), null), Triple(AS_IS, str(R.string.bench_as_apps), Studio.design { if (it === P.studioTile) "KEEP" else it.default })) + looks.map { Triple(it.name, str(it.title), it.design()) }, on) { id ->
            when (id) {
                SURPRISE -> { past.note(); app.prefs.putAll(mapOf(P.iconStyle.key to Icons.STUDIO, P.monochrome.key to false), clearFirst = false); Looks.surprise(app.prefs); past.note(); again() }
                AS_IS -> set(P.iconStyle to "NORMAL", P.monochrome to false, design = false)
                else -> set(*(P.studio.associateWith<Pref<*>, Any> { it.default } + Looks.valueOf(id).settings).toList().toTypedArray())
            }
        }
        ((panel.getChildAt(0) as Grid).getChildAt(0) as LinearLayout).getChildAt(0).let { (it as ImageView).run { scaleType = ImageView.ScaleType.CENTER; setImageResource(R.drawable.ic_dice); imageTintList = android.content.res.ColorStateList.valueOf(tone); background = Look.rounded(Bits.SOFT, dp(14).toFloat()) } }
    }

    // ---- Shape ----

    private fun names() = listOf("SQUIRCLE" to R.string.shape_squircle, "CIRCLE" to R.string.shape_circle, "ROUNDED" to R.string.shape_square, "TEARDROP" to R.string.shape_teardrop, "CYLINDER" to R.string.shape_cylinder, "POLYGON" to R.string.shape_polygon, "STAR" to R.string.shape_star,
        "FLOWER" to R.string.shape_flower, "PEBBLE" to R.string.shape_pebble, "VESSEL" to R.string.shape_vessel, "CROP" to R.string.shape_crop, "CUSTOM" to R.string.bench_custom, "DEFAULT" to R.string.shape_default) + if (app.prefs[P.iconPack].isEmpty()) emptyList() else listOf("PACK" to R.string.shape_pack)
    /** Some of the shapes in the settings are one that can be adjusted here. */
    private fun family(name: String) = if (name == "SQUARE") "ROUNDED" else if (name in SIDES) "POLYGON" else name

    private fun shape() {
        val set = app.prefs[P.iconShape]; val kind = family(set); val more = P.iconShaping
        put(bits.tiles(names().map { (n, name) -> Bits.Tile(str(name), n == kind, if (n == "PACK") getDrawable(R.drawable.ic_pages)!!.mutate().apply { setTint(Bits.DIM) } else Outline(if (n == kind) app.prefs.shape(P.iconShape) else Prefs(this, mapOf(P.iconShape.key to n)).shape(P.iconShape), hollow = n == "DEFAULT")) { at.corner = -1; if (n != kind) set(P.iconShape to n, design = false) } }, 7, size = 34, named = false), 0)
        // One with a fixed number of sides becomes the polygon of as many as soon as anything about it is changed.
        val same: Map<Pref<*>, Any> = if (set == kind) emptyMap() else if (kind == "ROUNDED") mapOf(P.iconShape to kind, P.iconDials.getValue(kind) to 5) else SIDES.getValue(set).let { (n, turn) -> mapOf(P.iconShape to kind, more.counts.getValue(kind) to n, more.turn to turn, P.iconDials.getValue(kind) to app.prefs[P.iconDials.getValue(set)]) }
        fun level(x: Pref<Int>, name: Int, unit: String = "%", step: Int = 1, range: IntRange = x.range!!) = Bits.Level(str(name), (same[x] ?: app.prefs[x]) as Int, range.first, range.last, unit, step) { v, done -> set(*(same + (x to v)).toList().toTypedArray(), done = done, design = false) }
        if (kind == "CUSTOM") return corners(::level)
        put(bits.levels(listOfNotNull(
            more.counts[kind]?.let { level(it, when (kind) { "FLOWER" -> R.string.bench_petals; "STAR" -> R.string.shape_points; "VESSEL" -> R.string.bench_bars; else -> R.string.shape_sides }, "") },
            if (kind == "STAR") level(more.depth, R.string.bench_depth) else null, if (kind == "PEBBLE") level(more.pebble, R.string.bench_variation) else null,
            P.iconDials[kind]?.let { level(it, if (kind == "FLOWER") R.string.bench_depth else R.string.corners, range = Shapes.dials.getValue(kind).let { d -> d.low..d.high }) },
            if (kind in Shapes.turns) level(more.turn, R.string.fit_turn, "°") else null)))
        if (kind == "TEARDROP") put(bits.tiles(CORNERS.mapIndexed { i, n -> Bits.Tile(str(n), app.prefs[more.tip] == i, Corner(i, tone)) { set(more.tip to i, design = false) } }, 5, size = 30, named = false))
    }
    private fun corners(level: (Pref<Int>, Int, String, Int, IntRange) -> Bits.Level) {
        val one = at.corner; val which = if (one < 0) P.corners.indices.toList() else listOf(one)
        put(bits.tiles(listOf(Bits.Tile(str(R.string.bench_all_corners), one < 0, Corner(-1, tone)) { at.corner = -1; again() }) + CORNERS.mapIndexed { i, n -> Bits.Tile(str(n), one == i, Corner(i, tone)) { at.corner = i; again() } }, 5, size = 30, named = false))
        val kinds = Shapes.corners.zip(listOf(R.string.shape_circle, R.string.shape_squircle, R.string.shape_rounded, R.string.shape_square, R.string.shape_cut, R.string.shape_scoop))
        put(bits.tiles(kinds.map { (k, n) -> Bits.Tile(str(n), which.all { app.prefs[P.corners[it]] == k }, Outline("CORNERS=" + P.corners.indices.joinToString(",") { if (it in which) k else app.prefs[P.corners[it]] })) { set(*which.map { P.corners[it] to k }.toTypedArray(), design = false) } }, 6, size = 34, least = 54))
        val dial = P.iconDials.getValue("CUSTOM"); val size = P.cornerSizes[which[0]]; val now = app.prefs[size].takeIf { it > 0 } ?: app.prefs[dial]
        put(bits.levels(listOf(Bits.Level(str(R.string.corner_size), now, 5, 100) { v, done -> set(*which.map { P.cornerSizes[it] to v }.toTypedArray(), done = done, design = false) }, level(P.iconShaping.turn, R.string.fit_turn, "°", 1, 0..180))))
    }

    // ---- The layers ----

    private fun ground() {
        val d = now(); val glass = Studio.glassy(d); val on = if (glass) GLASS else d.tile; val plain = d.copy(glass = false)
        choices(listOf("SAME" to R.string.bench_as_app, "COLOR" to R.string.icon_style_glyph, "MANY" to R.string.studio_many, "OWN" to R.string.bench_main, "DEEP" to R.string.bench_dark, "PALE" to R.string.bench_light).map { (k, n) -> Triple(k, str(n), plain.copy(tile = k)) } +
            Triple(GLASS, str(R.string.theme_glass), if (glass) d else d.copy(tile = "SAME", glass = true, dense = 65)) + Triple("NONE", str(R.string.none), plain.copy(tile = "NONE")) + Triple("KEEP", str(R.string.bench_whole), plain.copy(tile = "KEEP")), on) { k ->
            if (k == GLASS) { if (!glass) set(P.studioGlass to true, P.studioTile to "SAME", P.studioDense to 65) } else set(P.studioTile to k, P.studioGlass to false)
        }
        if (glass) {
            val kind = if (d.tile != "COLOR") "COLORED" else if (d.dense < 35 && d.tileColor == Color.WHITE) "CLEAR" else if (d.tileColor == SMOKE) "SMOKY" else "COLORED"
            put(bits.pills(listOf(Bits.Pill(str(R.string.sky_clear), kind == "CLEAR") { set(P.studioTile to "COLOR", P.iconTile to Color.WHITE, P.studioDense to 15) }, Bits.Pill(str(R.string.bench_smoky), kind == "SMOKY") { set(P.studioTile to "COLOR", P.iconTile to SMOKE, P.studioDense to 65) },
                Bits.Pill(str(R.string.bench_colored), kind == "COLORED") { set(P.studioTile to "SAME", P.studioDense to 65) })))
            val real = Build.VERSION.SDK_INT >= 33 && Paper.now?.picture != null // glass can only bend what Mira knows
            put(bits.levels(listOfNotNull(Bits.Level(str(R.string.bench_see), 100 - d.dense, 5, 95) { v, done -> set(P.studioDense to 100 - v, done = done) }, level(P.studioBlur, R.string.bench_blur).takeIf { real }, level(P.studioBend, R.string.bench_bend).takeIf { real }, level(P.studioShine, R.string.bench_shine))))
            if (kind == "COLORED") put(bits.colors(str(R.string.icon_tile), if (d.tile == "COLOR") d.tileColor else 0, Color.GRAY) { c -> if (c == 0) set(P.studioTile to "SAME") else set(P.studioTile to "COLOR", P.iconTile to c) })
        } else if (d.tile == "COLOR") put(bits.colors(str(R.string.icon_tile), d.tileColor) { set(P.iconTile to it) })
        else if (d.tile == "MANY") put(LinearLayout(this).apply { gravity = Gravity.CENTER; P.iconTiles.forEachIndexed { i, x -> addView(View(context).apply { background = Look.pressable(app.prefs[x], dp(18).toFloat()); contentDescription = str(R.string.icon_many_n, i + 1)
            setOnClickListener { Pickers.color(context, str(R.string.icon_many_n, i + 1), app.prefs[x]) { c -> set(x to c) } } }, LinearLayout.LayoutParams(dp(44), dp(44)).apply { setMargins(dp(4), 0, dp(4), 0) }) } })
    }
    private fun level(x: Pref<Int>, name: Int, low: Int = x.range?.first ?: 0, high: Int = x.range?.last ?: 100, unit: String = "%", also: Array<Pair<Pref<*>, Any>> = emptyArray()) = Bits.Level(str(name), now(x), low, high, unit) { v, done -> set(*also, x to v, done = done) }
    private fun now(x: Pref<Int>): Int = (if (app.prefs[P.iconStyle] != Icons.STUDIO) began[x] as? Int else null) ?: app.prefs[x]
    private fun places(x: Pref<String>, on: String) = bits.pills(listOf("BOTH" to R.string.studio_both, "TILE" to R.string.studio_only_tile, "SYMBOL" to R.string.studio_only_symbol).map { (k, n) -> Bits.Pill(str(n), k == on) { set(x to k) } })

    private fun texture() {
        val d = now()
        choices(listOf("NONE" to R.string.none, "PAPER" to R.string.look_paper, "LEATHER" to R.string.look_leather, "FABRIC" to R.string.studio_fabric, "WOOD" to R.string.look_wood, "METAL" to R.string.look_metal, "STONE" to R.string.look_stone).let { l -> if (Paper.now?.picture != null || d.texture == "WALLPAPER") l + ("WALLPAPER" to R.string.menu_wallpaper) else l }
            .map { (k, n) -> Triple(k, str(n), d.copy(texture = k)) }, d.texture) { set(P.studioTexture to it) }
        if (d.texture == "NONE") return
        put(bits.levels(listOf(level(P.studioStrength, R.string.studio_strength), level(P.studioGrain, R.string.studio_grain)))); if (d.tile != "KEEP") put(places(P.studioTextureOn, d.textureOn))
    }

    private fun symbol() {
        // An icon in one piece has no symbol of its own. It gets one as soon as something about that is changed.
        val kept = now().tile == "KEEP"; val d = now().let { if (kept) it.copy(tile = "SAME") else it }; val also: Array<Pair<Pref<*>, Any>> = if (kept) arrayOf(P.studioTile to "SAME") else emptyArray()
        choices(listOf("OWN" to R.string.studio_own_colors, "MAIN" to R.string.bench_main, "COLOR" to R.string.icon_style_glyph, "TILE" to R.string.studio_like_tile).map { (k, n) -> Triple(k, str(n), d.copy(ink = k)) }, d.ink.takeIf { !kept }) { set(*also, P.studioInk to it) }
        if (!kept && (d.ink == "COLOR" || d.tile == "NONE" && d.ink == "TILE")) put(bits.colors(str(R.string.icon_glyph), d.inkColor) { set(P.iconGlyph to it) })
        put(bits.pills(listOf("FLAT" to R.string.studio_flat, "RAISED" to R.string.studio_raised, "CARVED" to R.string.studio_carved, "GLOW" to R.string.studio_glow).map { (k, n) -> Bits.Pill(str(n), k == d.relief) { set(*also, P.studioRelief to k) } }))
        put(bits.levels(listOfNotNull(level(P.studioSize, R.string.bench_size, 50, 160, also = also), if (d.relief != "FLAT") level(P.studioDepth, R.string.bench_depth, also = also) else null, if (d.lines) level(P.studioLine, R.string.outline_width, 2, 16, "", also) else null)))
        put(bits.pills(listOf(Bits.Pill(str(R.string.studio_lines), d.lines, toggle = true) { set(*also, P.studioLines to !d.lines) })))
    }

    private fun edge() {
        val d = now(); choices(listOf("NONE" to R.string.none, "LINE" to R.string.studio_line, "GLOW" to R.string.studio_glow).map { (k, n) -> Triple(k, str(n), d.copy(edge = k)) }, d.edge) { set(P.studioEdge to it) }
        if (d.edge == "NONE") return
        put(bits.levels(listOf(level(P.studioEdgeWidth, R.string.outline_width, 1, 12, "")))); put(bits.colors(str(R.string.outline_colour), d.edgeColor, d.inkColor) { set(P.studioEdgeColor to it) })
    }

    private fun filter() {
        val d = now(); val names = listOf(R.string.none, R.string.filter_pastel, R.string.filter_vivid, R.string.filter_mono, R.string.filter_invert, R.string.look_vintage, R.string.filter_sunset, R.string.filter_forest, R.string.filter_ice, R.string.filter_candy)
        choices(Studio.FILTERS.zip(names).map { (k, n) -> Triple(k, str(n), d.copy(filter = k)) }, d.filter) { set(P.studioFilter to it) }
        if (d.filter == "NONE") return
        put(bits.levels(listOf(level(P.studioMuch, R.string.studio_strength)))); if (d.tile != "KEEP") put(places(P.studioFilterOn, d.filterOn))
    }

    /** A square of which one corner is meant, or all of them. */
    private class Corner(private val at: Int, private val accent: Int) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        override fun draw(c: Canvas) {
            val b = bounds; val s = b.width() * .74f; val x = b.exactCenterX(); val y = b.exactCenterY(); val h = s / 2; val arm = s * .36f; p.strokeWidth = s / 9
            for (i in 0..3) { val on = at < 0 || i == at; p.color = if (on) accent else 0xFF8B8797.toInt(); c.save(); c.rotate(90f * i, x, y)
                c.drawPath(Path().apply { moveTo(x - h, y - h + arm); lineTo(x - h, y - h + arm * .6f); quadTo(x - h, y - h, x - h + arm * .6f, y - h); lineTo(x - h + arm, y - h) }, p); c.restore() }
        }
        override fun setAlpha(a: Int) { p.alpha = a }
        override fun setColorFilter(f: ColorFilter?) { p.colorFilter = f }
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** A shape in one color. */
    private class Outline(private val shape: String, private val hollow: Boolean = false) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD8D9E2.toInt() }; private val path = Path()
        override fun onBoundsChange(b: android.graphics.Rect) { path.rewind(); val s = minOf(b.width(), b.height()).toFloat(); val line = s / 14; p.strokeWidth = line; p.style = if (hollow) Paint.Style.STROKE else Paint.Style.FILL; val in2 = if (hollow) line else 0f
            path.addPath(IconShapes.path(shape, s - in2), b.exactCenterX() - (s - in2) / 2, b.exactCenterY() - (s - in2) / 2) }
        override fun draw(c: Canvas) = c.drawPath(path, p)
        override fun setAlpha(a: Int) { p.alpha = a }
        override fun setColorFilter(f: ColorFilter?) { p.colorFilter = f }
        override fun getConstantState() = object : ConstantState() { override fun newDrawable() = Outline(shape, hollow); override fun getChangingConfigurations() = 0 }
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    companion object {
        private const val EXTRA_TAB = "tab"; private const val EXTRA_GOES_ON = "goes on"; private const val PAGE = 0xFF100F1A.toInt(); private const val DARK = 0xD0141320.toInt(); private const val SMOKE = 0xFF5E6066.toInt()
        private const val SURPRISE = "surprise"; private const val AS_IS = "as it is"; private const val GLASS = "glass"
        private val CORNERS = listOf(R.string.top_left, R.string.top_right, R.string.bottom_right, R.string.bottom_left)
        private val LAYERS = listOf(R.id.bench_layer_1, R.id.bench_layer_2, R.id.bench_layer_3, R.id.bench_layer_4, R.id.bench_layer_5, R.id.bench_layer_6)
        /** How many sides they have, and how far they are turned. */
        private val SIDES = mapOf("PENTAGON" to (5 to 0), "HEXAGON" to (6 to 30), "HEPTAGON" to (7 to 0), "OCTAGON" to (8 to 23), "HEXAGON_TALL" to (6 to 0))
        fun intent(c: Context, tab: Int = 0, goesOn: Boolean = false) = Intent(c, IconStudio::class.java).putExtra(EXTRA_TAB, tab).putExtra(EXTRA_GOES_ON, goesOn)
        /** What can be found on each tab. */
        val words: Map<Int, List<Int>> = linkedMapOf(R.string.bench_start to listOf(R.string.studio_surprise) + Looks.entries.map { it.title },
            R.string.bench_shape to listOf(R.string.icon_shape, R.string.corners, R.string.corner_size, R.string.fit_turn),
            R.string.background to listOf(R.string.background, R.string.icon_tile, R.string.studio_many, R.string.theme_glass, R.string.bench_see, R.string.bench_blur, R.string.bench_bend, R.string.bench_shine),
            R.string.studio_texture to listOf(R.string.studio_texture, R.string.studio_grain, R.string.studio_strength),
            R.string.studio_symbol to listOf(R.string.studio_symbol, R.string.icon_glyph, R.string.studio_size, R.string.studio_lines, R.string.studio_relief, R.string.studio_depth),
            R.string.studio_edge to listOf(R.string.studio_edge, R.string.outline_width, R.string.outline_colour), R.string.bench_filter to listOf(R.string.studio_filter))
    }
}
