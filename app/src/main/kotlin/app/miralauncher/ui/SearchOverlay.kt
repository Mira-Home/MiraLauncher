package app.miralauncher.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.Gravity
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.miralauncher.R
import app.miralauncher.Report
import app.miralauncher.online.Online
import app.miralauncher.online.Suggest
import app.miralauncher.apps.AppEntry
import app.miralauncher.apps.Quick
import app.miralauncher.model.Engine
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.model.Prefs
import app.miralauncher.settings.Shades
import app.miralauncher.str

/**
 * What every search field asks of the keyboard: to leave the results in sight, where on a phone on its side many keyboards take the
 * whole screen, and not to learn from what is typed if so set. Not every keyboard listens.
 */
fun searchKeyboard(p: Prefs) = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN or
    if (p[P.searchPrivate]) EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING else 0

/** Full-screen search over apps, app shortcuts, contacts, events, sums and the web. Nothing typed is sent anywhere until a web result is tapped. */
@SuppressLint("ViewConstructor")
class SearchOverlay(private val l: LauncherActivity) : LinearLayout(l) {
    private val prefs = l.app.prefs
    private val bg = l.look.search
    /** The same as it is seen, on what lies behind it. */
    private val ground = l.look.seen(bg, l.ground())
    private val fg = Look.textOn(ground)
    private val tone = Look.tone(ground)
    /** The line under the tab that is open, and what stands where the next letter goes. */
    internal val accent = Shades.accent(l, ground)
    /** What is found ends well before the round corners of the window. */
    private val results = LinearLayout(l).apply { orientation = VERTICAL; setPadding(0, 0, 0, dp(14)) }
    private var tab = prefs[P.searchTab]
    /** Those from the last time, until they have been read again. Nothing waits for that. */
    private var shortcuts = if (prefs[P.searchShortcuts]) l.app.apps.quicks else emptyList()
    /** How often each shortcut was opened. */
    private val opened by lazy {
        l.app.store.usage.entries.filter { it.key.startsWith("shortcut:") }.mapNotNull { (k, v) -> (Launchable.parse(k) as? Launchable.Shortcut)?.let { Triple(it.pkg, it.id, it.profile) to v.count } }.groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }
    }
    /** The app for the phone's settings. Finding it is a question to Android, so it is asked once, not for each letter. */
    private val phone by lazy { Intent(android.provider.Settings.ACTION_SETTINGS).resolveActivity(l.packageManager)?.packageName?.let { p -> l.app.apps.all.firstOrNull { it.component.packageName == p } } }
    private val quickly by lazy { Actions.quickly(l) }
    /** What fits best. */
    private var first: AppEntry? = null
    private var events = emptyList<Event>()
    /** What Enter would open, if its name goes on where the typing stopped. Shown faintly behind the text. */
    private var rest = ""
    val field: EditText = @SuppressLint("AppCompatCustomView") object : TextField(l) {
        init { textAlignment = View.TEXT_ALIGNMENT_VIEW_START }
        private val faint = android.graphics.Paint()
        override fun onDraw(c: android.graphics.Canvas) {
            super.onDraw(c)
            val at = layout ?: return
            if (rest.isEmpty() || rtl || selectionEnd != length()) return
            faint.set(paint); faint.color = fg and 0x66FFFFFF
            val x = compoundPaddingLeft + at.getPrimaryHorizontal(length())
            if (scrollX == 0 && x + faint.measureText(rest) < width - compoundPaddingRight) c.drawText(rest, x, (extendedPaddingTop + at.getLineBaseline(0) + (height - extendedPaddingTop - extendedPaddingBottom - at.height) / 2).toFloat(), faint)
        }
    }.apply {
        hint = str(R.string.search); setSingleLine(); textSize = 18f; setTextColor(fg); setHintTextColor(fg and 0x80FFFFFF.toInt())
        if (android.os.Build.VERSION.SDK_INT >= 29) { textCursorDrawable = textCursorDrawable?.mutate()?.apply { setTint(accent) }; for (h in listOfNotNull(textSelectHandle, textSelectHandleLeft, textSelectHandleRight)) h.mutate().setTint(accent) }
        highlightColor = accent and 0x66FFFFFF
        background = if (prefs[P.searchWindow]) null else l.look.patch(bg, tone and 0x14FFFFFF, dp(26).toFloat()); setPaddingRelative(dp(20), 0, dp(56), 0)
        imeOptions = EditorInfo.IME_ACTION_SEARCH or searchKeyboard(prefs)
    }

    private val panel = LinearLayout(l).apply { orientation = VERTICAL }
    private val cards = prefs[P.searchCards]
    /** With cards, results of the same kind share one, a shade away from what is behind it. */
    private val cardColor = androidx.core.graphics.ColorUtils.blendARGB(bg, tone, .07f)
    /** Without a colour of its own, as the window behind it may be of glass. */
    private fun clear(radius: Int = 0) = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(fg and 0x33FFFFFF), null, Look.rounded(android.graphics.Color.WHITE, dp(radius).toFloat()))
    /** Empties the field, or opens the app store while there is nothing to empty. */
    private val end = android.widget.ImageView(l).apply { id = R.id.search_end; scaleType = android.widget.ImageView.ScaleType.CENTER; background = clear(24); imageTintList = android.content.res.ColorStateList.valueOf(fg) }
    private var kind = ""
    private var card: LinearLayout? = null
    /** Adds a result. It goes on the last card if that is of the same [of]. */
    private fun put(of: String, v: android.view.View) {
        if (!cards) return results.addView(v, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { if (of == APPS || of == FOLDERS) setMargins(dp(SIDE), 0, dp(SIDE), 0) })
        val on = card?.takeIf { kind == of && results.indexOfChild(it) == results.childCount - 1 } ?: sheet()
        kind = of; card = on; on.addView(v, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }
    /** A place for results of one kind: a card, if they are to have one. */
    private fun sheet() = LinearLayout(l).apply {
        orientation = VERTICAL; if (cards) { background = l.look.patch(bg, cardColor, dp(16).toFloat()); clipToOutline = true }
        results.addView(this, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { if (cards) setMargins(dp(12), dp(4), dp(12), dp(4)) })
    }

    /** The pictures at the start of the rows, and whether one of them is an icon. */
    private val firsts = ArrayList<android.view.View>()
    private var large = false
    /** Next to an icon, signs and logos take as much room as that does, so that all words line up. On their own they need none. */
    private fun align() { if (large) firsts.forEach { it.layoutParams.width = dp(ICON) } }

    init {
        orientation = VERTICAL; isClickable = true
        if (prefs[P.searchWindow]) {
            clipToPadding = false // the shadow of the window goes on under the bars
            setOnClickListener { l.closeSearch() }
            panel.background = l.look.panel(bg, dp(prefs[P.searchRadius]).toFloat()); panel.elevation = dp(8).toFloat(); panel.isClickable = true; panel.clipToOutline = true
            super.addView(panel, -1, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { setMargins(dp(8), dp(8), dp(8), dp(8)) })
        } else { setBackgroundColor(bg); super.addView(panel, -1, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)) }
        panel.addView(android.widget.FrameLayout(l).apply {
            addView(field, android.widget.FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            addView(end, android.widget.FrameLayout.LayoutParams(dp(48), dp(48), Gravity.END or Gravity.CENTER_VERTICAL).apply { marginEnd = dp(4) })
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(52)).apply { if (prefs[P.searchWindow]) setMargins(0, dp(4), 0, dp(2)) else setMargins(dp(12), dp(10), dp(12), dp(6)) })
        panel.addView(ScrollView(l).apply { addView(results) }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable) = show(s.toString().trim())
        })
        field.setOnEditorActionListener { _, _, _ ->
            val q = field.text.toString().trim()
            if (q.isNotEmpty()) (l.app.apps.matching(q).firstOrNull()?.let { l.actions.open(it.target) } ?: l.actions.webSearch(q))
            true
        }
        show("")
        warm.execute {
            l.app.apps.all.forEach { it.names }
            if (prefs[P.searchShortcuts]) l.app.apps.readQuicks().let { l.runOnUiThread { arrived(it) } }
        }
        if (Event.allowed(l, prefs)) Event.coming(l) { events = it; val q = field.text.toString().trim(); if (it.isNotEmpty() && q.isNotEmpty() && isAttachedToWindow) show(q) }
    }

    /** Shortcuts have been read. What is on the screen is only made anew if that changes it. */
    private fun arrived(now: List<Quick>) {
        val q = field.text.toString().trim()
        fun seen(all: List<Quick>) = all.filter { of(it, first) || Match.score(it.name, q) >= FITS }.map { it.key }
        val same = q.isEmpty() || seen(now) == seen(shortcuts)
        shortcuts = now; if (!same && isAttachedToWindow && !leaving) show(q)
    }
    private fun of(s: Quick, e: AppEntry?) = e != null && s.pkg == e.component.packageName && s.profile == e.profile

    private var leaving = false

    /** The window comes down from the edge of the screen. Without a window it rises a little as it fades in. */
    fun arrive() {
        val ms = l.look.ms(COMING); if (ms == 0L) return
        alpha = 0f; panel.translationY = away()
        animate().alpha(1f).setDuration(ms * 2 / 3).start()
        panel.animate().translationY(0f).setDuration(ms).setInterpolator(android.view.animation.DecelerateInterpolator(2f)).start()
    }

    /** The way back, a little quicker. What is on its way out takes no more touches. */
    fun leave(gone: () -> Unit) {
        val ms = l.look.ms(GOING); if (ms == 0L) return gone()
        leaving = true; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        panel.animate().translationY(away()).setDuration(ms).setInterpolator(android.view.animation.AccelerateInterpolator()).start()
        animate().alpha(0f).setDuration(ms).withEndAction(gone).start()
    }
    private fun away() = if (prefs[P.searchWindow]) -dp(56).toFloat() else dp(24).toFloat()
    override fun dispatchTouchEvent(e: android.view.MotionEvent) = !leaving && super.dispatchTouchEvent(e)

    private fun show(q: String) {
        val began = android.os.SystemClock.uptimeMillis(); fill(q)
        // For the problem report. A letter should not take this long.
        if (android.os.SystemClock.uptimeMillis() - began > SLOW) Report.took("Searching", began)
    }

    private fun fill(q: String) {
        results.removeAllViews(); firsts.clear(); large = false; card = null
        end.setImageResource(if (q.isEmpty()) R.drawable.ic_store else R.drawable.ic_remove); end.contentDescription = str(if (q.isEmpty()) R.string.app_store else R.string.clear_search)
        end.setOnClickListener { if (field.text.isEmpty()) l.actions.openStore() else field.setText("") }
        end.setOnLongClickListener { field.text.isEmpty().also { if (it) l.actions.storeSearch("", true) } }
        val found = if (q.isEmpty()) emptyList() else l.app.apps.matching(q); first = found.firstOrNull()
        val typed = field.text.toString()
        rest = found.firstOrNull()?.let { listOf(it.inSearch(prefs), it.original, it.label) }?.firstOrNull { it.startsWith(typed, true) }?.drop(typed.length).orEmpty(); field.invalidate()
        if (q.isEmpty()) return idle()
        if (prefs[P.searchCalculator]) Calculator.eval(q)?.let { v -> answer("= ", Calculator.format(v)) }
        if (prefs[P.searchUnits]) Units.convert(q)?.let { answer("$q = ", it) }
        if (prefs[P.searchParcels]) Parcels.find(q)?.let { (who, url) -> row("PARCEL", str(R.string.track_parcel, who), q, null, R.drawable.ic_box) { l.actions.open(Launchable.Launch(Intent(Intent.ACTION_VIEW, Uri.parse(url)), "")) } }
        chips = emptyList(); found.firstOrNull()?.let(::best)
        grid(found.drop(1).take(prefs.drawerColumns(l) * if (prefs[P.searchOneRow]) 1 else 2))
        if (android.util.Patterns.WEB_URL.matcher(q).matches()) row("ADDRESS", str(R.string.open_address, q), "", null, R.drawable.ic_globe) {
            l.actions.open(Launchable.Launch(Intent(Intent.ACTION_VIEW, Uri.parse(if (q.startsWith("http://", true) || q.startsWith("https://", true)) q else "https://$q")), ""))
        }
        val home = l.app.store.items.filter { it.type == ItemType.FOLDER && it.link == 0L }
            .map { it to Match.score(it.title, q) }.filter { it.second >= FITS }.sortedByDescending { it.second }
            // A link, so that dragging it out of the results shows the same folder in one more place.
            .map { (f, _) -> Item(type = ItemType.FOLDER, title = f.title, container = 0, link = f.id) }
        icons(FOLDERS, (home + l.drawerFolders(q)).take(prefs.drawerColumns(l)))
        val more = shortcuts.filter { it !in chips }.map { it to Match.score(it.name, q) }.filter { it.second >= FITS }
        more.sortedWith(compareBy({ -(opened[Triple(it.first.pkg, it.first.info.id, it.first.profile)] ?: 0) }, { -it.second })).take(4).forEach { (s, _) ->
            val t = s.target; val from = l.app.apps.all.firstOrNull { it.component.packageName == t.pkg }?.inSearch(prefs).orEmpty()
            row("SHORTCUTS", Match.bold(t.label, q), from, l.app.icons.of(t)) { l.actions.open(t) }
        }
        if (prefs[P.searchPhone]) PhoneSettings.find(l, q).filter { x -> Match.Name(x.name(l)).whole.let { n -> (more.map { it.first } + chips).none { it.name.whole == n } } }.take(3).forEach { x ->
            row("SETTINGS", Match.bold(x.name(l), q), phone?.inSearch(prefs).orEmpty(), phone?.let(l.app.icons::of), R.drawable.ic_settings) { l.actions.open(Launchable.Launch(x.intent(), "")) }
        }
        contacts(q)
        if (q.length > 1) events.filter { Match.score(it.title, q) >= FITS || Match.score(it.place, q) >= FITS }.take(4).forEach { e ->
            row("EVENTS", Match.bold(e.title, q), e.about(l), null, R.drawable.ic_clock) { l.actions.open(Launchable.Launch(e.open(), "")) }
        }
        val here = quickly; val by = prefs[P.searchProvider]; val own = Engine.all(prefs); val mine = own.firstOrNull { it.key == by }
        val web = mine?.name ?: Actions.PROVIDERS[by]?.first ?: here[by].orEmpty(); val chosen = prefs[P.searchMore]
        val quick = l.app.apps.all.firstOrNull { it.component.packageName == Actions.QUICK_APP }?.let(l.app.icons::of)
        // The store is at the end of the line for the web. All other places are below it.
        val store = if ("STORE" !in chosen) emptyList() else listOf(Place(str(R.string.search_for, str(R.string.app_store), q), opener("STORE", l.actions.store("")), R.drawable.ic_store, { l.actions.storeSearch(q, true) }) { l.actions.storeSearch(q) })
        row("WEB", if (web.isEmpty()) str(R.string.search_web_for, q) else str(R.string.search_query, q), web, if (by == Actions.QUICK) quick else mine?.let(::iconOf), sign = logo(by).takeIf { it != 0 } ?: R.drawable.ic_search, ends = store) { l.actions.webSearch(q) }
        suggestions(q, mine?.suggest ?: Suggest.ADDRESSES[by].orEmpty())
        val others = here.filterKeys { it in chosen }.map { (k, name) -> Place(name, quick) { l.actions.searchMore(k, q) } } +
            Actions.MORE.filterKeys { it in chosen }.map { (k, x) -> Place(x.first, opener(k, Intent(Intent.ACTION_VIEW, Uri.parse(x.second))), logo(k)) { l.actions.searchMore(k, q) } } +
            own.filter { it !== mine }.map { e -> Place(e.name, iconOf(e), R.drawable.ic_globe) { l.actions.open(Launchable.Launch(Intent(Intent.ACTION_VIEW, Uri.parse(e.address(q))), "")) } }
        if (others.isNotEmpty()) with(others)
        align()
    }

    private var guesses = emptyList<String>()
    private var asking: Runnable? = null
    /** What the engine for the web suggests, below its line. Only if the user has agreed to that for this engine. */
    private fun suggestions(q: String, at: String) {
        asking?.let(::removeCallbacks); asking = null
        if (at.isEmpty() || !Suggest.worth(q) || !Online.SUGGEST.allowed(l, Suggest.host(at)) || Parcels.find(q) != null) return
        val box = LinearLayout(l).apply { orientation = VERTICAL }; put("WEB", box)
        fun fill() {
            box.removeAllViews()
            for (g in guesses.take(GUESSES)) box.addView(line(Match.bold(g, q), "", null, R.drawable.ic_search) { l.actions.webSearch(g) }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            align()
        }
        // Those from one letter ago stay while they fit, so that nothing flickers.
        guesses = guesses.filter { it.startsWith(q, true) && !it.equals(q, true) }; fill()
        asking = Runnable { Suggest.ask(l.applicationContext, at, q) { r -> if (box.isAttachedToWindow && field.text.toString().trim() == q) { guesses = r; fill() } } }.also { postDelayed(it, PAUSE) }
    }

    /** The icon the user chose for it, or that of the app that opens its address. */
    private fun iconOf(e: Engine): Bitmap? = e.icon?.let(l.app.icons::picked) ?: opener(e.url, Intent(Intent.ACTION_VIEW, Uri.parse(e.url)))

    /** Another place to search: the icon of the app that opens it, or a [sign]. [hold] is for a long press. */
    private data class Place(val name: String, val icon: Bitmap?, val sign: Int = 0, val hold: (() -> Unit)? = null, val act: () -> Unit)

    private fun logo(k: String) = Actions.LOGOS[k]?.first ?: 0
    /** A logo has its own colour, unless it could not be seen here. */
    private fun colorOf(sign: Int) = Actions.LOGOS.values.firstOrNull { it.first == sign }?.second?.takeIf { it != 0 && androidx.core.graphics.ColorUtils.calculateContrast(it, ground or 0xFF000000.toInt()) >= 3 } ?: fg

    private fun drawn(sign: Int) = androidx.core.content.ContextCompat.getDrawable(l, sign)!!.mutate().apply { setTint(colorOf(sign)) }

    private val openers = HashMap<String, Bitmap?>()
    private fun by(x: Intent) = x.resolveActivity(l.packageManager)?.packageName
    private val browser by lazy { by(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))) }
    /** The icon of the app that Android would open [i] with. None if that is the browser, which says nothing about the place, or if Android would ask. */
    private fun opener(key: String, i: Intent): Bitmap? = openers.getOrPut(key) {
        by(i)?.takeIf { it != browser }?.let { p -> l.app.apps.all.firstOrNull { it.component.packageName == p } }?.let(l.app.icons::of)
    }

    /** The shortcuts of the app that fits best, which are shown along with it. */
    private var chips = emptyList<Quick>()
    /** What fits best has a place of its own, with what else can be done with it. */
    private fun best(e: AppEntry) {
        chips = shortcuts.filter { of(it, e) }.sortedBy { it.info.rank }.take(4)
        val i = Item(target = e.target, title = e.label, container = 0, profile = e.profile)
        results.addView(LinearLayout(l).apply {
            id = R.id.search_best; orientation = VERTICAL; background = l.look.patch(bg, tone and 0x1AFFFFFF, dp(20).toFloat()); setPadding(dp(4), dp(8), dp(4), dp(8))
            addView(LinearLayout(l).apply {
                addView(l.iconFor(i, CellStyle(l, prefs, P.drawerCell, ground, big = true), true).apply { label = e.inSearch(prefs) }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                addView(android.widget.ImageView(l).apply {
                    setImageResource(R.drawable.ic_info); imageTintList = android.content.res.ColorStateList.valueOf(fg); scaleType = android.widget.ImageView.ScaleType.CENTER; background = clear(24)
                    contentDescription = str(R.string.menu_app_info); setOnClickListener { l.actions.appInfo(e.target) }
                }, LayoutParams(dp(48), dp(48)))
            })
            if (chips.isNotEmpty()) addView(side(chips.map { it.target.let { t -> Triple(t.label, l.app.icons.of(t)?.let(l.app.icons::image)) { l.actions.open(t) } } }, 4))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { setMargins(dp(12), dp(4), dp(12), dp(8)) })
    }

    /** Other places to search, side by side. */
    private fun with(places: List<Place>) {
        results.addView(TextView(l).apply { text = str(R.string.search_with); textSize = 13f; setTextColor(fg); alpha = .7f; setPadding(dp(20), dp(12), dp(20), dp(6)) })
        results.addView(side(places.map { Triple(it.name, it.icon?.let { b -> BitmapDrawable(resources, b) } ?: it.sign.takeIf { s -> s != 0 }?.let(::drawn), it.act) }, 16))
    }

    private fun side(all: List<Triple<String, android.graphics.drawable.Drawable?, () -> Unit>>, below: Int) = android.widget.HorizontalScrollView(l).apply {
        isHorizontalScrollBarEnabled = false; clipToPadding = false; setPaddingRelative(dp(if (below < 16) 8 else 16), 0, dp(16), dp(below))
        addView(LinearLayout(l).apply {
            for ((name, icon, act) in all) addView(TextView(l).apply {
                text = name; textSize = 15f; setTextColor(fg); gravity = Gravity.CENTER; setPadding(dp(16), 0, dp(16), 0); compoundDrawablePadding = dp(8)
                icon?.let { setCompoundDrawablesRelative(it.apply { val s = dp(if (it is BitmapDrawable) 24 else 18); setBounds(0, 0, s, s) }, null, null, null) }
                background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(fg and 0x33FFFFFF), l.look.patch(bg, tone and 0x14FFFFFF, dp(20).toFloat()), Look.rounded(android.graphics.Color.WHITE, dp(20).toFloat())); setOnClickListener { act() }
            }, LayoutParams(LayoutParams.WRAP_CONTENT, dp(44)).apply { marginEnd = dp(8) })
        })
    }

    private fun answer(before: String, s: String) = row("ANSWER", before + s, str(R.string.tap_to_copy), null, R.drawable.ic_hash) {
        l.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText(str(R.string.copied_label), s))
    }

    /** With nothing typed: apps you are likely to want. */
    private fun idle() {
        if ("SEARCH" in prefs[P.cardPlaces]) results.addView(CardsView(l, ground))
        lately()
        val tabs = linkedMapOf("FREQUENT" to str(R.string.tab_frequent), "RECENT" to str(R.string.tab_recent), "NEW" to str(R.string.tab_new))
        if (tab !in tabs) return
        results.addView(LinearLayout(l).apply {
            for ((k, name) in tabs) addView(TextView(l).apply {
                text = name; textSize = 14f; gravity = Gravity.CENTER; setTextColor(fg); alpha = if (k == tab) 1f else .55f; paint.isFakeBoldText = k == tab
                background = if (k == tab) android.graphics.drawable.LayerDrawable(arrayOf(clear(), Look.rounded(accent, 0f))).apply { setLayerGravity(1, Gravity.BOTTOM or Gravity.FILL_HORIZONTAL); setLayerHeight(1, dp(3)) } else clear()
                isSelected = k == tab; setOnClickListener { tab = k; show("") }
            }, LayoutParams(0, dp(44), 1f))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { setMargins(dp(SIDE), 0, dp(SIDE), dp(8)) })
        val n = prefs.drawerColumns(l) * prefs[P.searchTabRows].coerceAtLeast(1)
        val apps = when (tab) { "RECENT" -> l.app.apps.recent(n); "NEW" -> l.app.apps.newest(n); else -> l.app.apps.frequent(n) }
        if (apps.isEmpty()) results.addView(TextView(l).apply { text = str(R.string.nothing_opened); setTextColor(fg); alpha = .7f; gravity = Gravity.CENTER; setPadding(dp(24), dp(32), dp(24), 0) })
        grid(apps)
    }

    /** The last searches, if the user wants them kept. */
    private fun lately() {
        val all = if (prefs[P.searchHistory]) Searches.all(l) else emptyList(); if (all.isEmpty()) return
        results.addView(LinearLayout(l).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(l).apply { text = str(R.string.recent_searches); textSize = 13f; setTextColor(fg); alpha = .7f }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(20) })
            addView(android.widget.ImageView(l).apply {
                setImageResource(R.drawable.ic_remove); imageTintList = android.content.res.ColorStateList.valueOf(fg); scaleType = android.widget.ImageView.ScaleType.CENTER; background = clear(22)
                contentDescription = str(R.string.forget_searches); setOnClickListener { Searches.forget(l); show("") }
            }, LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(8) })
        })
        results.addView(side(all.map { q -> Triple(q, null) { field.setText(q); field.setSelection(field.length()) } }, 12))
    }

    /** What was typed is being looked for elsewhere. */
    fun used() { if (prefs[P.searchHistory] && !leaving) Searches.add(l, field.text.toString()) }

    private fun grid(apps: List<AppEntry>) = icons(APPS, apps.map { Item(target = it.target, title = it.label, container = 0, profile = it.profile) })

    private fun icons(of: String, items: List<Item>) {
        val cols = prefs.drawerColumns(l)
        val style = CellStyle(l, prefs, P.drawerCell, ground)
        for (line in items.chunked(cols)) put(of, LinearLayout(l).apply {
            weightSum = cols.toFloat()
            line.forEach { addView(l.iconFor(it, style).apply { l.nameInSearch(it)?.let { n -> label = n } }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)) }
        })
    }

    /** One result. All have their picture or [sign] in one column, so that the words line up. */
    private fun row(of: String, title: CharSequence, sub: String, icon: Bitmap?, sign: Int = 0, ends: List<Place> = emptyList(), act: () -> Unit) = put(of, line(title, sub, icon, sign, ends, act))
    private fun line(title: CharSequence, sub: String, icon: Bitmap?, sign: Int = 0, ends: List<Place> = emptyList(), act: () -> Unit) = LinearLayout(l).apply {
        gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(if (icon != null) 64 else if (sub.isEmpty()) 46 else 54); setPaddingRelative(dp(if (cards) 12 else 20), dp(if (ends.isEmpty()) 6 else 3), dp(if (ends.isEmpty()) 20 else 12), dp(if (ends.isEmpty()) 6 else 3))
        background = clear(); setOnClickListener { act() }
        fun picture(b: Bitmap?, s: Int) = android.widget.ImageView(l).apply {
            if (b != null) setImageDrawable(l.app.icons.image(b)) else { setImageDrawable(drawn(s)); scaleType = android.widget.ImageView.ScaleType.CENTER }
        }
        // An icon is as large as an app, so that both are as easy to make out and to hit. A sign or a logo is small.
        if (icon != null) large = true
        if (icon != null || sign != 0) addView(picture(icon, sign).also { firsts += it }, dp(if (icon != null) ICON else 24).let { LayoutParams(it, it) }.apply { marginEnd = dp(14) })
        addView(LinearLayout(l).apply {
            orientation = VERTICAL
            addView(TextView(l).apply { textAlignment = View.TEXT_ALIGNMENT_VIEW_START; text = title; textSize = 17f; setTextColor(fg); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            if (sub.isNotEmpty()) addView(TextView(l).apply { textAlignment = View.TEXT_ALIGNMENT_VIEW_START; text = sub; textSize = 14f; setTextColor(fg); alpha = .7f })
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        for (e in ends) addView(picture(e.icon, e.sign).apply {
            if (e.icon != null) setPadding(dp(9), dp(9), dp(9), dp(9)); background = clear(24); contentDescription = e.name
            setOnClickListener { e.act() }; e.hold?.let { h -> setOnLongClickListener { h(); true } }
        }, LayoutParams(dp(48), dp(48)))
    }

    private var people = emptyList<Person>()
    /** Their photos, for as long as this search is open. */
    private val photos = android.util.LruCache<android.net.Uri, Bitmap>(16)
    private val blank by lazy { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888) }
    /** They are looked up while the rest is already there, and have a place kept for them that takes no room until somebody is found. */
    private fun contacts(q: String) {
        if (q.length < 2 || !Person.allowed(l, prefs)) return
        val box = sheet()
        fun fill() {
            box.removeAllViews(); box.visibility = if (people.isEmpty()) GONE else VISIBLE
            for (p in people) {
                val photo = p.picture?.let { photos[it] ?: blank }
                box.addView(line(Match.bold(p.name, q), str(R.string.contact), photo, R.drawable.ic_person) { l.actions.open(Launchable.Launch(p.open(), "")) }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
                // The name is there at once. The photo comes into the place kept for it.
                if (photo === blank) (firsts.last() as android.widget.ImageView).let { v -> Person.photo(l, q, p.picture!!, photos) { b -> if (b != null) v.setImageDrawable(l.app.icons.image(b)) else { v.setImageDrawable(drawn(R.drawable.ic_person)); v.scaleType = android.widget.ImageView.ScaleType.CENTER } } }
            }
            align()
        }
        // As with suggestions: who still fits stays while the others are looked up.
        people = people.filter { Match.score(it.name, q) >= FITS }
        Person.find(l, q) { r -> if (box.isAttachedToWindow) { people = r; fill() } }; fill()
    }

    private companion object {
        val warm: java.util.concurrent.Executor = java.util.concurrent.Executors.newSingleThreadExecutor()
        /** Room at the sides of the tabs and icons. */
        const val SIDE = 12
        const val ICON = 46
        const val GUESSES = 4
        /** Milliseconds without a new letter before anything is asked. */
        const val PAUSE = 250L
        /** From here on a name fits well enough for what is listed below the apps. */
        const val FITS = 60
        /** Milliseconds that somebody who types would notice. */
        const val SLOW = 100
        const val APPS = "APPS"; const val FOLDERS = "FOLDERS"
        /** Milliseconds at the usual speed of animations. */
        const val COMING = 240
        const val GOING = 160
    }
}
