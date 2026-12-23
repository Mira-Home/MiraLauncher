package app.miralauncher.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.provider.ContactsContract
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.miralauncher.R
import app.miralauncher.apps.AppEntry
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.model.Prefs
import app.miralauncher.str

/** Asks the keyboard not to learn from what is typed. Not every keyboard listens. */
fun privateKeyboard(p: Prefs) = if (p[P.searchPrivate]) EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING else 0

/** Full-screen search over apps, app shortcuts, contacts, events, sums and the web. Nothing typed is sent anywhere until a web result is tapped. */
@SuppressLint("ViewConstructor")
class SearchOverlay(private val l: LauncherActivity) : LinearLayout(l) {
    private val prefs = l.app.prefs
    private val bg = l.look.search
    private val fg = Look.textOn(bg)
    private val results = LinearLayout(l).apply { orientation = VERTICAL }
    private var tab = prefs[P.searchTab]
    private val shortcuts by lazy {
        if (!prefs[P.searchShortcuts]) emptyList() else l.app.apps.launcherApps.profiles.flatMap { u -> l.app.apps.profileOf(u).let { p -> l.app.apps.shortcuts(null, p).map { it to p } } }
    }
    private var events = emptyList<Event>()
    /** What Enter would open, if its name goes on where the typing stopped. Shown faintly behind the text. */
    private var rest = ""
    val field: EditText = @SuppressLint("AppCompatCustomView") object : EditText(l) {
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
        background = Look.rounded(fg and 0x14FFFFFF, dp(26).toFloat()); setPadding(dp(22), 0, dp(22), 0)
        imeOptions = EditorInfo.IME_ACTION_SEARCH or privateKeyboard(prefs)
    }

    private val panel = LinearLayout(l).apply { orientation = VERTICAL }
    private val cards = prefs[P.searchCards]
    /** With cards, every result has one of its own, a shade away from what is behind it. */
    private val cardColor = androidx.core.graphics.ColorUtils.blendARGB(bg, fg, .07f)
    private fun back() = if (cards) Look.pressable(cardColor, dp(16).toFloat()) else Look.pressable(bg, 0f)
    private fun room() = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { if (cards) setMargins(dp(12), dp(4), dp(12), dp(4)) }

    init {
        orientation = VERTICAL; isClickable = true
        if (prefs[P.searchWindow]) {
            setBackgroundColor(0x66000000); setOnClickListener { l.closeSearch() }
            panel.background = l.look.panel(bg, dp(24).toFloat()); panel.elevation = dp(8).toFloat(); panel.isClickable = true; panel.clipToOutline = true
            super.addView(panel, -1, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { setMargins(dp(12), dp(12), dp(12), dp(12)) })
        } else { setBackgroundColor(bg); super.addView(panel, -1, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)) }
        panel.addView(field, LayoutParams(LayoutParams.MATCH_PARENT, dp(52)).apply { setMargins(dp(12), dp(10), dp(12), dp(6)) })
        panel.addView(ScrollView(l).apply { addView(results) }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable) = show(s.toString().trim())
        })
        field.setOnEditorActionListener { _, _, _ ->
            val q = field.text.toString().trim()
            if (q.isNotEmpty()) (Match.apps(l.app.apps.searchable(), q).firstOrNull()?.let { l.actions.open(it.target) } ?: l.actions.webSearch(q))
            true
        }
        show("")
        if (Event.allowed(l, prefs)) Event.coming(l) { events = it; val q = field.text.toString().trim(); if (it.isNotEmpty() && q.isNotEmpty() && isAttachedToWindow) show(q) }
    }

    private fun show(q: String) {
        results.removeAllViews()
        val found = if (q.isEmpty()) emptyList() else Match.apps(l.app.apps.searchable(), q)
        val typed = field.text.toString()
        rest = found.firstOrNull()?.let { listOf(it.original, it.label) }?.firstOrNull { it.startsWith(typed, true) }?.drop(typed.length).orEmpty(); field.invalidate()
        if (q.isEmpty()) return idle()
        if (prefs[P.searchCalculator]) Calculator.eval(q)?.let { v -> answer("= ", Calculator.format(v)) }
        if (prefs[P.searchUnits]) Units.convert(q)?.let { answer("$q = ", it) }
        if (prefs[P.searchParcels]) Parcels.find(q)?.let { (who, url) -> row(str(R.string.track_parcel, who), q, null) { l.actions.open(Launchable.Launch(Intent(Intent.ACTION_VIEW, Uri.parse(url)), "")) } }
        grid(found.take(prefs[P.drawerCols] * if (prefs[P.searchOneRow]) 1 else 2))
        if (android.util.Patterns.WEB_URL.matcher(q).matches()) row(str(R.string.open_address, q), "", null) {
            l.actions.open(Launchable.Launch(Intent(Intent.ACTION_VIEW, Uri.parse(if (q.startsWith("http://", true) || q.startsWith("https://", true)) q else "https://$q")), ""))
        }
        val home = l.app.store.items.filter { it.type == ItemType.FOLDER && it.link == 0L }
            .map { it to Match.score(it.title, q) }.filter { it.second >= 60 }.sortedByDescending { it.second }
            // A link, so that dragging it out of the results shows the same folder in one more place.
            .map { (f, _) -> Item(type = ItemType.FOLDER, title = f.title, container = 0, link = f.id) }
        icons((home + l.drawerFolders(q)).take(prefs[P.drawerCols]))
        shortcuts.map { it to Match.score((it.first.shortLabel ?: "").toString(), q) }.filter { it.second >= 60 }.sortedByDescending { it.second }.take(4).forEach { (s, _) ->
            val t = Launchable.Shortcut(s.first.`package`, s.first.id, s.second, s.first.shortLabel.toString())
            val from = l.app.apps.all.firstOrNull { it.component.packageName == t.pkg }?.original.orEmpty()
            row(Match.bold(t.label, q), from, l.app.icons.of(t)) { l.actions.open(t) }
        }
        contacts(q)
        if (q.length > 1) events.filter { Match.score(it.title, q) >= 60 || Match.score(it.place, q) >= 60 }.take(4).forEach { e ->
            row(Match.bold(e.title, q), e.about(l), null) { l.actions.open(Launchable.Launch(e.open(), "")) }
        }
        val web = Actions.PROVIDERS[prefs[P.searchProvider]]?.first.orEmpty()
        row(if (web.isEmpty()) str(R.string.search_web_for, q) else str(R.string.search_for, web, q), "", null) { l.actions.webSearch(q) }
        val more = prefs[P.searchMore]
        val others = Actions.MORE.filterKeys { it in more }.map { (k, m) -> m.first to { l.actions.searchMore(k, q) } }.toMutableList()
        if ("STORE" in more) others.add(0, str(R.string.app_store) to { l.actions.storeSearch(q) })
        for (own in prefs[P.searchOwn].sorted()) own.split('\t').takeIf { it.size == 2 }?.let { (name, url) -> others += name to { l.actions.open(Launchable.Launch(Intent(Intent.ACTION_VIEW, Uri.parse(url.replace("%s", Uri.encode(q)))), "")) } }
        if (others.isNotEmpty()) with(others)
    }

    /** Other places to search, side by side. */
    private fun with(places: List<Pair<String, () -> Unit>>) {
        results.addView(TextView(l).apply { text = str(R.string.search_with); textSize = 13f; setTextColor(fg); alpha = .7f; setPadding(dp(20), dp(12), dp(20), dp(6)) })
        results.addView(android.widget.HorizontalScrollView(l).apply {
            isHorizontalScrollBarEnabled = false; clipToPadding = false; setPadding(dp(16), 0, dp(16), dp(16))
            addView(LinearLayout(l).apply {
                for ((name, act) in places) addView(TextView(l).apply {
                    text = name; textSize = 15f; setTextColor(fg); gravity = Gravity.CENTER; setPadding(dp(16), 0, dp(16), 0)
                    background = Look.pressable(fg and 0x14FFFFFF, dp(20).toFloat()); setOnClickListener { act() }
                }, LayoutParams(LayoutParams.WRAP_CONTENT, dp(44)).apply { marginEnd = dp(8) })
            })
        })
    }

    private fun answer(before: String, s: String) = row(before + s, str(R.string.tap_to_copy), null) {
        l.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText(str(R.string.copied_label), s))
    }

    /** With nothing typed: apps you are likely to want. */
    private fun idle() {
        if ("SEARCH" in prefs[P.cardPlaces]) results.addView(CardsView(l, bg))
        val tabs = linkedMapOf("FREQUENT" to str(R.string.tab_frequent), "RECENT" to str(R.string.tab_recent), "NEW" to str(R.string.tab_new))
        if (tab !in tabs) return
        results.addView(LinearLayout(l).apply {
            for ((k, name) in tabs) addView(TextView(l).apply {
                text = name; textSize = 14f; gravity = Gravity.CENTER; setTextColor(fg); alpha = if (k == tab) 1f else .55f; paint.isFakeBoldText = k == tab
                background = Look.pressable(bg, 0f); setOnClickListener { tab = k; show("") }
            }, LayoutParams(0, dp(44), 1f))
        })
        val n = prefs[P.drawerCols] * 3
        val apps = when (tab) { "RECENT" -> l.app.apps.recent(n); "NEW" -> l.app.apps.newest(n); else -> l.app.apps.frequent(n) }
        if (apps.isEmpty()) results.addView(TextView(l).apply { text = str(R.string.nothing_opened); setTextColor(fg); alpha = .7f; gravity = Gravity.CENTER; setPadding(dp(24), dp(32), dp(24), 0) })
        grid(apps)
    }

    private fun grid(apps: List<AppEntry>) = icons(apps.map { Item(target = it.target, title = it.label, container = 0, profile = it.profile) })

    private fun icons(items: List<Item>) {
        val cols = prefs[P.drawerCols]
        val style = CellStyle(l, prefs, P.drawerCell, bg)
        for (line in items.chunked(cols)) results.addView(LinearLayout(l).apply {
            weightSum = cols.toFloat(); if (cards) background = Look.rounded(cardColor, dp(16).toFloat())
            line.forEach { addView(l.iconFor(it, style).apply { l.originalName(it)?.let { n -> label = n } }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)) }
        }, room())
    }

    private fun row(title: CharSequence, sub: String, icon: Bitmap?, act: () -> Unit) = results.addView(LinearLayout(l).apply {
        orientation = VERTICAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(54); setPadding(dp(20), dp(6), dp(20), dp(6))
        background = back(); setOnClickListener { act() }
        addView(TextView(l).apply {
            text = title; textSize = 16f; setTextColor(fg); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; compoundDrawablePadding = dp(12)
            icon?.let { setCompoundDrawablesRelative(BitmapDrawable(resources, it).apply { setBounds(0, 0, dp(26), dp(26)) }, null, null, null) }
        })
        if (sub.isNotEmpty()) addView(TextView(l).apply { text = sub; textSize = 12f; setTextColor(fg); alpha = .65f })
    }, room())

    private fun contacts(q: String) {
        if (!prefs[P.searchContacts] || q.length < 2 || l.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return
        val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_FILTER_URI, Uri.encode(q))
        l.contentResolver.query(uri, arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.LOOKUP_KEY, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY), null, null, null)?.use { c ->
            var n = 0
            while (c.moveToNext() && n++ < 4) {
                val u = ContactsContract.Contacts.getLookupUri(c.getLong(0), c.getString(1))
                row(c.getString(2) ?: continue, str(R.string.contact), null) { l.actions.open(Launchable.Launch(Intent(Intent.ACTION_VIEW, u), "")) }
            }
        }
    }
}
