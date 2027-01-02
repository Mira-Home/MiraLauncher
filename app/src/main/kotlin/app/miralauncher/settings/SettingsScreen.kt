package app.miralauncher.settings

import android.graphics.Bitmap
import android.Manifest
import android.widget.EditText
import app.miralauncher.LongScreenshots
import android.content.Intent
import android.os.Bundle
import android.text.SpannableString
import android.text.style.TypefaceSpan
import androidx.core.net.toUri
import android.provider.Settings
import android.view.MenuItem
import android.view.View
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.preference.*
import app.miralauncher.ui.TextField
import java.io.IOException
import java.time.LocalDate
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.Report
import app.miralauncher.backup.MiraBackup
import app.miralauncher.backup.Choice
import app.miralauncher.backup.Theme
import app.miralauncher.backup.ThemeFile
import app.miralauncher.backup.ThemeSet
import app.miralauncher.backup.Themes
import app.miralauncher.backup.Wallpapers
import app.miralauncher.count
import app.miralauncher.icons.IconPack
import app.miralauncher.icons.Icons
import app.miralauncher.icons.Looks
import app.miralauncher.icons.Studio
import app.miralauncher.icons.OwnIcon
import app.miralauncher.model.*
import app.miralauncher.online.Net
import app.miralauncher.online.Degrees
import app.miralauncher.online.Online
import app.miralauncher.online.SiteIcon
import app.miralauncher.online.Suggest
import app.miralauncher.online.Place
import app.miralauncher.apps.SmartFolders
import app.miralauncher.alive.Film
import app.miralauncher.alive.LiveTile
import app.miralauncher.alive.LiveView
import app.miralauncher.alive.Scenery
import app.miralauncher.service.ActionService
import app.miralauncher.service.Clock
import app.miralauncher.service.BadgeService
import app.miralauncher.str
import app.miralauncher.ui.DrawerEntry
import app.miralauncher.ui.Dress
import app.miralauncher.ui.EditCard
import app.miralauncher.ui.PlaceIcons
import app.miralauncher.ui.Undo
import app.miralauncher.ui.Wall
import app.miralauncher.ui.Signs
import app.miralauncher.ui.Widgets
import app.miralauncher.ui.Zoomer
import app.miralauncher.ui.dp
import app.miralauncher.ui.Actions
import app.miralauncher.ui.Feed
import androidx.core.widget.doAfterTextChanged
import app.miralauncher.overwrite
import app.miralauncher.ui.searchKeyboard
import app.miralauncher.ui.Look
import app.miralauncher.ui.Match
import app.miralauncher.ui.MenuEntry
import app.miralauncher.ui.Searches
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.BarDate
import app.miralauncher.ui.OwnFeed
import app.miralauncher.ui.Sun
import app.miralauncher.weather.Breezy
import app.miralauncher.weather.Spot
import app.miralauncher.weather.WeatherFrom
import app.miralauncher.weather.WidgetReader
import app.miralauncher.weather.WidgetReader.again

/** Pads content clear of the system bars, which apps now draw behind. */
fun AppCompatActivity.fitSystemBars(v: View) {
    // From Android 15 what is at the top of the screen reaches behind the status bar: the title bar, which is dark blue by day too unless the
    // user has other colours, or a page without one. On a light page the status icons need to be dark.
    val night = (this as? ShadedActivity)?.shades?.page?.dark ?: (supportActionBar?.isShowing == true || resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES)
    if (android.os.Build.VERSION.SDK_INT >= 35) androidx.core.view.WindowInsetsControllerCompat(window, v).isAppearanceLightStatusBars = !night
    ViewCompat.setOnApplyWindowInsetsListener(v) { x, i ->
        val b = i.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()); x.setPadding(b.left, b.top, b.right, b.bottom); WindowInsetsCompat.CONSUMED
    }
}

class SettingsScreen : ShadedActivity() {
    override fun onCreate(state: Bundle?) {
        val from = left?.takeIf { state == null && intent.getStringExtra(EXTRA_GOES_ON) == it.to }; if (from != null) left = null
        val was = state ?: from?.state; closes = from?.close
        // Android can open this without the home screen, which reads the icon pack otherwise.
        App.of(this).icons.refresh()
        super.onCreate(was); showWallpaper()
        fitSystemBars(findViewById(android.R.id.content))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        if (was == null) {
            val id = intent.getStringExtra(EXTRA_PAGE)?.let { Page.MOVED[it] ?: it }?.takeIf { it in Page.TITLES }; val at = intent.getIntExtra(EXTRA_AT, -1)
            fun page(id: String?) = Page().apply { arguments = Bundle().apply { putString("page", id); putInt("at", at); putString("find", intent.getStringExtra(EXTRA_FIND)) } }
            // Back from a preview, the way out is through the list of pages again.
            supportFragmentManager.beginTransaction().replace(android.R.id.content, page(if (at < 0) id else null)).commit()
            val above = id?.substringBefore('_')
            if (at >= 0 && above != id) supportFragmentManager.beginTransaction().replace(android.R.id.content, Page().apply { arguments = Bundle().apply { putString("page", above) } }).addToBackStack(above).commit()
            if (at >= 0 && id != null) supportFragmentManager.beginTransaction().replace(android.R.id.content, page(id)).addToBackStack(id).commit()
        }
        supportFragmentManager.addOnBackStackChangedListener { retitle() }
        window.decorView.viewTreeObserver.addOnPreDrawListener { titleFits() }
    }

    private var heading: android.widget.TextView? = null; private var headingSize = 0f
    private fun findHeading(): android.widget.TextView? {
        fun bar(v: android.view.View): androidx.appcompat.widget.Toolbar? = v as? androidx.appcompat.widget.Toolbar ?: (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { bar(g.getChildAt(it)) } }
        return heading ?: bar(window.decorView)?.let { b -> (0 until b.childCount).firstNotNullOfOrNull { b.getChildAt(it) as? android.widget.TextView } }?.also { heading = it; headingSize = it.textSize }
    }

    /** A long title goes over two smaller lines rather than losing its end. */
    private fun titleFits(): Boolean {
        val t = findHeading() ?: return true; val l = t.layout ?: return true
        if (t.maxLines != 1 || (0 until l.lineCount).none { l.getEllipsisCount(it) > 0 }) return true
        val size = minOf(headingSize * .8f, dp(19).toFloat()); val room = t.width - t.totalPaddingLeft - t.totalPaddingRight
        // One long word, as in German or Dutch, cannot go over two lines, so it gets smaller still.
        val longest = android.text.TextPaint(t.paint).apply { textSize = size }.let { p -> t.text.split(' ').maxOf { p.measureText(it) } }
        t.isSingleLine = false; t.maxLines = 2; t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, if (longest > room && room > 0) maxOf(size * room / longest * .98f, size * .6f) else size); return false
    }

    private val page get() = supportFragmentManager.findFragmentById(android.R.id.content) as? Page

    private data class Step(val name: Int, val icon: Int, val can: Boolean, val go: () -> Unit)
    override fun onCreateOptionsMenu(m: android.view.Menu): Boolean {
        val id = page?.arguments?.getString("page")
        fun tint() = android.content.res.ColorStateList.valueOf(shades?.bar?.text ?: android.graphics.Color.WHITE)
        if (id in Page.STUDIOS) { val past = Past.of(App.of(this))
            for ((name, icon, can, go) in listOf(Step(R.string.undo, R.drawable.ic_undo, past.canUndo, past::undo), Step(R.string.redo, R.drawable.ic_redo, past.canRedo, past::redo), Step(R.string.undo_all, R.drawable.ic_restart, past.canReset, past::reset)))
                m.add(name).setIcon(icon).setIconTintList(tint().let { if (can) it else it.withAlpha(90) }).setEnabled(can).setShowAsActionFlags(MenuItem.SHOW_AS_ACTION_ALWAYS).setOnMenuItemClickListener { go(); true }
        }
        if (id != null && id.substringBefore('_') in Page.SHOWN) m.add(R.string.full_preview).setIcon(R.drawable.ic_eye).setIconTintList(tint()).setShowAsActionFlags(MenuItem.SHOW_AS_ACTION_ALWAYS or MenuItem.SHOW_AS_ACTION_WITH_TEXT)
            .setOnMenuItemClickListener {
                val at = (page?.listView?.layoutManager as? androidx.recyclerview.widget.LinearLayoutManager)?.findFirstVisibleItemPosition() ?: 0
                startActivity(Intent(this, app.miralauncher.ui.LauncherActivity::class.java).putExtra(app.miralauncher.ui.LauncherActivity.EXTRA_PREVIEW, id).putExtra(app.miralauncher.ui.LauncherActivity.EXTRA_AT, at).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish(); true
            }
        return true
    }

    override fun onResume() { super.onResume(); retitle(); OwnIcon.wear(App.of(this), this) } // a backup may have brought another icon

    /** What the settings looked like that go on in another window, and how to close those. */
    private class Left(val to: String, val state: Bundle, val close: () -> Unit)
    /** Closes the window that these settings were in before. */
    private var closes: (() -> Unit)? = null
    private var gone = false

    /** These settings go on as they are in another window, which [i] opens. As soon as the user is there, [close] is to close this one. */
    fun goOn(i: Intent, close: () -> Unit) {
        val to = i.component!!.className; gone = true
        left = Left(to, Bundle().also(::onSaveInstanceState), close); onStateNotSaved()
        // A plain colour in between, rather than the icon of an app that starts.
        val how = if (android.os.Build.VERSION.SDK_INT >= 33) android.app.ActivityOptions.makeBasic().setSplashScreenStyle(android.window.SplashScreen.SPLASH_SCREEN_STYLE_SOLID_COLOR).toBundle() else null
        startActivity(i.putExtra(EXTRA_GOES_ON, to).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION), how)
    }
    override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); if (has) { closes?.invoke(); closes = null } }
    /** What is about to close takes no more orders: they would be lost. */
    override fun dispatchTouchEvent(e: android.view.MotionEvent) = gone || super.dispatchTouchEvent(e)

    @Deprecated("Deprecated in Java") override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(code, result, data)
        // Android starts a widget's own settings by itself, and only in this old way.
        if (code == WIDGET_SET) page?.ready(result == RESULT_OK)
    }

    companion object {
        const val WIDGET_SET = 0x4D57
        const val EXTRA_PAGE = "app.miralauncher.PAGE"
        /** Coming back from a preview: how far the page was scrolled. */
        const val EXTRA_AT = "app.miralauncher.AT"
        /** The name of a setting to bring into view. */
        const val EXTRA_FIND = "app.miralauncher.FIND"
        private const val EXTRA_GOES_ON = "app.miralauncher.GOES_ON"
        private var left: Left? = null
    }

    fun retitle() {
        findHeading()?.takeIf { it.maxLines != 1 }?.apply { isSingleLine = true; setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, headingSize) }
        invalidateOptionsMenu()
        val s = supportFragmentManager.findFragmentById(android.R.id.content)?.arguments?.getString("page")
        val i = s?.takeIf { it.startsWith(Page.CARD) }?.removePrefix(Page.CARD)?.toInt()
        title = if (i != null) Card.read(App.of(this).prefs[P.cards]).getOrNull(i)?.title?.ifEmpty { null } ?: str(R.string.card_n, i + 1) else getString(Page.TITLES[s] ?: R.string.settings_name)
    }

    override fun onOptionsItemSelected(i: MenuItem): Boolean {
        if (i.itemId == android.R.id.home) { onBackPressedDispatcher.onBackPressed(); return true }
        return super.onOptionsItemSelected(i)
    }
}

/** Android otherwise cuts a text off after ten lines. */
private class LongText(c: android.content.Context) : Preference(c) {
    override fun onBindViewHolder(h: PreferenceViewHolder) { super.onBindViewHolder(h); (h.findViewById(android.R.id.summary) as? android.widget.TextView)?.run { maxLines = Int.MAX_VALUE; setTextIsSelectable(true) } }
}

/** A line to read, not to tap. The one of this phone's version stands out. */
private class VersionLine(c: android.content.Context, private val here: Boolean) : Preference(c) {
    init { isSelectable = false; isIconSpaceReserved = false }
    override fun onBindViewHolder(h: PreferenceViewHolder) {
        super.onBindViewHolder(h)
        val accent = (context.paint?.accent ?: context.getColor(R.color.card_accent))
        (h.findViewById(android.R.id.icon) as? android.widget.ImageView)?.run { imageTintList = if (summary == context.str(R.string.works_here)) android.content.res.ColorStateList.valueOf(accent) else (h.findViewById(android.R.id.summary) as android.widget.TextView).textColors }
        h.itemView.background = if (here) android.graphics.drawable.InsetDrawable(Look.rounded(accent and 0x26FFFFFF, context.dp(16).toFloat()), context.dp(8), 0, context.dp(8), 0) else null
        (h.findViewById(android.R.id.title) as? android.widget.TextView)?.run { typeface = if (here) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT; isSingleLine = false }
        (h.findViewById(android.R.id.summary) as? android.widget.TextView)?.maxLines = Int.MAX_VALUE
    }
}

/** Shows its value with the unit behind it, and has buttons for a single step, which a finger on a slider rarely hits. */
private class Slider(c: android.content.Context, private val unit: String) : SeekBarPreference(c) {
    override fun onBindViewHolder(h: PreferenceViewHolder) {
        super.onBindViewHolder(h)
        val bar = h.findViewById(androidx.preference.R.id.seekbar) ?: return
        val row = bar.parent as android.widget.LinearLayout
        if (row.findViewWithTag<View>(TAG) == null) {
            row.addView(step(R.drawable.ic_minus), row.indexOfChild(bar)); row.addView(step(R.drawable.ic_plus), row.indexOfChild(bar) + 1)
        }
        val at = row.indexOfChild(bar)
        fun set(v: View, by: Int, about: Int) {
            v.contentDescription = context.str(about, title.toString())
            v.setOnClickListener { value = (value + by).coerceIn(min, max) }
        }
        set(row.getChildAt(at - 1), -seekBarIncrement, R.string.less); set(row.getChildAt(at + 1), seekBarIncrement, R.string.more_of)
        // The value is set again on every move, by code that cannot be changed from here. A filter sees all of them.
        val v = h.findViewById(androidx.preference.R.id.seekbar_value) as? android.widget.TextView ?: return
        v.filters = if (unit.isEmpty()) emptyArray() else arrayOf(android.text.InputFilter { s, a, b, _, _, _ -> s.subSequence(a, b).toString().let { if (it.isEmpty() || it.endsWith(unit)) null else if (unit == "%") it + unit else "$it $unit" } })
        v.text = value.toString()
        v.gravity = android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.END; v.setPaddingRelative(maxOf(v.paddingLeft, v.paddingRight), v.paddingTop, minOf(v.paddingLeft, v.paddingRight), v.paddingBottom)
        v.background = android.util.TypedValue().also { context.theme.resolveAttribute(androidx.appcompat.R.attr.selectableItemBackgroundBorderless, it, true) }.resourceId.let(context::getDrawable)
        v.setOnClickListener { type() }
    }

    fun said(v: Int) = if (unit.isEmpty()) "$v" else if (unit == "%") "$v%" else "$v $unit"

    /** An exact value, typed. */
    private fun type() {
        val field = TextField(context).apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER; setText(value.toString()); selectAll(); gravity = android.view.Gravity.CENTER }
        val box = android.widget.FrameLayout(context).apply { setPadding(context.dp(24), context.dp(8), context.dp(24), 0); addView(field) }
        val d = Question(context).setTitle(context.str(R.string.value_between, title.toString(), min, max)).setView(box)
            .setPositiveButton(android.R.string.ok) { _, _ -> field.text.toString().toIntOrNull()?.let { value = it.coerceIn(min, max) } }.setNegativeButton(android.R.string.cancel, null).create()
        d.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        d.show(); field.requestFocus()
    }

    private fun step(icon: Int) = android.widget.ImageView(context).apply {
        tag = TAG; setImageResource(icon); scaleType = android.widget.ImageView.ScaleType.CENTER
        val out = android.util.TypedValue(); context.theme.resolveAttribute(androidx.appcompat.R.attr.selectableItemBackgroundBorderless, out, true); setBackgroundResource(out.resourceId)
        layoutParams = android.widget.LinearLayout.LayoutParams(context.dp(40), context.dp(48))
    }

    private companion object { const val TAG = "step" }
}

/** One settings screen. Keys and defaults come from [P], so a screen only has to say how each setting is presented. */
class Page : PreferenceFragmentCompat() {
    /** Kept for good: an answer to a question can arrive just after this page has closed, and still has to be written down. */
    private lateinit var ctx: android.content.Context
    override fun onAttach(c: android.content.Context) { ctx = c; super.onAttach(c) }
    private fun str(@androidx.annotation.StringRes id: Int, vararg a: Any) = ctx.str(id, *a)
    private fun count(@androidx.annotation.PluralsRes id: Int, n: Int) = ctx.count(id, n)
    private val app get() = App.of(ctx)
    private val p get() = app.prefs
    private lateinit var target: PreferenceGroup

    /** What was chosen for the backup that is being saved. */
    private var part = MiraBackup.Part.ALL
    private val save = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) try {
            ctx.contentResolver.overwrite(uri) { MiraBackup.write(app.store.snapshot(p), it, part, Themes(app).files(), Themes(app).state()) }
            toast(str(R.string.backup_saved))
        } catch (e: IOException) { toast(str(R.string.backup_failed, e.message.orEmpty())) }
    }
    /** The picture of the present wallpaper, for the theme that was just saved. */
    private val picture = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val file = arguments?.getString(HANG); val look = arguments?.getInt(HANG_LOOK) ?: 0; val app = this.app
        if (uri != null && file != null) kotlin.concurrent.thread {
            val failed = try {
                val b = Wallpapers.read(app.contentResolver, uri, app.resources.displayMetrics.run { maxOf(widthPixels, heightPixels) })
                Themes(app).run { all()[file]?.let { keep(ThemeFile.hang(app, it, if (look == DIM) 0 else look.coerceAtMost(it.looks.size - 1), b, dark = look == DIM)) } }; try { Paper.adopt(app, b) } catch (_: RuntimeException) { }; null
            } catch (e: IOException) { e.message.orEmpty() } catch (e: RuntimeException) { e.message.orEmpty() }
            android.os.Handler(android.os.Looper.getMainLooper()).post { if (failed != null) toast(str(R.string.backup_failed, failed)); reload() }
        }
    }
    private val saveReport = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) try {
            ctx.contentResolver.overwrite(uri) { it.write(Report.write(app).toByteArray()) }; toast(str(R.string.report_saved))
        } catch (e: IOException) { toast(str(R.string.backup_failed, e.message.orEmpty())) }
    }
    private val contacts = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (!ok) { p[P.searchContacts] = false; reload() } }
    private val calendar = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (!ok) { p[P.searchCalendar] = false; reload() } }
    private var pendingGesture: Pref<String>? = null
    /** The card, and the place on it, that the picker was opened for: -1 is the card itself, [WIDGET] the widget on it. */
    private var pendingCard: IntArray? = null
    private val pick = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val g = pendingGesture
        if (pendingOwn) { pendingOwn = false; if (r.resultCode == android.app.Activity.RESULT_OK) ownIcon(r.data?.getByteArrayExtra(PickerActivity.RESULT_ICON)); return@registerForActivityResult }
        pendingIcon?.let { f -> pendingIcon = null; if (r.resultCode == android.app.Activity.RESULT_OK) f(r.data?.getByteArrayExtra(PickerActivity.RESULT_ICON)); return@registerForActivityResult }
        pendingCard?.let { (i, slot) ->
            pendingCard = null
            val all = Card.read(p[P.cards]); val c = all.getOrNull(i)
            if (slot == WIDGET) {
                val w = r.data?.getStringExtra(PickerActivity.RESULT_WIDGET) ?: return@registerForActivityResult
                // Android asks for its consent later, on the card itself.
                if (c != null && w != c.widget) { dropWidget(c); save(i) { copy(widget = w, widgetId = -1, rows = rowsOf(w)) } }
            } else if (r.resultCode == android.app.Activity.RESULT_OK && c != null) {
                val t = Launchable.parse(r.data?.getStringExtra(PickerActivity.RESULT_TARGET))
                save(i) { if (slot < 0) copy(main = t) else copy(buttons = c.buttons.toMutableList().apply { if (slot < size) removeAt(slot); t?.let { add(minOf(slot, size), it) } }) }
            }
            return@registerForActivityResult
        }
        if (r.resultCode == android.app.Activity.RESULT_OK && g != null) { p[g] = r.data?.getStringExtra(PickerActivity.RESULT_TARGET).orEmpty(); reload() }
    }

    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("gesture", pendingGesture?.key); o.putIntArray("card", pendingCard); o.putBoolean("own", pendingOwn); o.putString("part", part.name) }

    override fun onCreatePreferences(state: Bundle?, root: String?) {
        pendingGesture = @Suppress("UNCHECKED_CAST") (state?.getString("gesture")?.let(P::byKey) as Pref<String>?)
        pendingCard = state?.getIntArray("card"); pendingOwn = state?.getBoolean("own") == true
        state?.getString("part")?.let { part = MiraBackup.Part.valueOf(it) }
        preferenceManager.sharedPreferencesName = Prefs.FILE
        // Not if the page is only there again, such as in the colors of another look or after a preview.
        if (inStudio && state == null && (arguments?.getInt("at", -1) ?: -1) < 0) past.begin()
        reload()
    }

    private fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_LONG).show()

    private fun reload() {
        if (!isAdded) return // closed meanwhile
        if (query.isNotEmpty()) return results(query)
        val top = found; found = false
        list(top) { build(arguments?.getString("page")); builtWith = shows() }
    }
    /** Builds into the list that is on the screen, of which only what differs changes. [top]: it is about something else now, so the user starts from the top. */
    private fun list(top: Boolean, body: () -> Unit) {
        head = null; columns = null; target = emptied(); body()
        if (view == null) return
        pin()
        // Something else does not grow out of what was there before.
        if (top) listView.itemAnimator = null else if (listView.itemAnimator == null) listView.itemAnimator = calm()
        if (top) listView.post { if (view != null) listView.scrollToPosition(0) }
    }
    /** Which theme waits for its picture. */
    private val HANG = "hang"
    private val HANG_LOOK = "hang_look"
    /** Not one of the looks, but what the first is in the dark. */
    private val DIM = -1
    /** Whether the list holds results of a search. */
    private var found = false

    private fun build(page: String?) {
        if (page?.startsWith(CARD) == true) return card(page.removePrefix(CARD).toInt())
        val part = page.orEmpty().substringAfter('_', "")
        CELLS[page.orEmpty().substringBefore('_')]?.takeIf { part == "names" }?.let { sample(it); return names(it) }
        when (page?.substringBefore('_')) { "home" -> return home(part); "dock" -> return dock(part); "drawer" -> return drawer(part); "folders" -> return folders(part); "icons" -> return icons(part) }
        when (page) {
            null -> menu()
            "themes" -> themes(); "themes_night" -> nightColours(); "themes_studio" -> themeStudio(); "bars" -> bars(); "menu" -> longPress(); "wallpaper" -> wallpapers()
            "gestures" -> gestures(); "search" -> search(); "search_engines" -> engines();  "badges" -> badges(); "cards" -> cards(); "weather" -> weather(); "packs" -> packs(); "fill" -> fill()
            "setup_icons" -> setupIcons(); "setup_search" -> setupSearch(); "setup_drawer" -> setupDrawer(); "permissions" -> permissions(); "setup_permissions" -> permissions(setup = true); "backup" -> backup(); "report" -> report(); "about" -> about(); "versions" -> versions()
        }
    }

    // ---- Building blocks ------------------------------------------------------------------------------------------

    private fun <T : Preference> T.add(name: String, about: String? = null, setup: T.() -> Unit = {}): T {
        title = name; summary = about ?: summary; isIconSpaceReserved = false; isSingleLineTitle = false
        setup(); target.addPreference(this); missing?.let { needed[this] = it }; return this
    }

    private fun section(name: String, body: () -> Unit) {
        val before = target
        val c = PreferenceCategory(ctx).add(name)
        target = c; body(); target = before
    }

    private fun link(name: String, about: String? = null, f: () -> Unit) = Preference(ctx).add(name, about) { setOnPreferenceClickListener { if (isAdded && !isStateSaved) f(); true } }
    private fun switch(x: Pref<Boolean>, name: String, about: String? = null, f: ((Boolean) -> Unit)? = null) =
        SwitchPreferenceCompat(ctx).add(name, about) { key = x.key; setDefaultValue(x.default); if (f != null) setOnPreferenceChangeListener { _, v -> f(v as Boolean); true } }

    private fun slider(x: Pref<Int>, name: String, lo: Int, hi: Int, unit: String = "", step: Int = 1) = Slider(ctx, unit).add(name) {
        key = x.key; setDefaultValue(x.default); min = lo; max = hi; seekBarIncrement = step; showSeekBarValue = true; updatesContinuously = true
    }

    /** A few short ones are all in view and need one tap. [quiet]: the heading above says what they are for. */
    private fun choice(x: Pref<String>, name: String, options: Map<String, String>, quiet: Boolean = false, pictures: ((List<String>) -> List<View>)? = null, f: (() -> Unit)? = null) = (if (pictures != null) Tiles(ctx, pictures) else if (x in CHIPS) Chips(ctx, quiet) else ListPreference(ctx)).add(name) {
        // A backup from a newer device can hold a choice that this one does not have.
        if (p[x] !in options && x.default in options) p[x] = x.default
        key = x.key; setDefaultValue(x.default); dialogTitle = name
        entryValues = options.keys.toTypedArray(); entries = options.values.toTypedArray(); summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
        if (f != null) setOnPreferenceChangeListener { _, _ -> view?.post { if (isAdded) f() }; true }
    }

    /** An app in each shape. [of] says what a choice means. */
    private fun inShapes(of: (String) -> String): (List<String>) -> List<View> = { values ->
        val all = values.map { ImageView(ctx) }; app.icons.inShapes((app.apps.frequent(12) + app.apps.visible()).distinctBy { it.key }, values.map { v -> { of(v) } }, "PACK" in values) { i, b -> all[i].setImageBitmap(b) }; all
    }
    private fun inShapes(x: Pref<String>) = inShapes { p.shape(x, it) }

    /** Each of these animations, played on a small phone. */
    private fun playing(kind: Motion.Kind): (List<String>) -> List<View> = { l -> l.map { Motion(ctx, kind, it) } }

    private fun names(m: Map<String, Int>) = m.mapValues { str(it.value) }

    private fun many(x: Pref<Set<String>>, name: String, options: Map<String, String>, f: (() -> Unit)? = null) = MultiSelectListPreference(ctx).add(name) {
        key = x.key; setDefaultValue(x.default); dialogTitle = name; entryValues = options.keys.toTypedArray(); entries = options.values.toTypedArray()
        summaryProvider = Preference.SummaryProvider<MultiSelectListPreference> { m -> options.filterKeys { it in m.values }.values.joinToString().ifEmpty { str(R.string.none) } }
        if (f != null) setOnPreferenceChangeListener { _, _ -> view?.post { if (isAdded) f() }; true }
    }

    /** [auto] is what a colour is as long as it is not set, for one that need not be. */
    /** [changed]: whether another colour is used in its place, as this one cannot be read on the wallpaper. */
    private fun color(x: Pref<Int>, name: String, f: (() -> Unit)? = null, auto: (() -> Int)? = null, changed: () -> Boolean = { false }) = Preference(ctx).add(name).apply {
        fun show() { val c = p[x]; val by = if (c == 0) auto?.invoke() else null; summary = if (by != null) str(R.string.color_automatic) else "#%08X".format(c) + if (changed()) " · " + str(R.string.color_unreadable) else ""; icon = Pickers.swatch(ctx, by ?: c) }
        show(); isIconSpaceReserved = true
        setOnPreferenceClickListener { Pickers.color(ctx, name, p[x], auto?.invoke()) { c -> p[x] = c; show(); f?.invoke() }; true }
    }

    /**
     * The colour of a surface, by its name in [Look]. It is always the one that shows now, or what is chosen would seem to do nothing: in dark mode the one for that,
     * and one that is chosen no longer comes from the wallpaper. [dark]: the one for dark mode, whether that is on or not.
     */
    private fun surface(what: String, name: String, dark: Boolean = false): Preference = Preference(ctx).add(name).apply {
        fun look() = Look(ctx, p, if (dark) true else null)
        fun source() = if (dark) Look.atNight(what) else look().source(what)
        val l = look(); val x = source(); val own = x in P.nightOwn.values || what == "DRAWER_SEARCH"; val auto = own && p[x] == 0 || l.follows(what) || l.isBlack(what)
        summary = listOfNotNull(if (auto) str(R.string.color_automatic) else "#%08X".format(p[x]), str(R.string.wallpaper_colours).takeIf { l.follows(what) }, str(R.string.pure_black).takeIf { l.isBlack(what) }, str(R.string.page_night).takeIf { !dark && !l.isBlack(what) && x === Look.atNight(what) }).joinToString(" · ")
        icon = Pickers.swatch(ctx, l.of(what)); isIconSpaceReserved = true
        setOnPreferenceClickListener {
            val seen = look().of(what)
            Pickers.color(ctx, name, if (auto) 0 else p[x], if (auto || own || look().couldFollow(what) || look().couldBeBlack(what)) seen else null, { if (!auto) { if (own) p[x] = 0; p[P.wallpaperExcept] -= x.key; p[P.blackExcept] -= x.key; again() } }) { c ->
                // Only more or less see-through: that is no reason to part with the wallpaper.
                if (look().follows(what) && what != "DRAWER_CARD" && (c xor seen) and 0xFFFFFF == 0) p[x] = androidx.core.graphics.ColorUtils.setAlphaComponent(look().set(what), c ushr 24)
                else { p[x] = c; if ((p[P.wallpaperColors] || p[P.oneColor] != 0) && c != 0 && Look.canFollow(what)) p[P.wallpaperExcept] += x.key; if (c != 0 && look().couldBeBlack(what)) p[P.blackExcept] += x.key }
                again()
            }; true
        }
    }

    /** Something to open: an action, an app or a shortcut. */
    private fun open(x: Pref<String>, name: String) = link(name, PickerActivity.describe(ctx, Launchable.parse(p[x]))) {
        pendingGesture = x; pick.launch(PickerActivity.target(ctx, name, p[x]))
    }

    private fun note(text: String) = Preference(ctx).add("") { title = null; summary = text; isSelectable = false }

    private val again: () -> Unit = { view?.post(::reload) }

    /** Settings that do nothing as things are. They are left out, but can be searched for, and then the user is led to the setting they depend on. */
    private fun only(on: Boolean, needs: String, body: () -> Unit) {
        if (on) return body(); if (!indexing) return
        val before = missing; missing = needs; body(); missing = before
    }
    /** While the pages are only built to be searched. */
    private var indexing = false
    private var missing: String? = null
    private val needed = HashMap<Preference, String>()

    /** A page within this one, with what is set there now. */
    private fun sub(id: String) = link(str(TITLES.getValue(id)), gist(id)) { go(id) }

    /** The first few settings of a page and their values, such as "Rows: 5 · Columns: 5". */
    private fun gist(id: String): String? {
        if (indexing) return null
        val before = target; val screen = preferenceManager.createPreferenceScreen(ctx)
        bare = true; try { target = screen; build(id) } finally { target = before; bare = false }
        fun all(g: PreferenceGroup): List<Preference> = (0 until g.preferenceCount).map(g::getPreference).flatMap { if (it is PreferenceGroup) all(it) else listOf(it) }
        // What is there again for landscape is not named a second time.
        val seen = all(screen).filter { !it.title.isNullOrEmpty() }.distinctBy { it.title.toString() }
        val name = str(TITLES.getValue(id))
        fun line(x: Preference, value: String) = if (x.title == name) value else str(R.string.name_and_value, x.title.toString(), value)
        val said = seen.mapNotNull { x -> when (x) {
            is Slider -> line(x, x.said(p.sp.getInt(x.key, 0).takeIf { p.sp.contains(x.key) } ?: P.byKey(x.key)!!.default as Int))
            is ListPreference, is MultiSelectListPreference -> line(x, x.summary?.toString().orEmpty())
            is SwitchPreferenceCompat -> if (x.title == name) str(if (x.isChecked) R.string.on else R.string.off) else x.title?.toString()?.takeIf { x.isChecked }
            else -> null
        } }
        // A switch that is off is not named, as it would look as if it were on.
        return said.take(3).ifEmpty { seen.filter { it !is SwitchPreferenceCompat }.take(3).map { it.title.toString() } }.ifEmpty { listOf(str(R.string.off)) }.joinToString(" · ")
    }
    /** While a page is only built to read what is set there. */
    private var bare = false

    private fun page(id: String, about: String) = link(str(TITLES.getValue(id)), about) { go(id) }.apply { setIcon(ICONS.getValue(id)); isIconSpaceReserved = true }
    private fun go(id: String, find: String? = null, section: String? = null, bar: Boolean = false) = parentFragmentManager.beginTransaction().replace(android.R.id.content, Page().apply { arguments = Bundle().apply { putString("page", id); putString("find", find); putString("section", section); putBoolean("bar", bar) } }).addToBackStack(id).commit()

    // ---- Finding a setting ----------------------------------------------------------------------------------------

    private class Found(val page: String, val section: String?, val name: String, val about: String?, /** The setting it depends on, if that is not set so that this one is shown. */ val needs: String?)

    /** Every setting there is, found by building each page without showing it. */
    private var every: List<Found>? = null
    private fun everything() = every ?: run {
        val before = target; indexing = true
        TITLES.keys.filter { !it.endsWith("_names") }.flatMap { id ->
            val screen = preferenceManager.createPreferenceScreen(ctx)
            target = screen; build(id)
            fun walk(g: PreferenceGroup, section: String?): List<Found> = (0 until g.preferenceCount).map(g::getPreference).flatMap { x ->
                if (x is PreferenceGroup) walk(x, x.title?.toString()) else listOfNotNull(x.title?.toString()?.takeIf { it.isNotBlank() }?.let { Found(id, section, it, x.takeIf { it.summaryProvider == null }?.summary?.toString(), needed[x]) })
            }
            walk(screen, null)
        }.also { target = before; indexing = false; needed.clear(); every = it }
    }

    /** The search field above the list of sections. It keeps its text while a page found with it is open. */
    private var query = ""

    override fun onCreateView(inflater: android.view.LayoutInflater, box: android.view.ViewGroup?, state: Bundle?): View {
        val list = super.onCreateView(inflater, box, state)
        val c = ctx
        if (arguments?.getString("page") != null) return android.widget.LinearLayout(c).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            addView(android.widget.FrameLayout(c).also { above = it }, android.widget.LinearLayout.LayoutParams(-1, -2))
            addView(View(c).also { edge = it; it.setBackgroundColor(c.colorOf(android.R.attr.textColorPrimary) and 0x24FFFFFF) }, android.widget.LinearLayout.LayoutParams(-1, c.dp(1)))
            addView(android.widget.FrameLayout(c).apply { addView(list); addView(android.widget.FrameLayout(c).also { over = it; it.setBackgroundColor(c.ground()); it.visibility = View.INVISIBLE }, android.widget.FrameLayout.LayoutParams(-1, -2)) }, android.widget.LinearLayout.LayoutParams(-1, 0, 1f)); pin()
        }
        return android.widget.LinearLayout(c).apply {
            orientation = android.widget.LinearLayout.VERTICAL; isFocusableInTouchMode = true // so that the keyboard stays away until it is wanted
            addView(TextField(c).apply {
                id = R.id.settings_search; hint = str(R.string.search_settings); setSingleLine(); textSize = 16f; setPadding(c.dp(16), 0, c.dp(16), 0); compoundDrawablePadding = c.dp(12)
                setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_page_search, 0, 0, 0)
                background = Look.rounded(currentTextColor and 0x14FFFFFF, c.dp(24).toFloat()); imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH or searchKeyboard(p)
                setText(query)
                doAfterTextChanged { t -> val q = t.toString().trim(); if (q != query) { query = q; if (isAdded) results(q) } }
            }, android.widget.LinearLayout.LayoutParams(-1, c.dp(48)).apply { setMargins(c.dp(16), c.dp(14), c.dp(16), c.dp(6)) })
            addView(list, android.widget.LinearLayout.LayoutParams(-1, 0, 1f))
        }
    }

    private fun path(id: String) = listOfNotNull(TITLES[id.substringBefore('_')], TITLES.getValue(id)).distinct().map { str(it) }

    private fun results(q: String) {
        if (q.isEmpty()) return reload()
        val typed = Match.fold(q); val words = typed.split(' ').filter { it.isNotEmpty() }
        fun score(f: Found): Int? {
            val name = Match.fold(f.name); val all = Match.fold( (listOfNotNull(name, f.section, f.about) + path(f.page) + str(OLD[f.page.substringBefore('_')] ?: TITLES.getValue(f.page))).joinToString(" "))
            return if (words.any { it !in all }) null else if (name.startsWith(typed)) 0 else if (words.all { it in name }) 1 else 2
        }
        val hits = everything().mapNotNull { f -> score(f)?.let { it to f } }.sortedBy { it.first }.map { it.second }
        found = true
        list(top = true) {
            for (f in hits.take(40)) link(f.name, (path(f.page) + listOfNotNull(f.section)).distinct().joinToString(" › ") + f.needs?.let { "\n" + str(R.string.needs_other, it) }.orEmpty()) { go(f.page, f.needs ?: f.name, f.section) }.apply { setIcon(ICONS.getValue(f.page.substringBefore('_'))); isIconSpaceReserved = true }
            if (hits.isEmpty()) note(str(R.string.no_settings_found))
        }
    }

    /** A question belongs to a setting that is on this page. Between a tap and the question, the page can be built anew without it, or be left: then there is nothing to ask. */
    override fun onDisplayPreferenceDialog(x: Preference) {
        if (!isAdded || isStateSaved) return
        parentFragmentManager.executePendingTransactions()
        if (view == null || findPreference<Preference>(x.key ?: return) == null) return
        super.onDisplayPreferenceDialog(x); parentFragmentManager.executePendingTransactions()
    }

    override fun onCreateAdapter(all: PreferenceScreen): androidx.recyclerview.widget.RecyclerView.Adapter<*> = PromptAdapter(all)

    /** Coming from a search: brings the setting into view. */
    override fun onViewCreated(view: View, state: Bundle?) {
        super.onViewCreated(view, state); Bounce.on(listView); Sorter.on(listView); listView.itemAnimator = calm()
        listView.addOnScrollListener(object : androidx.recyclerview.widget.RecyclerView.OnScrollListener() { override fun onScrolled(list: androidx.recyclerview.widget.RecyclerView, x: Int, y: Int) = mark() })
        listView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> mark() }
        // Android brings an open question back, but its setting may not be there any more. It would be put together before it is dismissed, so it is also told not to be.
        if (state != null) return parentFragmentManager.fragments.filterIsInstance<PreferenceDialogFragmentCompat>().filter { it.preference == null }.forEach { it.showsDialog = false; it.dismissAllowingStateLoss() }
        arguments?.getInt("at")?.takeIf { it > 0 }?.let { n -> view.post { if (this.view != null) (listView.layoutManager as? androidx.recyclerview.widget.LinearLayoutManager)?.scrollToPositionWithOffset(n, 0) } }
        val name = arguments?.getString("find") ?: return
        fun all(g: PreferenceGroup): List<Preference> = (0 until g.preferenceCount).map(g::getPreference).flatMap { if (it is PreferenceGroup) all(it) else listOf(it) }
        // The same name can be there twice, as with the columns for upright and for landscape.
        val same = all(preferenceScreen).filter { it.title?.toString() == name }; val section = arguments?.getString("section")
        (same.firstOrNull { it.parent?.title?.toString() == section } ?: same.firstOrNull())?.let(::scrollToPreference)
    }

    private fun sample(c: P.Cell, look: Boolean = false, older: Boolean = false, ways: Boolean = false, rows: Int = 1) = keep("${c.label.key}$look$older$ways") {
        // Always as high as this, whatever is chosen. The settings below would move away under the finger otherwise.
        // The drawer has more in it: tabs and a search bar.
        framed(CellSample(ctx, c, look, older, ways, rows), ctx.dp((resources.configuration.screenHeightDp * .19f).coerceIn(116f, 152f) + (if (c === P.drawerCell) 72 else 0) + 88 * (rows - 1)))
    }
    /** With room around it, where the page is seen. */
    private fun framed(s: Sample, high: Int = -2) = android.widget.FrameLayout(ctx).apply { setPadding(dp(12), dp(12), dp(12), dp(12)); addView(s, android.widget.FrameLayout.LayoutParams(-1, high)) }

    /** What stays in view above the list, so that a change is seen wherever on the page it is made. */
    private var head: View? = null
    /** Those made for this page. They stay when it is built anew, as they would flash otherwise. */
    private val heads = HashMap<String, View>()
    private var above: android.widget.FrameLayout? = null; private var edge: View? = null
    /** The line that says what the columns below it are. It stays at the top for as long as any of them are seen, for which there is a second one in [over]. */
    private var columns: EntryRow? = null; private var over: android.widget.FrameLayout? = null
    /** Whether there is enough room for that. On a low screen it would leave little of the list, so that it moves away with it there. */
    private val roomy get() = resources.configuration.screenHeightDp - (if (arguments?.getString("page").orEmpty().startsWith("setup")) 200 else 60) >= 400

    private fun <T : View> keep(name: String, make: () -> T): T? {
        if (bare || indexing) return null
        @Suppress("UNCHECKED_CAST") val v = heads.getOrPut(name, make) as T
        if (roomy) head = v else target.addPreference(ViewRow(ctx, v))
        return v
    }
    private fun pin() {
        val to = above ?: return; val v = head
        if (to.getChildAt(0) !== v) { to.removeAllViews(); (v?.parent as? android.view.ViewGroup)?.removeView(v); v?.let(to::addView) }
        to.visibility = if (v == null) View.GONE else View.VISIBLE
        over?.run { removeAllViews(); columns?.let { addView(it.line()) } }; mark()
    }
    /** A line below it, once there is something of the list behind it. */
    private fun mark() {
        edge?.visibility = if (head == null) View.GONE else if (view != null && listView.canScrollVertically(-1)) View.VISIBLE else View.INVISIBLE; if (view == null) return
        val list = listView.layoutManager as androidx.recyclerview.widget.LinearLayoutManager; val first = list.findFirstVisibleItemPosition()
        val at = columns?.let { (listView.adapter as? PreferenceGroup.PreferencePositionCallback)?.getPreferenceAdapterPosition(it) } ?: -1
        over?.visibility = if (at >= 0 && (first > at || first == at && (list.findViewByPosition(at)?.top ?: 0) < 0)) View.VISIBLE else View.INVISIBLE
    }

    private fun size(c: P.Cell) {
        if (c !== P.desktopCell) switch(c.matchDesktop, str(R.string.match_home_size)) { again() }
        only(c === P.desktopCell || !p[c.matchDesktop], str(R.string.match_home_size)) { slider(c.iconScale, str(R.string.icon_size), 40, 220, str(R.string.percent), 5) }
    }
    private fun cell(c: P.Cell) { sample(c); size(c); switch(c.label, str(R.string.show_labels)) { again() }; only(p[c.label], str(R.string.show_labels)) { names(c) } }
    private fun names(c: P.Cell) {
        slider(c.labelSize, str(R.string.label_size), 8, 24, "sp"); color(c.labelColor, str(R.string.label_color)) { val l = Look(ctx, p); (if (c === P.desktopCell) l.desktop(ctx) else if (c === P.dockCell) l.dock(ctx) else null)?.glow == true }
        switch(c.labelShadow, str(R.string.label_shadow)); switch(c.singleLine, str(R.string.label_one_line))
        choice(c.labelFont, str(R.string.label_font), fonts).apply {
            // Each is written in the font it stands for.
            entries = entries.zip(entryValues) { name, font -> SpannableString(name).apply { setSpan(TypefaceSpan(font.toString()), 0, length, 0) } }.toTypedArray()
        }
    }

    private val fonts by lazy { mapOf("sans-serif-condensed" to str(R.string.font_condensed), "sans-serif" to str(R.string.font_normal), "sans-serif-light" to str(R.string.font_light), "sans-serif-medium" to str(R.string.font_medium), "sans-serif-black" to str(R.string.font_black), "serif" to str(R.string.font_serif), "monospace" to str(R.string.font_monospace), "casual" to str(R.string.font_casual)) }

    // ---- Screens --------------------------------------------------------------------------------------------------

    private fun menu() {
        val home = ctx.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName
        if (home != ctx.packageName) link(str(R.string.set_default), str(R.string.set_default_about)) { settings(Intent(Settings.ACTION_HOME_SETTINGS)) }
        section(str(R.string.menu_screens)) { page("home", str(R.string.page_home_about)); page("dock", str(R.string.page_dock_about)); page("drawer", str(R.string.page_drawer_about)); page("folders", str(R.string.page_folders_about)) }
        section(str(R.string.menu_appearance)) { page("icons", str(R.string.page_icons_about)); page("themes", str(R.string.page_colours_about)); if (Paper.settable(ctx)) page("wallpaper", str(R.string.page_wallpaper_about)); page("bars", str(R.string.page_bars_about)) }
        section(str(R.string.menu_using)) { page("gestures", str(R.string.page_gestures_about)); page("search", str(R.string.page_search_about)); page("menu", str(R.string.page_menu_about)); page("badges", str(R.string.page_badges_about)); page("cards", str(R.string.page_cards_about)) }
        section(str(R.string.app_name)) { page("backup", str(R.string.page_backup_about)); page("permissions", str(R.string.page_permissions_about)); page("about", str(R.string.page_help_about)) }
    }

    /** What a search bar can have at its end. The weather only once the user has agreed to fetch it. */
    /** Each way to write the date, as it looks today. Both search bars have the same. */
    private fun date(on: Pref<Set<String>>) = only("DATE" in p[on], str(R.string.bar_buttons)) {
        fun now(x: String) = android.icu.text.SimpleDateFormat(BarDate.pattern(ctx, x), ctx.resources.configuration.locales[0]).format(java.util.Date())
        choice(P.dateFormat, str(R.string.date_format), (BarDate.ALL + p[P.dateFormat]).distinct().associateWith(::now))
    }
    private fun barButtons() = mapOf("DATE" to str(R.string.date)) + (if (WeatherFrom.chosen(ctx) != null) mapOf("WEATHER" to str(R.string.weather)) else emptyMap()) + mapOf( "VOICE" to str(R.string.action_voice_search), "ASSISTANT" to str(R.string.action_assistant), "GOOGLE" to "Google", "STORE" to str(R.string.app_store), "DRAWER" to str(R.string.action_app_drawer))

    private fun home(part: String) { when (part) {
        "grid" -> { slider(P.desktopRows, str(R.string.rows), 2, 16); slider(P.desktopCols, str(R.string.columns), 2, 12); switch(P.subgrid, str(R.string.half_cell), str(R.string.half_cell_about))
            section(str(R.string.landscape)) {
                switch(P.sideGrid, str(R.string.side_grid), str(R.string.side_grid_about)) { if (it) { p[P.sideRows] = app.store.rows(p, side = true); p[P.sideCols] = app.store.cols(p, side = true) }; again() }
                only(p[P.sideGrid], str(R.string.side_grid)) { slider(P.sideRows, str(R.string.rows), 2, 12); slider(P.sideCols, str(R.string.columns), 2, 16) }
            } }
        "edges" -> { slider(P.desktopPadW, str(R.string.side_padding), 0, 48, "dp"); slider(P.desktopPadH, str(R.string.vertical_padding_home), 0, 48, "dp") }
        "widgets" -> {
            switch(P.overlapWidgets, str(R.string.widget_overlap)); slider(P.widgetRadius, str(R.string.widget_radius), 0, 32, "dp")
            choice(P.widgetStyle, str(R.string.widget_style), mapOf(Dress.OWN to str(R.string.widget_style_own), Dress.THEME to str(R.string.widget_style_theme), Dress.GLASS to str(R.string.icon_style_liquid), Dress.GLASS_COLOR to str(R.string.icon_style_glass_color)), pictures = { l -> l.map { widgetTile(ctx, it) } }); note(str(R.string.widget_style_about))
        }
        "cell" -> cell(P.desktopCell)
        "bar" -> {
            choice(P.searchBar, str(R.string.placement), mapOf("WIDGET" to str(R.string.placement_widget), "TOP" to str(R.string.placement_top), "DOCK_ABOVE" to str(R.string.placement_above), "DOCK_BELOW" to str(R.string.placement_below), "NONE" to str(R.string.none)))
            surface("SEARCH_BAR", str(R.string.colour)); slider(P.searchBarRadius, str(R.string.corner_radius), 0, Palette.CORNERS.getValue(P.searchBarRadius), "dp")
            switch(P.searchBarOutline, str(R.string.outline)); switch(P.searchBarShadow, str(R.string.shadow)); switch(P.searchBarPlain, str(R.string.bar_plain), str(R.string.bar_plain_about))
            choice(P.searchBarLogo, str(R.string.logo), mapOf("NONE" to str(R.string.none), "SEARCH" to str(R.string.logo_glass), "MIRA" to str(R.string.app_name)))
            many(P.searchBarButtons, str(R.string.bar_buttons), barButtons()) { reload() }; date(P.searchBarButtons)
            open(P.searchBarAction, str(R.string.bar_opens))
            weatherLink(bar = true)
        }
        "scroll" -> { choice(P.scrollEffect, str(R.string.scroll_effect), names(EFFECTS), pictures = playing(Motion.Kind.PAGES)); switch(P.infiniteScroll, str(R.string.infinite_scroll))
            choice(P.wallpaperScroll, str(R.string.wallpaper_scrolling), mapOf("ON" to str(R.string.on), "OFF" to str(R.string.off), "REVERSE" to str(R.string.reverse)))
            if (Zoomer.works) switch(P.wallpaperZoom, str(R.string.wallpaper_zoom), str(R.string.wallpaper_zoom_about)) }
        "indicator" -> { pageDots()
            only(p[P.indicator] != "NONE", str(R.string.page_indicator)) { color(P.indicatorColor, str(R.string.indicator_color)) { Look(ctx, p).dots != p[P.indicatorColor] } } }
        "feed" -> { choice(P.feed, str(R.string.feed_from), mapOf("" to str(R.string.none), OwnFeed.ID to str(R.string.feed_own)) + Feed.providers(ctx)) { reload() }
            val own = p[P.feed] == OwnFeed.ID; val others = Feed.providers(ctx)
            only(own && others.isNotEmpty(), str(R.string.feed_from)) { choice(P.feedNext, str(R.string.feed_next), mapOf("" to str(R.string.none)) + others) { reload() } }
            only(p[P.feed].isNotEmpty(), str(R.string.feed_from)) { switch(P.feedAnywhere, str(R.string.feed_anywhere), str(R.string.feed_anywhere_about)); switch(P.feedOver, str(R.string.feed_over), str(R.string.feed_over_about)) }
            only(p[P.feed] in others || own && p[P.feedNext] in others, str(R.string.feed_from)) { choice(P.feedTheme, str(R.string.feed_theme), mapOf("MODE" to str(R.string.feed_theme_mira), "LIGHT" to str(R.string.light_mode), "DARK" to str(R.string.page_night))) }
            only(own, str(R.string.feed_from)) {
                many(P.feedParts, str(R.string.feed_shows), mapOf("CLOCK" to str(R.string.feed_clock), "SEARCH" to str(R.string.search_bar), "CARDS" to str(R.string.page_cards), "APPS" to str(R.string.frequent_apps), "SHORTCUTS" to str(R.string.shortcuts_row), "NOTICES" to str(R.string.notifications))) { reload() }
                val on = p[P.feedParts]
                only("APPS" in on, str(R.string.feed_shows)) { slider(P.feedAppRows, str(R.string.feed_app_rows), 1, 4) }; only("SHORTCUTS" in on, str(R.string.feed_shows)) { slider(P.feedShortcutRows, str(R.string.feed_shortcut_rows), 1, 3) }
                switch(P.feedKeyboard, str(R.string.feed_keyboard), str(R.string.feed_keyboard_about))
                color(P.feedColor, str(R.string.background_color), auto = { p[P.drawerColor] }); only(p[P.nightMode] != "OFF", str(R.string.page_night)) { color(P.feedColorDark, str(R.string.feed_color_dark), auto = { Look(ctx, p, true).drawer }) }
                only("CARDS" in on, str(R.string.feed_shows)) { link(str(R.string.page_cards), str(R.string.page_cards_about)) { go("cards") } }
                if ("NOTICES" in on && !BadgeService.enabled(ctx)) link(str(R.string.allow_notifications), str(R.string.allow_notifications_about)) { ask(Access.NOTIFICATIONS) }
            }
            note((if (own) listOf(R.string.feed_swipe) else listOf(R.string.feed_swipe, R.string.feed_own_about, R.string.feed_about)).joinToString("\n\n") { str(it) }) }
        else -> {
            sample(P.desktopCell)
            section(str(R.string.layout)) { sub("home_grid"); sub("home_edges"); sub("home_widgets"); sub("home_cell"); sub("home_bar") }
            section(str(R.string.pages)) { sub("home_scroll"); sub("home_indicator"); sub("home_feed") }
            section(str(R.string.changes)) { switch(P.desktopLock, str(R.string.lock_layout), str(R.string.lock_about)); switch(P.autoAddApps, str(R.string.auto_add)); switch(P.undoBar, str(R.string.undo_bar), str(R.string.undo_bar_about)); switch(P.dropTargets, str(R.string.drop_targets), str(R.string.drop_targets_about)) }
        }
    } }

    private fun dock(part: String) { when (part) {
        "cell" -> cell(P.dockCell)
        "corners" -> { slider(P.dockRadius, str(R.string.corner_radius), 0, Palette.CORNERS.getValue(P.dockRadius), "dp"); many(P.dockCorners, str(R.string.rounded_corners), names(CORNERS)) }
        "space" -> { slider(P.dockPadW, str(R.string.side_padding), 0, 48, "dp"); slider(P.dockPadH, str(R.string.vertical_padding), 0, 32, "dp") }
        else -> {
            sample(P.dockCell); switch(P.dockEnabled, str(R.string.show_dock)) { again() }
            only(p[P.dockEnabled], str(R.string.show_dock)) {
                section(str(R.string.layout)) { slider(P.dockCols, str(R.string.icons_per_page), 2, 12); slider(P.dockPages, str(R.string.pages), 1, 5); switch(P.dockInfinite, str(R.string.infinite_scroll)); switch(P.dockKeepPage, str(R.string.remember_position))
                    sub("dock_cell") }
                section(str(R.string.background)) { surface("DOCK", str(R.string.background_color)); sub("dock_corners"); if (!p[P.glass]) switch(P.dockShadow, str(R.string.shadow)); switch(P.dockBehindBar, str(R.string.dock_behind_bar)); sub("dock_space") }
                section(str(R.string.behaviour)) {
                    switch(P.dockOverlay, str(R.string.dock_overlay), str(R.string.dock_overlay_about)) { again() }
                    only(p[P.dockOverlay], str(R.string.dock_overlay)) { switch(P.dockAutoClose, str(R.string.dock_auto_close)) }
                }
                // Anything larger than a phone has room for it at the bottom either way.
                if (resources.configuration.smallestScreenWidthDp < 600) section(str(R.string.landscape)) { choice(P.dockSide, str(R.string.placement), mapOf("RIGHT" to str(R.string.right_side), "LEFT" to str(R.string.left_side), "BOTTOM" to str(R.string.bottom)), pictures = { l -> l.map { OnItsSide(ctx, it) } }) }
            }
        }
    } }

    private fun drawer(part: String) { when (part) {
        "order" -> { choice(P.drawerSort, str(R.string.sort_by), mapOf("NAME" to str(R.string.order_name), "USAGE" to str(R.string.order_used), "INSTALL" to str(R.string.order_newest))); switch(P.drawerFoldersFirst, str(R.string.folders_first)) }
        "missing" -> { switch(P.drawerMissing, str(R.string.show_missing), str(R.string.missing_apps_about)); choice(P.missingShape, str(R.string.missing_shape), mapOf("SAME" to str(R.string.missing_shape_same)) + shapes(), pictures = inShapes(P.missingShape)) }
        "tabs" -> {
            sample(P.drawerCell); switch(P.drawerTabs, str(R.string.show_tabs)) { again() }
            only(p[P.drawerTabs], str(R.string.show_tabs)) {
                switch(P.drawerWorkTab, str(R.string.work_tab), str(R.string.work_tab_about)); switch(P.drawerWidgets, str(R.string.widgets_tab), str(R.string.widgets_tab_about))
                switch(P.drawerIsolate, str(R.string.isolate_tabs), str(R.string.isolate_tabs_about))
                choice(P.drawerTabStyle, str(R.string.tab_style), mapOf("PLAIN" to str(R.string.tab_plain), "CLASSIC" to str(R.string.tab_classic), "LINE" to str(R.string.tab_line), "BUBBLE" to str(R.string.tab_bubble), "OUTLINE" to str(R.string.outline), "DOT" to str(R.string.tab_dot)), pictures = { l -> l.map { Tabbing(ctx, it) } })
                choice(P.drawerTabPosition, str(R.string.tab_position), mapOf("TOP" to str(R.string.top), "BOTTOM" to str(R.string.bottom)), pictures = { l -> l.map { Tabbing(ctx, p[P.drawerTabStyle], it) } })
            }
        }
        "rows" -> { switch(P.drawerFrequent, str(R.string.frequent_row)); switch(P.drawerShortcuts, str(R.string.shortcuts_row)) }
        "grid" -> {
            fun rows(x: Pref<Int>, from: Int, to: Int) = only(p[P.drawerStyle] == "HORIZONTAL", str(R.string.drawer_style)) { slider(x, str(R.string.rows), from, to) }
            rows(P.drawerRows, 2, 14); slider(P.drawerCols, str(R.string.columns), 2, 12); slider(P.drawerPadW, str(R.string.side_padding), 0, 48, "dp")
            section(str(R.string.landscape)) { rows(P.drawerRowsLand, 1, 10); slider(P.drawerColsLand, str(R.string.columns), 2, 16) }
        }
        "cell" -> cell(P.drawerCell)
        "colours" -> {
            sample(P.drawerCell); surface("DRAWER", str(R.string.background_color)); only(p[P.drawerSearch] != "NONE", str(R.string.search_bar_position)) { surface("DRAWER_SEARCH", str(R.string.search_field)) }
            switch(P.drawerCards, str(R.string.card_background)) { again() }; only(p[P.drawerCards], str(R.string.card_background)) { switch(P.drawerCardEach, str(R.string.card_each)); surface("DRAWER_CARD", str(R.string.card_color)) }
        }
        "search" -> {
            sample(P.drawerCell); choice(P.drawerSearch, str(R.string.search_bar_position), mapOf("TOP" to str(R.string.top), "BOTTOM" to str(R.string.bottom), "NONE" to str(R.string.none))) { reload() }
            only(p[P.drawerSearch] != "NONE", str(R.string.search_bar_position)) { 
                switch(P.drawerPersistentSearch, str(R.string.open_keyboard)); slider(P.drawerSearchRadius, str(R.string.corner_radius), 0, Palette.CORNERS.getValue(P.drawerSearchRadius), "dp"); switch(P.drawerSearchOutline, str(R.string.outline)); switch(P.drawerSearchShadow, str(R.string.shadow)); switch(P.drawerSearchPlain, str(R.string.bar_plain), str(R.string.bar_plain_about))
                many(P.drawerSearchButtons, str(R.string.bar_buttons), barButtons() - "DRAWER") { reload() }; date(P.drawerSearchButtons)
            }
            many(P.drawerMenu, str(R.string.drawer_buttons), mapOf("SEARCH" to str(R.string.search), "STORE" to str(R.string.app_store), "MENU" to str(R.string.menu))) { reload() }
            only("MENU" in p[P.drawerMenu], str(R.string.drawer_buttons)) { link(str(R.string.menu_entries), DrawerEntry.used(p).joinToString { str(it.called(p)) }.ifEmpty { str(R.string.none) }) { go("drawer_menu") } }
        }
        "menu" -> {
            note(str(R.string.sort_about)); val now = DrawerEntry.all(p).toMap(LinkedHashMap())
            fun save(order: List<String> = now.keys.map { it.name }) { p[P.drawerEntries] = DrawerEntry.write(order.map { n -> DrawerEntry.valueOf(n).let { it to now.getValue(it) } }) }
            val all = Sorting(moved = ::save); val tint = android.content.res.ColorStateList.valueOf(ctx.colorOf(android.R.attr.textColorSecondary))
            for ((x, on) in now.toMap()) target.addPreference(SortRow(ctx, x.name, all, str(x.called(p)), null, { v -> v.setImageResource(x.symbol); v.imageTintList = tint; v.scaleType = android.widget.ImageView.ScaleType.CENTER }, on, { now[x] = it; save(all.rows.map { r -> r.id }) }))
        }
        "scroll" -> { switch(P.drawerFastScroll, str(R.string.fast_scrollbar)); choice(P.drawerEffect, str(R.string.scroll_effect), names(EFFECTS), pictures = playing(Motion.Kind.PAGES)); switch(P.drawerInfinite, str(R.string.infinite_scroll)); switch(P.drawerKeepPosition, str(R.string.remember_position)) }
        "open" -> {
            choice(P.drawerAnimation, str(R.string.opening_animation), mapOf("SLIDE" to str(R.string.anim_slide), "FADE" to str(R.string.anim_fade), "ZOOM" to str(R.string.anim_zoom), "CIRCLE" to str(R.string.anim_circle), "NONE" to str(R.string.none)), pictures = playing(Motion.Kind.DRAWER))
            choice(P.drawerPull, str(R.string.pull_down), mapOf("CLOSE" to str(R.string.pull_close), "SEARCH" to str(R.string.pull_search)))
            switch(P.drawerFollow, str(R.string.drawer_follow), str(R.string.drawer_follow_about)); switch(P.drawerCloseOnLaunch, str(R.string.close_after_open))
        }
        else -> {
            sample(P.drawerCell)
            section(str(R.string.apps)) {
                link(str(R.string.tabs_and_folders), str(R.string.tabs_and_folders_about)) { startActivity(Intent(ctx, GroupsActivity::class.java)) }
                link(str(R.string.hidden_apps), count(R.plurals.n_hidden, app.store.hidden.size)) {
                    Pickers.apps(ctx, str(R.string.hide_apps), app.store.hidden, original = true) { chosen -> app.apps.all.map { it.key }.filter { (it in chosen) != (it in app.store.hidden) }.forEach { app.store.setHidden(it, it in chosen) }; reload() }
                }
                sub("drawer_order"); switch(P.drawerSmart, str(R.string.smart_folders), str(R.string.smart_folders_about)) { if (it) toast(count(R.plurals.n_sorted, SmartFolders.fill(app))) }
                sub("drawer_missing"); sub("drawer_tabs"); sub("drawer_rows")
            }
            section(str(R.string.layout)) {
                choice(P.drawerStyle, str(R.string.drawer_style), mapOf("VERTICAL" to str(R.string.style_vertical), "HORIZONTAL" to str(R.string.style_horizontal), "LIST" to str(R.string.style_list))) { reload() }
                sub("drawer_grid"); sub("drawer_cell"); sub("drawer_colours")
            }
            section(str(R.string.behaviour)) { sub("drawer_search"); sub("drawer_scroll"); sub("drawer_open") }
        }
    } }

    private fun folders(part: String) { when (part) {
        "icon" -> {
            sample(P.folderCell); choice(P.folderIconShape, str(R.string.background_shape), mapOf("NONE" to str(R.string.none)) + shapes(), pictures = { v -> v.map { folderTile(ctx, p[P.folderPreview], p.shape(P.folderIconShape, it)) } }) { app.icons.refresh(); reload() }; dial(P.folderIconShape, P.folderDials)
            only(p[P.folderIconShape] != "NONE", str(R.string.background_shape)) {
                switch(P.folderMatch, str(R.string.match_window)) { again() }; only(!p[P.folderMatch], str(R.string.match_window)) { surface("FOLDER_ICON", str(R.string.background_color)) }
                switch(P.folderIconOutline, str(R.string.outline)) { again() }; only(p[P.folderIconOutline], str(R.string.outline)) { slider(P.folderIconLine, str(R.string.outline_width), 50, 400, str(R.string.percent), 25) }
                switch(P.folderInside, str(R.string.folder_inside), str(R.string.folder_inside_about))
            }
        }
        "grid" -> { slider(P.folderCols, str(R.string.columns), 2, 9); slider(P.folderRows, str(R.string.rows_at_least), 1, 9)
            choice(P.folderScroll, str(R.string.scroll_direction), mapOf("VERTICAL" to str(R.string.vertical), "HORIZONTAL" to str(R.string.style_horizontal))) }
        "window" -> {
            sample(P.folderCell); surface("FOLDER", str(R.string.background_color))
            only(p[P.folderStyle] == "IMMERSIVE", str(R.string.popup_style)) { switch(P.folderCard, str(R.string.folder_card)) { again() }; switch(P.folderLow, str(R.string.folder_low)) }
            only(p[P.folderStyle] == "WINDOW" || p[P.folderCard], str(R.string.popup_style)) { slider(P.folderRadius, str(R.string.corner_radius), 0, Palette.CORNERS.getValue(P.folderRadius), "dp"); if (!p[P.glass]) switch(P.folderShadow, str(R.string.shadow)) }
        }
        "name" -> { switch(P.folderTitle, str(R.string.show_name)) { again() }; only(p[P.folderTitle], str(R.string.show_name)) { choice(P.folderTitleAt, str(R.string.name_position), mapOf("TOP" to str(R.string.top), "BOTTOM" to str(R.string.bottom))) } }
        "animation" -> {
            choice(P.folderAnimation, str(R.string.folder_animation), mapOf("ZOOM" to str(R.string.anim_grow), "POP" to str(R.string.anim_pop), "CIRCLE" to str(R.string.anim_circle), "FADE" to str(R.string.anim_fade), "SLIDE" to str(R.string.anim_slide_up),
                "UNFOLD" to str(R.string.anim_unfold), "FLIP" to str(R.string.anim_flip), "NONE" to str(R.string.none)), pictures = playing(Motion.Kind.FOLDER)) { view?.post(::reload) }
            only(p[P.folderAnimation] != "NONE", str(R.string.folder_animation)) { slider(P.folderAnimationMs, str(R.string.folder_animation_ms), 100, 1000, "ms", 20) }
        }
        "cell" -> cell(P.folderCell)
        else -> {
            sample(P.folderCell)
            section(str(R.string.icon)) { folderPreview(); sub("folders_icon") }
            section(str(R.string.open_folder)) { choice(P.folderStyle, str(R.string.popup_style), mapOf("WINDOW" to str(R.string.window), "IMMERSIVE" to str(R.string.full_screen))) { reload() }
                sub("folders_grid"); sub("folders_window"); sub("folders_name"); sub("folders_cell"); sub("folders_animation"); switch(P.folderGrey, str(R.string.grey_behind)) }
        }
    } }

    /** The place whose icon size and names the page about icons shows. */
    private var place = 0

    /** What can be done with icons that are to be made like the others: in the frame of a pack, or in the icon shape. */
    private val framed get() = mapOf("FILL" to str(R.string.frame_fill), "CONTINUE" to str(R.string.fill_experimental), "MATCH" to str(R.string.frame_match), "NONE" to str(R.string.frame_none), "PACK" to str(R.string.frame_pack))
    private val shaped get() = mapOf("FILL" to str(R.string.shape_fill), "CONTINUE" to str(R.string.fill_experimental), "MATCH" to str(R.string.frame_match))
    /** One of these to choose, each with a picture. [kinds]: those that make a difference now. [alone]: there is no pack. */
    private fun ways(title: String, ways: Map<String, String>, kinds: List<String>, alone: Boolean = false) {
        var pick: (String) -> Unit = {}; fun choose(w: String) = pick(w)
        fun kind(w: String) = w.takeIf { it in kinds } ?: kinds[0]
        if (bare) choice(P.iconFrames, title, ways) else section(title) {
            val rows = ways.filterKeys { indexing || it in kinds }.map { (w, name) -> w to WayRow(ctx, name, w == kind(p[P.iconFrames])) { choose(w) }.add(name) }.toMap()
            // The list stays as it is: building it anew would make it flash.
            pick = { w -> if (w != kind(p[P.iconFrames])) p[P.iconFrames] = w; rows.forEach { (k, r) -> r.chosen = k == w } }
            if (!indexing) app.icons.eachWay((app.apps.frequent(8) + app.apps.visible()).distinctBy { it.key }, kinds, alone) { w, l -> rows[w]?.icons = l }
            if (!indexing && !alone && !app.icons.framesInPack) LongText(ctx).add("", str(R.string.frames_none_note)) { isSelectable = false }
        }
        fun tune() = link(str(R.string.fill_tune), str(R.string.fill_tune_about)) { go("fill") }
        if (indexing || bare) only(p[P.iconFrames] == "CONTINUE", title) { tune() }
        else tune().let { t -> t.isVisible = p[P.iconFrames] == "CONTINUE"; val before = pick; pick = { w -> before(w); t.isVisible = w == "CONTINUE" } }
    }

    private fun icons(part: String) { when (part) {
        "uncovered" -> {
            sample(P.desktopCell, ways = true); switch(P.maskUnthemed, str(R.string.style_uncovered)) { again() }
            only(p[P.maskUnthemed], str(R.string.style_uncovered)) { ways(str(R.string.icon_frames), if (indexing || app.icons.framesInPack) framed else shaped, app.icons.ways) }
        }
        "older" -> {
            sample(P.desktopCell, older = true); switch(P.reshapeLegacy, str(R.string.reshape_older)) { again() }; switch(P.roundLegacy, str(R.string.prefer_round))
            // With a pack, that is on the page about icons which are not in it.
            if (p[P.iconPack].isEmpty()) only(p[P.reshapeLegacy], str(R.string.reshape_older)) { ways(str(R.string.reshape_how), shaped, Icons.SHAPED, alone = true) }
        }
        "studio" -> studio()
        "move" -> { switch(P.iconBounce, str(R.string.icon_bounce)); switch(P.iconPulse, str(R.string.icon_pulse), str(R.string.icon_layers_about)); switch(P.iconParallax, str(R.string.icon_parallax), str(R.string.icon_layers_about)); switch(P.wiggle, str(R.string.wiggle)) }
        else -> {
            sample(P.desktopCell, look = true)
            section(str(R.string.look)) {
                link(str(R.string.icon_pack), IconPack.installed(ctx)[p[P.iconPack]] ?: str(R.string.none)) { go("packs") }; only(p[P.iconPack].isNotEmpty(), str(R.string.icon_pack)) { sub("icons_uncovered") }
                shape()
                corners()
                iconStyle()
                only(app.store.ownIcons, str(R.string.own_icons_reset)) { link(str(R.string.own_icons_reset)) {
                    // It is close to the sliders, and picking all of them again would take long.
                    Question(ctx).setTitle(str(R.string.own_icons_reset)).setMessage(str(R.string.own_icons_question)).setNegativeButton(android.R.string.cancel, null).setPositiveButton(str(R.string.reset)) { _, _ ->
                        val back = app.store.resetIcons(); fun show() { app.icons.forgetAll(); app.changed(); reload() }
                        show(); activity?.let { Undo(it).offer(str(R.string.own_icons_gone)) { back(); show() } }
                    }.show()
                } }
            }
            section(str(R.string.size_and_names)) {
                val all = listOf(P.desktopCell to R.string.page_home, P.dockCell to R.string.page_dock, P.drawerCell to R.string.action_app_drawer, P.folderCell to R.string.folders)
                if (!indexing) Chips(ctx, quiet = true).add(str(R.string.size_and_names)) {
                    isPersistent = false; entryValues = Array(4) { "$it" }; entries = all.map { str(it.second) }.toTypedArray(); value = "$place"
                    setOnPreferenceChangeListener { _, v -> place = v.toString().toInt(); again(); true }
                }
                size(all[place].first); switch(all[place].first.label, str(R.string.show_labels)) { again() }
                only(p[all[place].first.label], str(R.string.show_labels)) { sub(listOf("home_names", "dock_names", "drawer_names", "folders_names")[place]) }
            }
            section(str(R.string.fine_tuning)) { switch(P.normalizeIcons, str(R.string.even_sizes)); switch(P.iconShadow, str(R.string.icon_shadow)); switch(P.clockSeconds, str(R.string.clock_seconds), str(R.string.clock_seconds_about)); sub("icons_older"); sub("icons_move") }
            section(str(R.string.app_name)) { ownIcon() }
        }
    } }

    /** The picker was opened for Mira itself. */
    private var pendingOwn = false
    /** What the user has picked for Mira, in the app drawer or here. */
    private fun ownPicture() = app.store.overrides[OwnIcon.wanted(p).key(ctx)]?.icon
    private fun ownIcon(picture: ByteArray?) {
        val key = OwnIcon.wanted(p).key(ctx); app.store.setOverride(AppOverride(key, app.store.overrides[key]?.title, picture)); app.apps.again(ctx.packageName); reload()
    }

    /** Pictures show each as it is, whatever style icons have: with some, all of these are the same. */
    private fun ownIcon() {
        val custom = "CUSTOM"; val mine = ownPicture(); fun own() = mine?.let { app.icons.unstyled(it, p.shape(P.iconShape)) }
        fun picture(i: OwnIcon) = i.picture(ctx)?.let(app.icons::plain)
        choice(P.ownIcon, str(R.string.own_icon), OwnIcon.entries.associate { it.name to str(it.title) } + (custom to str(R.string.own_icon_custom)), pictures = { all -> all.map { v -> ImageView(ctx).apply {
            if (v != custom) setImageBitmap(picture(OwnIcon.valueOf(v))) else own()?.let { setImageBitmap(it) } ?: run { setImageResource(R.drawable.ic_picture); scaleType = ImageView.ScaleType.CENTER; imageTintList = android.content.res.ColorStateList.valueOf(ctx.paint?.text ?: ctx.colorOf(android.R.attr.textColorPrimary)) }
        } } }).apply {
            isPersistent = false; value = if (mine != null) custom else OwnIcon.wanted(p).name; (this as Tiles).asks = custom
            if (!indexing && !bare) { icon = (own() ?: picture(OwnIcon.wanted(p)))?.let { android.graphics.drawable.BitmapDrawable(resources, it) }; isIconSpaceReserved = true }
            setOnPreferenceChangeListener { _, v ->
                if (v == custom) { pendingOwn = true; pick.launch(PickerActivity.icon(ctx, android.content.ComponentName(ctx.packageName, SettingsScreen::class.java.name))); false }
                else { if (mine != null) app.store.setOverride(AppOverride(OwnIcon.wanted(p).key(ctx), app.store.overrides[OwnIcon.wanted(p).key(ctx)]?.title, null)); p[P.ownIcon] = v.toString(); if (!OwnIcon.wear(app, activity as? SettingsScreen)) app.apps.again(ctx.packageName); again(); true }
            }
        }
        if (mine != null) note(str(R.string.own_icon_note))
    }

    /** Android's own icons in one colour are a style like the others, though they are kept as a setting of their own. */
    private fun iconStyle() {
        val themed = "THEMED"
        choice(P.iconStyle, str(R.string.icon_style), mapOf("NORMAL" to str(R.string.icon_style_normal)) + (if (Support.themedIcons) mapOf(themed to str(R.string.themed_icons)) else emptyMap()) +
            mapOf("GLYPH" to str(R.string.icon_style_glyph), "LIQUID" to str(R.string.icon_style_liquid), "GLASS_COLOR" to str(R.string.icon_style_glass_color), "GLASS" to str(R.string.icon_style_glass), Icons.STUDIO to str(R.string.icon_style_studio)), pictures = { styles ->
            val all = styles.map { ImageView(ctx).apply { setTag(R.id.tile_ground, 0xFF55608A.toInt()) } }
            app.icons.inStyles((app.apps.frequent(12) + app.apps.visible()).distinctBy { it.key }, styles) { i, b -> all[i].setImageBitmap(b) }; all
        }).apply {
            isPersistent = false; value = if (Support.themedIcons && p[P.iconStyle] == "NORMAL" && p[P.monochrome]) themed else p[P.iconStyle]
            setOnPreferenceChangeListener { _, v -> p[P.monochrome] = v == themed; p[P.iconStyle] = if (v == themed) "NORMAL" else v.toString(); again(); true }
        }
        val now = Support.themedIcons && p[P.iconStyle] == "NORMAL" && p[P.monochrome]
        only(now, str(R.string.icon_style)) { switch(P.themeAll, str(R.string.theme_all_icons), str(R.string.theme_all_icons_about)) }
        only(now || p[P.iconStyle] != "NORMAL", str(R.string.icon_style)) { switch(P.styleOwnIcons, str(R.string.style_own_icons), str(R.string.style_own_icons_about)) }
        link(str(R.string.icon_studio), str(R.string.icon_studio_about)) { go("icons_studio") }
        only(p[P.iconStyle] == "GLYPH", str(R.string.icon_style)) {
            val many = p[P.iconManyTiles]; if (!many) color(P.iconTile, str(R.string.icon_tile)); color(P.iconGlyph, str(R.string.icon_glyph))
            switch(P.iconManyTiles, str(R.string.icon_many), str(R.string.icon_many_about)) { again() }
            only(many, str(R.string.icon_many)) { P.iconTiles.forEachIndexed { i, x -> color(x, str(R.string.icon_many_n, i + 1)) } }
        }
    }

    /** Icons of the user's own design. What is changed here is seen at once, and is what icons look like from then on. */
    private fun studio() {
        sample(P.desktopCell, look = true, rows = if (resources.configuration.screenHeightDp >= 640) 2 else 1); val on = p[P.iconStyle] == Icons.STUDIO; val use = { p[P.monochrome] = false; p[P.iconStyle] = Icons.STUDIO }
        /** An app with each choice, and all else as it is now. */
        fun made(of: (String) -> Studio.Design): (List<String>) -> List<View> = { l ->
            val all = l.map { ImageView(ctx).apply { setTag(R.id.tile_ground, 0xFF3F4660.toInt()) } }; app.icons.inDesigns((app.apps.frequent(12) + app.apps.visible()).distinctBy { it.key }, l.map(of)) { i, b -> all[i].setImageBitmap(b) }; all
        }
        val now = Studio.design { p[it] }; val looks = Looks.entries.filter { it != Looks.WALLPAPER || Paper.now?.picture != null || indexing }
        Tiles(ctx, made { Looks.valueOf(it).design() }).add(str(R.string.studio_start), str(R.string.studio_start_about)).apply {
            isPersistent = false; dialogTitle = title; entryValues = looks.map { it.name }.toTypedArray(); entries = looks.map { str(it.title) }.toTypedArray(); value = looks.firstOrNull { on && it.on(p) }?.name; if (entry != null) summary = entry
            setOnPreferenceChangeListener { _, v -> if (v != null) { use(); Looks.valueOf(v.toString()).put(p); again() }; true }
        }
        link(str(R.string.studio_surprise), str(R.string.studio_surprise_about)) { past.note(); use(); Looks.surprise(p); past.note(); again() }
        val places = mapOf("BOTH" to str(R.string.studio_both), "TILE" to str(R.string.studio_only_tile), "SYMBOL" to str(R.string.studio_only_symbol)); val name = str(R.string.icon_studio)
        fun percent(x: Pref<Int>, title: Int, lo: Int = 0, hi: Int = 100) = slider(x, str(title), lo, hi, str(R.string.percent), 5)
        only(on, name) {
            val whole = p[P.studioTile] == "KEEP"
            section(str(R.string.background)) {
                choice(P.studioTile, str(R.string.background), mapOf("KEEP" to str(R.string.studio_keep), "NONE" to str(R.string.none), "COLOR" to str(R.string.icon_style_glyph), "MANY" to str(R.string.studio_many), "SAME" to str(R.string.studio_same), "OWN" to str(R.string.studio_own), "DEEP" to str(R.string.studio_deep), "PALE" to str(R.string.studio_pale)), pictures = made { now.copy(tile = it) }) { reload() }
                only(p[P.studioTile] != "NONE", str(R.string.background)) { shape(); corners() }
                only(p[P.studioTile] == "COLOR", str(R.string.background)) { color(P.iconTile, str(R.string.icon_tile)) }
                only(p[P.studioTile] == "MANY", str(R.string.background)) { P.iconTiles.forEachIndexed { i, x -> color(x, str(R.string.icon_many_n, i + 1)) } }
                only(!whole && p[P.studioTile] != "NONE", str(R.string.background)) { switch(P.studioGlass, str(R.string.studio_glass), str(R.string.studio_glass_about)) { again() }; only(p[P.studioGlass], str(R.string.studio_glass)) { percent(P.studioDense, R.string.opacity, 5, 95) } }
            }
            only(!whole, str(R.string.background)) { section(str(R.string.studio_symbol)) {
                choice(P.studioInk, str(R.string.colour), mapOf("OWN" to str(R.string.studio_own_colors), "MAIN" to str(R.string.studio_own), "COLOR" to str(R.string.icon_style_glyph), "TILE" to str(R.string.studio_like_tile)), pictures = made { now.copy(ink = it) }) { reload() }
                only(p[P.studioInk] == "COLOR" || p[P.studioTile] == "NONE" && p[P.studioInk] == "TILE", str(R.string.colour)) { color(P.iconGlyph, str(R.string.icon_glyph)) }
                percent(P.studioSize, R.string.studio_size, 50, 160); switch(P.studioLines, str(R.string.studio_lines)) { again() }; only(p[P.studioLines], str(R.string.studio_lines)) { slider(P.studioLine, str(R.string.outline_width), 2, 16) }
                choice(P.studioRelief, str(R.string.studio_relief), mapOf("FLAT" to str(R.string.studio_flat), "RAISED" to str(R.string.studio_raised), "CARVED" to str(R.string.studio_carved), "GLOW" to str(R.string.studio_glow)), pictures = made { now.copy(relief = it) }) { reload() }
                only(p[P.studioRelief] != "FLAT", str(R.string.studio_relief)) { percent(P.studioDepth, R.string.studio_depth) }
            } }
            section(str(R.string.studio_edge)) {
                choice(P.studioEdge, str(R.string.studio_edge), mapOf("NONE" to str(R.string.none), "LINE" to str(R.string.studio_line), "GLOW" to str(R.string.studio_glow)), pictures = made { now.copy(edge = it) }) { reload() }
                only(p[P.studioEdge] != "NONE", str(R.string.studio_edge)) { slider(P.studioEdgeWidth, str(R.string.outline_width), 1, 12); color(P.studioEdgeColor, str(R.string.outline_colour), auto = { p[P.iconGlyph] }) }
            }
            section(str(R.string.studio_texture)) {
                choice(P.studioTexture, str(R.string.studio_texture), mapOf("NONE" to str(R.string.none), "PAPER" to str(R.string.look_paper), "LEATHER" to str(R.string.look_leather), "FABRIC" to str(R.string.studio_fabric), "WOOD" to str(R.string.look_wood), "METAL" to str(R.string.look_metal), "STONE" to str(R.string.look_stone)) +
                    if (Paper.now?.picture != null || p[P.studioTexture] == "WALLPAPER") mapOf("WALLPAPER" to str(R.string.menu_wallpaper)) else emptyMap(), pictures = made { now.copy(texture = it) }) { reload() }
                only(p[P.studioTexture] != "NONE", str(R.string.studio_texture)) { if (!whole) choice(P.studioTextureOn, str(R.string.studio_where), places, pictures = made { now.copy(textureOn = it) }); percent(P.studioGrain, R.string.studio_grain); percent(P.studioStrength, R.string.studio_strength) }
            }
            section(str(R.string.studio_filter)) {
                choice(P.studioFilter, str(R.string.studio_filter), Studio.FILTERS.zip(listOf(R.string.none, R.string.filter_pastel, R.string.filter_vivid, R.string.filter_mono, R.string.filter_invert, R.string.look_vintage, R.string.filter_sunset, R.string.filter_forest, R.string.filter_ice, R.string.filter_candy)).associate { (k, v) -> k to str(v) }, pictures = made { now.copy(filter = it) }) { reload() }
                only(p[P.studioFilter] != "NONE", str(R.string.studio_filter)) { if (!whole) choice(P.studioFilterOn, str(R.string.studio_where), places, pictures = made { now.copy(filterOn = it) }); percent(P.studioMuch, R.string.studio_strength) }
            }
        }
        if (!bare && !indexing) link(str(R.string.save_this_look)) { saveLook() }
    }

    private fun oneColor() = color(P.oneColor, str(R.string.one_color), auto = { Look(ctx, p).drawer }) { false }.apply {
        summary = if (p[P.oneColor] == 0) str(R.string.one_color_about) else "#%06X".format(p[P.oneColor] and 0xFFFFFF)
        setOnPreferenceClickListener { Pickers.color(ctx, str(R.string.one_color), p[P.oneColor], if (p[P.oneColor] == 0) null else 0xFF6B8FD6.toInt(), { p[P.oneColor] = 0; again() }) { c -> p[P.wallpaperExcept] = emptySet(); p[P.wallpaperColors] = false; p[P.oneColor] = c or 0xFF000000.toInt(); again() }; true }
    }

    override fun onPause() { if (inStudio) past.leave(steps); super.onPause() }
    private val past get() = Past.of(app)
    private val steps: () -> Unit = { view?.post { if (isAdded) { activity?.invalidateOptionsMenu(); reload() } } }
    private val inStudio get() = arguments?.getString("page") in STUDIOS

    /** All that makes up a look, in one place and next to a picture of it. */
    private fun themeStudio() {
        keep("look") { framed(LookSample(ctx), ctx.dp((resources.configuration.screenHeightDp * .36f).coerceIn(170f, 330f))) }
        fun whole(f: () -> Unit) { past.note(); f(); past.note(); again() }
        val all = Themes(app); val ready = (all.all().values + all.ready()).flatMap { t -> t.looks.map { t to it } }; val small = ctx.applicationContext
        Tiles(ctx) { l -> l.map { i -> val t = ready[i.toInt()].second
            ImageView(ctx).apply { minimumWidth = ctx.dp(90); minimumHeight = ctx.dp(160); clipToOutline = true; outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, v.width, v.height, v.dp(10).toFloat()) }
                LookSample.painter.execute { val b = try { ThemePicture.draw(small, t, small.dp(90), small.dp(160)) } catch (_: RuntimeException) { null }; post { setImageBitmap(b) } } } } }.add(str(R.string.studio_start), str(R.string.theme_start_about)).apply {
            isPersistent = false; dialogTitle = title; entryValues = ready.indices.map { "$it" }.toTypedArray(); entries = ready.map { (s, t) -> s.name.ifEmpty { str(R.string.unnamed_theme) } + if (t.variantName.isEmpty()) "" else " · " + t.variantName }.toTypedArray()
            // Only what it looks like. The wallpaper and the icon pack are the user's, and the theme is not the one in use, as it is about to be changed.
            setOnPreferenceChangeListener { _, v -> if (v != null) whole { p.putAll(ready[v.toString().toInt()].second.settings - P.iconPack.key, clearFirst = false) }; false }
        }
        link(str(R.string.studio_surprise), str(R.string.theme_surprise_about)) { whole { Palette.surprise(p, Wall.main(ctx)) } }
        section(str(R.string.colours)) {
            val wall = Wall.main(ctx); val from = p[P.paletteFrom].takeIf { it != 0 } ?: wall ?: 0xFF4A78D0.toInt()
            Tiles(ctx) { l -> l.map { Palette.Swatch(ctx, Palette.valueOf(it).colors(from)) } }.add(str(R.string.palette), str(R.string.palette_about)).apply {
                isPersistent = false; dialogTitle = title; entryValues = Palette.entries.map { it.name }.toTypedArray(); entries = Palette.entries.map { str(it.title) }.toTypedArray(); value = Palette.entries.firstOrNull { it.on(p, from) }?.name; if (entry != null) summary = entry
                setOnPreferenceChangeListener { _, v -> if (v != null) whole { Palette.valueOf(v.toString()).put(p, from) }; true }
            }
            // The palette that is in use follows it at once.
            Preference(ctx).add(str(R.string.palette_from), if (p[P.paletteFrom] == 0) str(if (wall != null) R.string.palette_wallpaper else R.string.color_automatic) else "#%06X".format(from and 0xFFFFFF)).apply {
                icon = Pickers.swatch(ctx, from); isIconSpaceReserved = true; val now = Palette.entries.firstOrNull { it.on(p, from) }
                fun take(c: Int) = whole { p[P.paletteFrom] = c; now?.put(p, c.takeIf { it != 0 } ?: wall ?: 0xFF4A78D0.toInt()) }
                setOnPreferenceClickListener { Pickers.color(ctx, str(R.string.palette_from), from, if (p[P.paletteFrom] == 0) null else wall ?: 0xFF4A78D0.toInt(), { take(0) }) { c -> take(c or 0xFF000000.toInt()) }; true }
            }
            if (Support.wallpaperColors) switch(P.wallpaperColors, str(R.string.wallpaper_colours), str(R.string.wallpaper_colors_about)) { p[P.wallpaperExcept] = emptySet(); p[P.oneColor] = 0; again() }
            oneColor(); switch(P.glass, str(R.string.glass), str(R.string.glass_about)); choice(P.nightMode, str(R.string.page_night), nights(), quiet = true) { reload() }
            if (Paper.settable(ctx)) link(str(R.string.menu_wallpaper)) { go("wallpaper") }
        }
        section(str(R.string.icons)) {
            link(str(R.string.icon_studio), str(R.string.icon_studio_about)) { go("icons_studio") }
            shape(); corners()
            val cells = listOf(P.desktopCell, P.dockCell, P.drawerCell, P.folderCell)
            ListPreference(ctx).add(str(R.string.label_font)).apply { isPersistent = false; dialogTitle = title; entryValues = fonts.keys.toTypedArray(); entries = fonts.map { (font, name) -> SpannableString(name).apply { setSpan(TypefaceSpan(font), 0, length, 0) } }.toTypedArray()
                value = p[P.desktopCell.labelFont]; summaryProvider = ListPreference.SimpleSummaryProvider.getInstance(); setOnPreferenceChangeListener { _, v -> cells.forEach { p[it.labelFont] = v.toString() }; true } }
        }
        section(str(R.string.look)) {
            Slider(ctx, "dp").add(str(R.string.corner_radius)) {
                isPersistent = false; min = 0; max = 48; showSeekBarValue = true; updatesContinuously = true; summary = str(R.string.corners_about); value = Palette.CORNERS.keys.map { p[it] }.groupingBy { it }.eachCount().maxBy { it.value }.key.coerceIn(0, 48)
                setOnPreferenceChangeListener { _, v -> Palette.corners(p, v as Int); true }
            }
            folderPreview(); pageDots()
            for (x in listOf("folders_icon", "folders_window", "home_bar", "drawer_colours", "themes_night")) if (x != "themes_night" || p[P.nightMode] != "OFF") sub(x); link(str(R.string.page_dock)) { go("dock") }; link(str(R.string.page_badges)) { go("badges") }
        }
        if (!bare && !indexing) link(str(R.string.save_this_look)) { saveLook() }
    }

    private fun bars() {
        section(str(R.string.status_bar)) {
            switch(P.statusBarClear, str(R.string.clear_status_bar), str(R.string.clear_bar_about)); switch(P.hideStatusBar, str(R.string.hide_status_bar))
            choice(P.statusDarkIcons, str(R.string.dark_status_icons), (if (Support.wallpaperContrast) mapOf("AUTO" to str(R.string.automatic)) else emptyMap()) + mapOf("ON" to str(R.string.on), "OFF" to str(R.string.off)))
            choice(P.hideClock, str(R.string.clock), mapOf("SHOW" to str(R.string.clock_show), "PAGE" to str(R.string.clock_page), "DESK" to str(R.string.clock_desk), "HOME" to str(R.string.clock_home), "ALWAYS" to str(R.string.clock_hide))) {
                Clock.update(ctx, false)
                if (p[P.hideClock] != "SHOW" && !Clock.allowed(ctx)) clockCommand()
            }
        }
        section(str(R.string.nav_bar)) { switch(P.navBarClear, str(R.string.clear_nav_bar), str(R.string.clear_nav_bar_about)); switch(P.hideNavBar, str(R.string.hide_nav_bar)) }
        section(str(R.string.screen)) { choice(P.orientation, str(R.string.orientation), mapOf("NOSENSOR" to str(R.string.device_default), "SENSOR" to str(R.string.auto_rotate), "PORTRAIT" to str(R.string.portrait), "LANDSCAPE" to str(R.string.landscape)))
            switch(P.edgeShadow, str(R.string.edge_shadow), str(R.string.edge_shadow_about)) }
        section(str(R.string.animation)) {
            slider(P.scrollSpeed, str(R.string.scroll_speed), 0, 300, str(R.string.percent), 10).summary = str(R.string.zero_is_instant); slider(P.animSpeed, str(R.string.animation_speed), 0, 300, str(R.string.percent), 10).summary = str(R.string.zero_is_instant)
            choice(P.appAnimation, str(R.string.app_animation), mapOf("SYSTEM" to str(R.string.anim_system), "REVEAL" to str(R.string.anim_reveal), "SCALE" to str(R.string.anim_scale), "SLIDE_UP" to str(R.string.anim_slide_up), "SLIDE_LEFT" to str(R.string.anim_slide_left), "CIRCLE" to str(R.string.anim_circle), "BLINK" to str(R.string.anim_blink), "FADE" to str(R.string.anim_fade), "NONE" to str(R.string.none)), pictures = playing(Motion.Kind.APP))
        }
    }

    private fun longPress() {
        val menu = keep("menu") { MenuSample(ctx).let { m -> framed(m, ctx.dp((resources.configuration.screenHeightDp * .33f).coerceIn(190f, 250f))) } }?.getChildAt(0) as MenuSample?
        section(str(R.string.look)) { surface("POPUP", str(R.string.background_color)); slider(P.popupRadius, str(R.string.corner_radius), 0, Palette.CORNERS.getValue(P.popupRadius), "dp"); switch(P.popupGroup, str(R.string.group_shortcuts)) }
        section(str(R.string.entries)) { for (e in listOf(null) + MenuEntry.here) target.addPreference(EntryRow(ctx, e, menu) { view?.post(::reload) }.also { if (e == null) columns = it }) }
    }

    /** How icons are continued past their edges, with some of the user's own to look at. */
    private fun fill() {
        note(str(R.string.fill_about)); keep("fill") { FillSample(ctx) }
        slider(P.fillSize, str(R.string.fill_size), 75, 100, str(R.string.percent))
        choice(P.fillBorder, str(R.string.fill_border), mapOf("KEEP" to str(R.string.fill_border_keep), "REMOVE" to str(R.string.fill_border_remove), "CONTINUE" to str(R.string.fill_border_continue)))
        choice(P.fillGrain, str(R.string.fill_grain), mapOf("NONE" to str(R.string.off), "LIGHT" to str(R.string.fill_grain_light), "FULL" to str(R.string.fill_grain_full)))
        choice(P.fillPaper, str(R.string.fill_paper), mapOf("PALE" to str(R.string.fill_paper_pale), "PACK" to str(R.string.fill_paper_pack), "COLOR" to str(R.string.fill_paper_color)).filterKeys { it != "PACK" || indexing || it == p[P.fillPaper] || p[P.iconPack].isNotEmpty() && app.icons.framesInPack }) { reload() }
        if (p[P.fillPaper] == "COLOR") color(P.fillColor, str(R.string.background_color))
        link(str(R.string.reset_defaults)) { p[P.fillSize] = P.fillSize.default; for (x in listOf(P.fillBorder, P.fillGrain, P.fillPaper)) p[x] = x.default; p[P.fillColor] = P.fillColor.default; reload() }
        note(str(R.string.fill_each_app))
    }

    private fun packs() {
        val rows = HashMap<String, PackRow>()
        for ((pkg, name) in mapOf("" to str(R.string.none)) + IconPack.installed(ctx)) rows[pkg] = PackRow(ctx, pkg, name, pkg == p[P.iconPack]) { p[P.iconPack] = pkg; rows.forEach { (k, r) -> r.chosen = k == pkg } }.also(target::addPreference)
    }

    /** Whatever can become the wallpaper. It is seen behind the user's icons before it does. */
    private fun wallpapers() {
        val c = ctx; val all = Themes(app)
        link(str(R.string.wallpaper_photo), str(R.string.wallpaper_photo_about)) { photo.ask(c, "image/*") }
        // Mira's own live wallpaper needs a phone that has any.
        val moves = Alive.works(c)
        if (moves) link(str(if (android.os.Build.VERSION.SDK_INT >= 28) R.string.wallpaper_film else R.string.wallpaper_video), str(R.string.wallpaper_film_about)) { film.ask(c, if (android.os.Build.VERSION.SDK_INT >= 28) arrayOf("video/*", "image/gif", "image/webp") else arrayOf("video/*")) }
        shelves.clear()
        fun shelf(title: Int, list: List<Shelf.Entry>) { if (list.isNotEmpty()) section(str(title)) { target.addPreference(Shelf(c, list).also { shelves += it }) } }
        // Two looks can share one.
        fun named(t: Theme) = t.name.ifEmpty { str(R.string.unnamed_theme) }
        shelf(R.string.themes_mine, all.all().values.flatMap { it.looks }.flatMap { listOfNotNull(it, it.dark) }.filter { it.wallpaper != null }.distinctBy { it.wallpaper.contentHashCode() }.map { t ->
            Shelf.Entry(named(t), "wallpaper" to t.wallpaper.contentHashCode(), draw = { w, h -> Wallpapers.small(t.wallpaper!!, w, h) }) { tryPaper { Paper.Trial(Wallpapers.upright(c).let { (w, h) -> Wallpapers.photo(t.wallpaper!!, w, h) }, true) } }
        })
        shelf(R.string.themes_ready, all.ready().flatMap { it.looks }.flatMap { listOfNotNull(it, it.dark) }.distinctBy { it.painted }.map { t -> Shelf.Entry(named(t), "wallpaper" to t.painted, draw = { w, h -> Wallpapers.paint(t.painted!!, w, h) }) { tryPaper { Paper.Trial(Wallpapers.forScreen(c, t.painted!!), false) } } })
        if (moves) { val now = if (Film.on(c)) Film.now(c) else null
            fun entry(name: String, w: Film.What, draw: (Int, Int) -> Bitmap) = Shelf.Entry(name, "moving" to w, inUse = w == now, draw = draw, moves = { x -> if (w.painted != null) LiveTile(x, w.painted) else LiveView(x, w) }) { alive(w) }
            shelf(R.string.wallpaper_moving, listOfNotNull(Film.mine(c)?.let { f -> entry(str(R.string.wallpaper_film_mine), Film.What(null, f)) { w, h -> Wallpapers.small(Film.still(f).readBytes(), w, h) } }) +
                all.ready().flatMap { it.looks }.filter { it.painted in Scenery.ALL }.distinctBy { it.painted }.map { t -> entry(named(t), Film.What(t.painted, null)) { w, h -> Wallpapers.paint(t.painted!!, w, h) } })
        }
        val pm = c.packageManager; val moving = Alive.all(c)
        shelf(R.string.wallpaper_live, moving.map { a -> Shelf.Entry(a.name, "live" to a.what, inUse = a.what == Alive.now(c), draw = { w, h -> Alive.picture(c, a, w, h) }) { settings(Alive.set(a.what)) } })
        fun apps(what: String) = pm.queryIntentActivities(Intent(what), 0).filter { it.activityInfo.packageName != c.packageName && it.activityInfo.exported }.map { what to it }
        // Those that move have a list of their own, which on some phones belongs to an app that has the others too.
        val others = apps(Intent.ACTION_SET_WALLPAPER).let { l -> l + apps(android.app.WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER).filter { x -> l.none { it.second.activityInfo.packageName == x.second.activityInfo.packageName } } }
        if (others.isNotEmpty()) section(str(R.string.wallpaper_apps)) {
            // Once each: some apps have several ways in with the same name, and some phones have the same one twice, from Android and from Google.
            val named = others.map { (what, x) -> Triple(what, x, x.loadLabel(pm).toString()) }.distinctBy { (_, x, name) -> x.activityInfo.packageName to name }.distinctBy { (_, x, name) -> x.activityInfo.name to name }
            for ((what, x, name) in named.sortedBy { it.third.lowercase() }) link(name) { settings(Intent(what).setClassName(x.activityInfo.packageName, x.activityInfo.name)) }.apply { icon = x.loadIcon(pm); isIconSpaceReserved = true }
        }
    }

    /** Android asks once whether Mira may be the live wallpaper. From then on, another one is there at once. */
    private fun alive(w: Film.What) {
        val c = ctx; Film.choose(c, w); if (!Film.on(c)) return settings(Film.ask(c)); toast(str(R.string.wallpaper_done))
        if (shelves.count { it.use("moving" to w) } > 0) builtWith = shows() else reload()
    }
    /** What there is to choose from on the page with the wallpapers. */
    private val shelves = ArrayList<Shelf>()
    private val film = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null && !reading) {
        val a = app; reading = true; toast(str(R.string.wallpaper_film_copies))
        kotlin.concurrent.thread(name = "wallpaper") {
            val (f, why) = try { Film.take(a, uri) to 0 } catch (_: Film.Large) { null to R.string.wallpaper_film_large } catch (_: Film.Still) { null to R.string.wallpaper_film_still } catch (_: IOException) { null to R.string.file_not_read } catch (_: RuntimeException) { null to R.string.file_not_read } catch (_: OutOfMemoryError) { null to R.string.file_not_read }
            android.os.Handler(a.mainLooper).post { reading = false; if (isAdded) { if (f == null) toast(str(why)) else if (!isStateSaved) { alive(Film.What(null, f)); reload() } } }
        }
    } }

    private val photo = registerForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) app.let { a -> tryPaper { Paper.Trial(Wallpapers.upright(a).let { (w, h) -> Wallpapers.photo(a.contentResolver, uri, w, h) }, true) } } }

    /** Shows the home screen with this behind it. Reading a photo or painting takes a moment. */
    private fun tryPaper(read: () -> Paper.Trial) {
        val at = if (view == null) 0 else (listView.layoutManager as? androidx.recyclerview.widget.LinearLayoutManager)?.findFirstVisibleItemPosition()?.coerceAtLeast(0) ?: 0; if (reading) return; reading = true
        kotlin.concurrent.thread(name = "wallpaper") {
            val t = try { read() } catch (_: IOException) { null } catch (_: RuntimeException) { null } catch (_: OutOfMemoryError) { null }
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                reading = false; if (t == null) return@post toast(str(R.string.file_not_read)); if (!isAdded || isStateSaved) return@post
                Paper.trying = t
                startActivity(Intent(ctx, LauncherActivity::class.java).putExtra(LauncherActivity.EXTRA_PREVIEW, LauncherActivity.PAPER).putExtra(LauncherActivity.EXTRA_AT, at).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); requireActivity().finish()
            }
        }
    }
    private var reading = false

    /** Everything about themes is on this page. */
    private fun themes() {
        val all = Themes(app); val c = ctx; val mine = all.all().values.toList(); val ready = all.ready()
        fun open(t: ThemeSet, look: Int = 0) { ImportActivity.comes(c, t, look); startActivity(Intent(c, ImportActivity::class.java).apply { if (t.file != null) putExtra(ImportActivity.EXTRA_THEME, t.file) else putExtra(ImportActivity.EXTRA_READY, ready.indexOf(t).toString()) }.putExtra(ImportActivity.EXTRA_LOOK, look)) }
        val now = (mine + ready).firstNotNullOfOrNull { t -> all.wears(t)?.let { t to it } }
        if (now != null) now.let { (t, look) ->
            val worn = all.with(t.looks[look], all.again(t, look).mine); val screen = c.applicationContext
            target.addPreference(WornRow(c, t, look, { w, h -> ThemePicture.draw(screen, worn, w, h, clear = true) }, { open(t, look) }) { i -> wear(all.again(t, i)) })
        }
        link(str(R.string.theme_studio), str(R.string.theme_studio_about)) { go("themes_studio") }
        if (all.canUndo) link(str(R.string.undo_theme), str(R.string.undo_theme_about)) { all.undo(); reload() }
        fun shown(t: ThemeSet): Shelf.Entry { val worn = now?.takeIf { it.first === t }?.second; return Shelf.theme(c, t, worn) { open(t, worn ?: 0) } }
        section(str(R.string.themes_mine)) {
            target.addPreference(Shelf(c, mine.map(::shown) + Shelf.Entry(str(R.string.save_this_look), "add", kind = R.id.theme_add, draw = null) { saveLook() }))
            link(str(R.string.import_theme), str(R.string.import_theme_about)) { startActivity(Intent(c, ImportActivity::class.java)) }
        }
        section(str(R.string.themes_ready)) { target.addPreference(Shelf(c, ready.map(::shown))) }
        colours()
    }

    private fun wear(to: Choice) {
        val all = Themes(app); val app = this.app
        try { all.use(to) } catch (e: IOException) { return toast(str(R.string.import_stopped, e.message.orEmpty())) }
        if (to.wallpaper) all.hang(to, ::startActivity) { if (!it) toast(app.str(R.string.theme_wallpaper_failed)) }
        reload()
    }

    /** Asks what the look that the user has now is to be called, and whether it is a theme of its own or a variant of one that they have. */
    private fun saveLook() {
        val c = ctx; val all = Themes(app); val mine = all.all().values.toList()
        val field = TextField(c).apply { id = R.id.theme_name; setSingleLine(); hint = str(R.string.theme_name) }
        val moving = Film.shown(c); val paper = Paper.copy(c); val still = Paper.still(c)
        val wall = android.widget.CheckBox(c).apply { id = R.id.theme_wallpaper; text = str(R.string.save_wallpaper); isChecked = true }
        val warn = android.widget.TextView(c).apply { text = str(R.string.save_replaces); textSize = 13f; visibility = View.GONE; setPadding(c.dp(4), 0, c.dp(4), c.dp(6)) }
        // First a theme of its own, then a variant of each that there is, then the dark half of each.
        val kinds = android.widget.RadioGroup(c).apply { setPadding(0, c.dp(4), 0, c.dp(4)) }
        val ways = (listOf(str(R.string.save_as_new)) + listOf(R.string.save_as_variant, R.string.save_as_dark).flatMap { w -> mine.map { str(w, it.name.ifEmpty { str(R.string.unnamed_theme) }) } })
            .map { words -> android.widget.RadioButton(c).apply { id = View.generateViewId(); text = words }.also { kinds.addView(it, -1, -2) } }
        ways.first().isChecked = true
        fun way() = ways.indexOfFirst { it.isChecked }
        fun name() = field.text.toString().trim()
        /** For the dark, a look needs no name. */
        fun dim() = way() > mine.size
        fun to() = (way() - 1).let { if (it < 0) null else mine[it % mine.size] }
        fun look() {
            val again = to() == null && mine.any { it.name == name() && name().isNotEmpty() }; val dark = dim() && to()!!.first.dark != null
            warn.visibility = if (again || dark) View.VISIBLE else View.GONE; if (dark) warn.text = str(R.string.save_replaces_dark) else warn.text = str(R.string.save_replaces); field.visibility = if (dim()) View.GONE else View.VISIBLE
        }
        field.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, n: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, n: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) = look()
        }); kinds.setOnCheckedChangeListener { _, _ -> look() }
        val box = android.widget.LinearLayout(c).apply {
            orientation = android.widget.LinearLayout.VERTICAL; setPadding(c.dp(24), c.dp(8), c.dp(24), 0); addView(field)
            if (mine.isNotEmpty()) addView(kinds); addView(warn)
            // One that moves is an app, not a picture, unless it is one of Mira's.
            if (still || moving != null) addView(wall)
            if (still && paper == null) addView(android.widget.TextView(c).apply { text = str(R.string.save_wallpaper_choose); textSize = 13f; wall.setOnCheckedChangeListener { _, on -> visibility = if (on) View.VISIBLE else View.GONE } })
        }
        Question(c).setTitle(str(R.string.save_look)).setView(android.widget.ScrollView(c).apply { addView(box) }).setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(str(R.string.save)) { _, _ ->
                try {
                    val with = (still || moving != null) && wall.isChecked; val set = to()
                    val t = all.current(name().ifEmpty { str(R.string.my_theme, LocalDate.now().toString()) }, paper.takeIf { with }, moving.takeIf { with }); val dim = dim()
                    val file = if (set == null) all.keep(t) else all.keep(if (dim) ThemeFile.dim(c, set, t.half(Look.isNight(p))) else ThemeFile.add(c, set, t, t.name)); reload()
                    if (with && paper == null && moving == null && isAdded) { arguments?.putString(HANG, file); arguments?.putInt(HANG_LOOK, if (dim) DIM else set?.looks?.size ?: 0); picture.ask(c, "image/*") }
                } catch (e: IOException) { toast(str(R.string.backup_failed, e.message.orEmpty())) }
            }.show()
    }

    /** What this page was built from, as far as that can change elsewhere: in Android's settings, or on a page that was opened from here. */
    private fun shows(): List<Any?> = Access.state(ctx) + when (arguments?.getString("page")) {
        null, "report", "fill" -> emptyList()
        "themes" -> listOf(p.snapshot(), Themes(app).run { listOf(worn, kept()) }, unbent())
        // Found out by the icons themselves, at any time.
        else -> listOf(p.snapshot() - P.packShape.key)
    }
    private var builtWith = emptyList<Any?>()
    override fun onResume() {
        super.onResume(); if (builtWith != shows()) { every = null; reload() }
        if (inStudio) past.follow(steps)
        // Whether the wallpaper is one that Mira knows takes a moment to find out.
        if (arguments?.getString("page") == "themes") Paper.look(ctx) { if (isResumed && builtWith != shows()) reload() }
    }
    /** Glass can only bend a wallpaper that is known. */
    private fun unbent() = p[P.glass] && android.os.Build.VERSION.SDK_INT >= 33 && Paper.settable(ctx) && Paper.now.let { it != null && it.picture == null }

    /** At the end of the page about themes, as a theme sets all of it. */
    private fun colours() {
        section(str(R.string.colours)) {
            if (Support.wallpaperColors) switch(P.wallpaperColors, str(R.string.wallpaper_colours), str(R.string.wallpaper_colors_about)) { p[P.wallpaperExcept] = emptySet(); p[P.oneColor] = 0; again() }
            oneColor()
            switch(P.glass, str(R.string.glass), str(R.string.glass_about)) { again() }
            if (p[P.wallpaperSeen] && p[P.glass] || unbent() && Paper.still(ctx)) switch(P.wallpaperSeen, str(R.string.glass_seen), str(R.string.glass_seen_about)) { on -> if (on && ActionService.instance == null) ask(Access.ACTIONS); again() }
            if (unbent()) link(str(R.string.glass_paper), str(R.string.glass_paper_about)) { go("wallpaper") }
            choice(P.settingsColors, str(R.string.settings_colours), mapOf("THEME" to str(R.string.settings_colours_theme)) + (if (Shades.wallpaper) mapOf("WALLPAPER" to str(R.string.settings_colours_wallpaper)) else emptyMap()) + ("MIRA" to str(R.string.settings_colours_mira)))
        }
        section(str(R.string.page_night)) {
            choice(P.nightMode, str(R.string.page_night), nights(), quiet = true) { reload() }
            fun time(x: Pref<Int>, name: String) = link(name, "%02d:%02d".format(p[x] / 60, p[x] % 60)) {
                android.app.TimePickerDialog(ctx, { _, h, m -> p[x] = h * 60 + m; reload() }, p[x] / 60, p[x] % 60, true).over(ctx).show()
            }
            if (p[P.nightMode] == "SUN") Sun.times().let { (up, down) ->
                fun clock(m: Int) = Math.floorMod(m, 1440).let { "%02d:%02d".format(it / 60, it % 60) }
                note(str(R.string.night_sun_about, clock(down), clock(up)))
            }
            only(p[P.nightMode] == "TIME", str(R.string.page_night)) { time(P.nightStart, str(R.string.starts)); time(P.nightEnd, str(R.string.ends)) }
            only(p[P.nightMode] != "OFF", str(R.string.page_night)) {
                many(P.nightTargets, str(R.string.applies_to), mapOf("SEARCH_BAR" to str(R.string.search_bar), "DRAWER" to str(R.string.action_app_drawer), "DRAWER_ICON" to str(R.string.drawer_icon), "FOLDER" to str(R.string.folders), "SEARCH" to str(R.string.search), "POPUP" to str(R.string.menus)))
                switch(P.nightBlack, str(R.string.pure_black), str(R.string.pure_black_about)) { p[P.blackExcept] = emptySet(); again() }
                sub("themes_night")
            }
        }
    }

    private fun nightColours() {
        only(!p[P.nightBlack], str(R.string.pure_black)) { surface("NIGHT", str(R.string.background_color), true) }; only("SEARCH" in p[P.nightTargets], str(R.string.applies_to)) { surface("SEARCH", str(R.string.search_background), true) }
        section(str(R.string.night_colors)) {
            if (!p[P.nightBlack]) note(str(R.string.night_colors_about)) // In pure black there is no such colour above.
            val names = mapOf("DOCK" to R.string.page_dock, "SEARCH_BAR" to R.string.search_bar, "DRAWER" to R.string.action_app_drawer, "DRAWER_CARD" to R.string.drawer_card, "DRAWER_SEARCH" to R.string.drawer_search_field, "FOLDER_ICON" to R.string.folder_icons, "FOLDER" to R.string.open_folders, "POPUP" to R.string.long_press_menu)
            // What dark mode leaves as it is has no use for a colour, and neither has what is not there.
            for ((k, n) in names) only(k == "DOCK" || k == "FOLDER_ICON" || k.substringBefore("_CARD").removeSuffix("_SEARCH") in p[P.nightTargets], str(R.string.applies_to)) { only(k != "DRAWER_CARD" || p[P.drawerCards], str(R.string.card_background)) { only(k != "DRAWER_SEARCH" || p[P.drawerSearch] != "NONE", str(R.string.search_bar_position)) { surface(k, str(n), true) } } }
        }
    }

    private fun gestures() {
        if (ActionService.instance == null) link(str(R.string.enable_actions), str(R.string.enable_actions_about)) { ask(Access.ACTIONS) }
        fun row(g: Gesture) = open(P.gestures.getValue(g), str(g.label))
        section(str(R.string.buttons)) { row(Gesture.HOME); switch(P.homeOnlyOnDefault, str(R.string.home_only_default)); row(Gesture.LONG_MENU).apply { summary = "$summary\n${str(R.string.gesture_menu_about)}" } }
        section(str(R.string.gestures)) { note(str(R.string.sideways_about)); Gesture.entries.filter { it != Gesture.HOME && it != Gesture.LONG_MENU }.forEach(::row)
            many(P.swipeVibrate, str(R.string.swipe_vibrate), mapOf("UP" to str(R.string.gesture_swipe_up), "DOWN" to str(R.string.gesture_swipe_down)))
            switch(P.swipeArrow, str(R.string.swipe_arrow), str(R.string.swipe_arrow_about)) }
    }

    private fun search() {
        section(str(R.string.web)) {
            link(str(R.string.search_engines), Engines.keys(ctx, p).filterIndexed { i, k -> i == 0 || Engines.isOn(p, k) }.joinToString { Engines.name(ctx, it) }) { go("search_engines") }
        }
        section(str(R.string.search_finds)) {
            switch(P.searchContacts, str(R.string.include_contacts), str(R.string.include_contacts_about)) { if (it) contacts.launch(Manifest.permission.READ_CONTACTS) }
            switch(P.searchCalendar, str(R.string.include_calendar), str(R.string.include_calendar_about)) { if (it) calendar.launch(Manifest.permission.READ_CALENDAR) }
            switch(P.searchShortcuts, str(R.string.include_shortcuts)); switch(P.searchPhone, str(R.string.include_phone), str(R.string.include_phone_about))
            switch(P.searchHidden, str(R.string.search_hidden), str(R.string.search_hidden_about)); switch(P.searchOriginal, str(R.string.search_original), str(R.string.search_original_about))
            switch(P.searchCalculator, str(R.string.work_out_sums)); switch(P.searchUnits, str(R.string.convert_units), str(R.string.convert_units_about)); switch(P.searchParcels, str(R.string.parcels), str(R.string.parcels_about))
        }
        section(str(R.string.look)) {
            choice(P.searchTab, str(R.string.before_typing), mapOf("FREQUENT" to str(R.string.frequent_apps), "RECENT" to str(R.string.action_recent_apps), "NEW" to str(R.string.new_apps), "NONE" to str(R.string.nothing))) { reload() }
            only(p[P.searchTab] != "NONE", str(R.string.before_typing)) { slider(P.searchTabRows, str(R.string.before_typing_rows), 1, 10) }
            switch(P.searchWindow, str(R.string.search_window)) { again() }; only(p[P.searchWindow], str(R.string.search_window)) { slider(P.searchRadius, str(R.string.corner_radius), 0, Palette.CORNERS.getValue(P.searchRadius), "dp") }; switch(P.searchCards, str(R.string.search_cards)); switch(P.searchOneRow, str(R.string.one_row))
            surface("SEARCH", str(R.string.background_color))
        }
        section(str(R.string.keyboard)) {
            switch(P.searchPrivate, str(R.string.private_keyboard), str(R.string.private_keyboard_about))
            switch(P.searchHistory, str(R.string.search_history), str(R.string.search_history_about)) { if (!it) Searches.forget(ctx) }
        }
    }

    /** All places to search in one list. The first is the main one, and the others are offered below what was found, in this order. */
    private fun engines() {
        val c = ctx; val keys = Engines.keys(c, p); val looks = PlaceIcons(c)
        val all = Sorting({ if (Engines.main(c, p) != keys.first()) again() }) { Engines.arrange(p, it) }
        fun row(k: String) {
            val e = Engine.of(p, k); val main = k == keys.first()
            val about = listOfNotNull(e?.let { Suggest.host(it.url).removePrefix("www.") }, str(R.string.kagi_account).takeIf { k == Engines.KAGI && Kagi.token(c).isEmpty() }, str(R.string.has_suggestions).takeIf { Engines.suggests(p, k).isNotEmpty() }).joinToString(" · ")
            target.addPreference(SortRow(c, k, all, Engines.name(c, k), about, { it.setImageDrawable(app.icons.image(looks.icon(k))) }, if (main) null else Engines.isOn(p, k), { Engines.turn(p, k, it) }, e?.let { { deleteEngine(it) } }) { if (e != null) editEngine(e) else editKnown(k) })
        }
        // Rows can only be dragged past what is in the same group as they are, so these are only headings.
        note(str(R.string.engines_about)); PreferenceCategory(c).add(str(R.string.main_engine)); row(keys.first()); suggestions()
        PreferenceCategory(c).add(str(R.string.engines_below)); keys.drop(1).forEach(::row)
        link(str(R.string.new_engine)) { editEngine(null) }.apply { setIcon(R.drawable.ic_plus); isIconSpaceReserved = true }
    }
    private fun toTop() { reload(); view?.post { if (view != null) listView.scrollToPosition(0) } }

    private val undo by lazy { activity?.let(::Undo) }
    private fun deleteEngine(e: Engine) {
        val before = listOf(P.searchOwn, P.searchOff, P.searchOrder, P.searchProvider).map { it to p[it] }
        Engine.change(p, e, null); reload()
        @Suppress("UNCHECKED_CAST") undo?.offer(str(R.string.removed_x, e.name)) { before.forEach { (k, v) -> p[k as Pref<Any>] = v }; if (isAdded) reload() }
    }
    /** What there is to say about one of Mira's own. */
    private fun editKnown(key: String) {
        val b = Question(ctx); val e = EditCard(b.context, ground(b)); var on = Engines.isOn(p, key); val looks = PlaceIcons(ctx); val before = Engines.icon(p, key); var icon = before
        var link: EditText? = null; var pass = p[P.searchKagiPass]; var d: AlertDialog? = null
        fun save(top: Boolean = false) {
            if (link != null) { val t = Kagi.read(link!!.text.toString()) ?: return toast(str(R.string.kagi_wrong)); Kagi.keep(ctx, t); passes(pass) }
            Engines.turn(p, key, on); if (icon !== before) Engines.icon(p, key, icon); d?.dismiss(); if (top) { Engines.lead(ctx, p, key); toTop() } else reload()
        }
        e.look = { looks.icon(key, looks.picture(key, icon)) }
        e.head(Engines.name(ctx, key)) { pendingIcon = { icon = it; e.show() }; pick.launch(PickerActivity.icon(ctx, Engines.APPS[key]?.let { android.content.ComponentName(it, PickerActivity.ANY) }, icon)) }
        if (key == Engines.KAGI) {
            link = e.field(str(R.string.kagi_link), Kagi.link(Kagi.token(ctx)), "https://kagi.com/search?token=…", R.id.kagi_link, secret = true)
            e.row(R.drawable.ic_globe, str(R.string.kagi_get, "kagi.com")) { try { startActivity(Intent(Intent.ACTION_VIEW, Kagi.ACCOUNT.toUri())) } catch (_: android.content.ActivityNotFoundException) { toast(str(R.string.no_browser)) } }
            e.words(str(R.string.kagi_about)); e.apart()
            e.switch(str(R.string.kagi_pass), pass, R.id.kagi_pass) { pass = it }; e.words(str(R.string.kagi_pass_about, Suggest.host(Suggest.KAGI_PASS))); e.apart()
        }
        if (key == Engines.main(ctx, p)) e.words(str(R.string.main_engine)) else { e.switch(str(R.string.engine_shown), on, R.id.engine_shown) { on = it }; e.button(R.drawable.ic_swipe_up, str(R.string.make_main), R.id.engine_main) { save(top = true) } }
        b.setView(e.view).setNegativeButton(android.R.string.cancel, null).setPositiveButton(str(R.string.save), null)
        d = b.show().also { it.window?.setTitle(Engines.name(ctx, key)) }
        // Stays open if something is wrong.
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { save() }
    }
    /** Kagi suggests from another server for those who use Privacy Pass. Whoever has said yes to the one is asked about the other right away, as the suggestions would be gone otherwise. */
    private fun passes(on: Boolean) {
        val old = Suggest.host(Engines.suggests(p, Engines.KAGI)); p[P.searchKagiPass] = on; val new = Suggest.host(Engines.suggests(p, Engines.KAGI))
        if (old != new && Engines.main(ctx, p) == Engines.KAGI && Online.SUGGEST.allowed(ctx, old) && !Online.SUGGEST.allowed(ctx, new)) askSuggestions(new)
    }
    private fun ground(b: AlertDialog.Builder) = ctx.screen?.shades?.bar?.ground ?: b.context.colorOf(android.R.attr.colorBackgroundFloating)

    /** Offered for the engine chosen for the web, if it has suggestions. Every engine needs a yes of its own. */
    private fun suggestions() {
        val host = Suggest.host(Engines.suggests(p, Engines.main(ctx, p)))
        if (host.isEmpty()) return
        val on = Online.SUGGEST.allowed(ctx, host)
        link(str(R.string.suggestions), if (on) str(R.string.suggestions_on, host) else str(R.string.off)) {
            if (on) { Online.SUGGEST.allow(ctx, false, host); reload() } else askSuggestions(host)
        }
    }
    private fun askSuggestions(host: String) {
        Question(ctx).setTitle(str(R.string.suggestions)).setMessage(str(R.string.suggestions_tells, host)).setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(str(R.string.go_online)) { _, _ -> Online.SUGGEST.allow(ctx, true, host); reload() }.show()
    }

    /** Where the icon goes that the picker comes back with. */
    private var pendingIcon: ((ByteArray?) -> Unit)? = null
    private fun editEngine(old: Engine?) {
        val c = ctx; val b = Question(c); val e = EditCard(b.context, ground(b)); val looks = PlaceIcons(c); val key = old?.key
        var icon = old?.icon; var on = key == null || Engines.isOn(p, key); val main = key == Engines.main(c, p); var url: EditText? = null
        fun typed(v: EditText?) = v?.text?.toString()?.trim().orEmpty()
        e.look = { looks.icon("", looks.picture(Engine("", typed(url).ifEmpty { old?.url ?: "https://" }, icon))) }
        fun choose() { pendingIcon = { icon = it; e.show() }; pick.launch(PickerActivity.icon(c, now = icon)) }
        val name = e.head(old?.name.orEmpty(), null, R.string.name_hint) {
            val host = typed(url).takeIf { it.startsWith("https://") }?.let(Suggest::host)?.takeIf { '.' in it } ?: return@head choose()
            Question(c).setTitle(str(R.string.change_icon)).setMessage(str(R.string.site_icon_tells, host)).setNegativeButton(str(R.string.choose_icon)) { _, _ -> choose() }
                .setPositiveButton(str(R.string.site_icon)) { _, _ -> SiteIcon.get(host) { x -> if (isAdded) { if (x == null) toast(str(R.string.no_site_icon)) else { icon = x; e.show() } } } }.show()
        }
        url = e.field(str(R.string.engine_address), old?.url ?: "https://", "https://example.com/search?q=%s", R.id.engine_url)
        val more = e.field(str(R.string.suggest_address), old?.suggest.orEmpty(), "https://example.com/suggest?q=%s", R.id.engine_suggest); url.beginsOnce(); more.beginsOnce()
        e.words(str(R.string.engine_help, "%s")); var d: AlertDialog? = null
        fun save(top: Boolean = false) {
            val n = typed(name).replace(Regex("[\\t\\n]"), " "); val u = typed(url); val s = typed(more); val new = Engine(n, u, icon, s)
            if (n.isEmpty()) return toast(str(R.string.engine_needs_name))
            if (!Engine.fits(n, u) || s.isNotEmpty() && !Engine.fits(n, s)) return toast(str(R.string.custom_address_error, "%s"))
            Engine.change(p, old, new); Engines.turn(p, new.key, on); d?.dismiss(); if (top) { Engines.lead(c, p, new.key); toTop() } else reload()
        }
        e.apart(); if (main) e.words(str(R.string.main_engine)) else { e.switch(str(R.string.engine_shown), on, R.id.engine_shown) { on = it }; e.button(R.drawable.ic_swipe_up, str(R.string.make_main), R.id.engine_main) { save(top = true) } }
        b.setView(e.view).setNegativeButton(android.R.string.cancel, null).setPositiveButton(str(R.string.save), null)
        if (old != null) b.setNeutralButton(str(R.string.delete)) { _, _ -> deleteEngine(old) }
        d = b.show().also { it.window?.setTitle(old?.name ?: str(R.string.new_engine)) }
        // Stays open if something is wrong, so that nothing has to be typed again.
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { save() }
    }

    /** An address that is pasted usually brings its own https:// (or another beginning), and there may be one already. The one that was pasted stays. */
    private fun EditText.beginsOnce() = addTextChangedListener(object : android.text.TextWatcher {
        private var was = ""; private var right: String? = null
        override fun beforeTextChanged(s: CharSequence, at: Int, old: Int, new: Int) { was = s.toString() }
        override fun onTextChanged(s: CharSequence, at: Int, old: Int, new: Int) {
            val put = s.substring(at, at + new).trim()
            right = if (was.trim() == "https://" && BEGINNING.matchesAt(put, 0)) put else TWICE.matchEntire(s)?.groupValues?.get(1)
        }
        override fun afterTextChanged(e: android.text.Editable) { val x = right ?: return; right = null; if (x != e.toString()) { e.replace(0, e.length, x); setSelection(length()) } }
    })
    private val BEGINNING = Regex("[a-z][a-z0-9+.-]*://", RegexOption.IGNORE_CASE)
    private val TWICE = Regex("\\s*https://\\s*([a-z][a-z0-9+.-]*://.*)", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    /** Changes a card as it is by now, and only what [change] is about. */
    private fun save(i: Int, change: Card.() -> Card) { val all = Card.read(p[P.cards]).toMutableList(); all[i] = all.getOrNull(i)?.change() ?: return; p[P.cards] = Card.write(all); reload() }

    private fun cards() {
        many(P.cardPlaces, str(R.string.card_places), mapOf("DRAWER" to str(R.string.action_app_drawer), "SEARCH" to str(R.string.search))); note(str(R.string.cards_note))
        section(str(R.string.own_cards)) {
            val all = Card.read(p[P.cards]); val c = ctx
            // A line for each. What it consists of is on its own page.
            all.forEachIndexed { i, x -> link(x.title.ifEmpty { (if (x.onlyMap) Place.read(x.place)?.name else null) ?: str(R.string.card_n, i + 1) }, if (x.empty) str(R.string.card_empty) else if (x.main == null) schedule(x) else str(R.string.card_line, PickerActivity.describe(c, x.main), schedule(x))) { go("$CARD$i") }.apply {
                x.main?.let(app.icons::of).let { if (it == null) setIcon(R.drawable.ic_page_cards) else icon = android.graphics.drawable.BitmapDrawable(resources, it) }; isIconSpaceReserved = true
            } }
            link(str(R.string.new_card), str(R.string.new_card_about)) { p[P.cards] = Card.write(all + Card()); go("$CARD${all.size}") }
        }
        online()
        section(str(R.string.media_controls)) {
            if (!BadgeService.enabled(ctx)) link(str(R.string.allow_notifications), str(R.string.media_needs)) { ask(Access.NOTIFICATIONS) }
            switch(P.cardMedia, str(R.string.media_card), str(R.string.media_card_about)); switch(P.cardMediaCompact, str(R.string.compact))
            many(P.cardMediaButtons, str(R.string.more_buttons), mapOf("SHARE" to str(R.string.share), "SEARCH" to str(R.string.search)))
            link(str(R.string.media_skip), app.apps.all.filter { it.key in p[P.cardMediaSkip] }.joinToString { it.label }.ifEmpty { str(R.string.none) }) { Pickers.apps(ctx, str(R.string.media_skip), p[P.cardMediaSkip]) { p[P.cardMediaSkip] = it; reload() } }
        }
    }

    private fun clock(m: Int): String = android.text.format.DateFormat.getTimeFormat(ctx).format(java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, m / 60); set(java.util.Calendar.MINUTE, m % 60) }.time)
    /** What Mira goes online for. Nothing leaves the phone before the user has read what that would be and said yes. */
    private fun online() = section(str(R.string.online_cards)) {
        note(str(R.string.online_about))
        weatherLink()
        goOnline(Online.MAP, R.string.map, R.string.map_tells, P.mapPlace)
    }

    /** From the page about the search [bar], the weather is meant to be shown there. */
    private fun weatherLink(bar: Boolean = false) = link(str(R.string.weather), WeatherFrom.chosen(ctx).let { if (it == null) str(R.string.off) else listOf(str(it.label), WeatherFrom.place(ctx)).filter(String::isNotEmpty).joinToString(" · ") }) { go("weather", bar = bar) }

    /** Who tells the weather, and what about it depends on that. */
    private fun weather() {
        val from = WeatherFrom.chosen(ctx); val o = WeatherFrom.entries; val c = ctx
        note(str(R.string.weather_about))
        link(str(R.string.weather_from), str(from?.label ?: R.string.off)) {
            Question(c).setTitle(str(R.string.weather_from)).setItems((o.map { str(it.label) } + str(R.string.off)).toTypedArray()) { _, i -> if (isAdded) when (o.getOrNull(i)) {
                WeatherFrom.ONLINE -> weatherSetup.online({ begun() }) { reload() }
                WeatherFrom.BREEZY -> weatherSetup.breezy { begun() }
                WeatherFrom.WIDGET -> chooseWidget()
                null -> { WeatherFrom.use(c, null); reload() }
            } }.show()
        }
        val here = str(R.string.weather_from)
        only(from != null, here) {
            // In the set of what the bar has at its end, which it shares with the buttons.
            SwitchPreferenceCompat(c).add(str(R.string.weather_in_bar)) { isPersistent = false; isChecked = "WEATHER" in p[P.searchBarButtons]; setOnPreferenceChangeListener { _, on -> p[P.searchBarButtons] = p[P.searchBarButtons].let { if (on == true) it + "WEATHER" else it - "WEATHER" }; true } }
        }
        only(from == WeatherFrom.ONLINE, here) { link(str(R.string.place), Place.read(p[P.weatherPlace])?.name ?: str(R.string.choose_place)) { GoOnline.place(c, Online.WEATHER, P.weatherPlace, { isAdded && !isStateSaved }) { reload() } } }
        if (from == WeatherFrom.BREEZY && !bare && !indexing) breezy()
        only(from == WeatherFrom.WIDGET, here) { widgetWeather() }
        // A widget has a setting of its own for this, as it may be in the right unit already.
        if (from != WeatherFrom.WIDGET) only(from != null, here) { choice(P.weatherUnit, str(R.string.temperature_unit), Degrees.entries.associate { it.name to str(it.label) }) }
    }
    private val weatherSetup = WeatherSetup(this) { activity?.takeIf { isAdded && !isStateSaved } }
    /** The weather was just turned on. */
    private fun begun() { if (arguments?.getBoolean("bar") == true) p[P.searchBarButtons] = p[P.searchBarButtons] + "WEATHER"; reload() }

    /** What Breezy Weather says, or why it says nothing. */
    private fun breezy() {
        val b = app.breezy; val w = b.at(true, Degrees.of(p)) { again() }
        val says = when {
            !b.installed() -> str(R.string.breezy_missing); !b.allowed() -> str(R.string.breezy_refused); b.state == Breezy.State.OTHER -> str(R.string.breezy_other); b.state == Breezy.State.EMPTY -> str(R.string.breezy_empty)
            w == null -> str(R.string.weather_waiting); else -> listOf(b.place, w.text(ctx), str(Signs.SKY.getValue(w.sky))).filter(String::isNotEmpty).joinToString(" · ")
        }
        link(str(R.string.breezy), says) {
            if (!b.installed() || !b.allowed()) weatherSetup.breezy { reload() }
            else { b.again(); ctx.packageManager.getLaunchIntentForPackage(Breezy.APP)?.let { settings(it) } }
        }
        note(str(R.string.breezy_tells))
    }

    /** The widget with what can be read on it. */
    private fun widgetWeather() {
        val w = app.weatherWidget; val c = ctx
        link(str(R.string.card_widget), w.info?.loadLabel(c.packageManager)?.let { str(R.string.name_and_value, w.appName, it) } ?: str(R.string.choose_widget)) { chooseWidget() }
        val v = if (bare || indexing) null else w.view(); val size = w.info?.let(w::size)
        if (v != null && size != null) target.addPreference(WidgetBox(c, v, size))
        val all = w.numbers; val now = w.kept?.number
        val shown = now?.let { s -> all.again(s) { it.spot } }
        only(all.isNotEmpty(), str(R.string.card_widget)) {
            link(str(R.string.temperature), shown?.text(c, Degrees.ofWidget(p)) ?: str(R.string.choose_number)) {
                // A number that is only a part of a line is shown with the rest of it.
                Question(c).setTitle(str(R.string.which_temperature)).setItems(all.map { n -> n.text(c).let { if (n.text.length > it.length + 2) "$it   (${n.text})" else it } }.toTypedArray()) { _, i -> w.choose(all[i]) }.show()
            }
            // The search finds just the one that is in use.
            if (!indexing || WeatherFrom.chosen(c) == WeatherFrom.WIDGET) only(shown != null, str(R.string.temperature)) { choice(P.widgetUnit, str(R.string.temperature_unit), mapOf("" to str(R.string.as_on_widget)) + Degrees.entries.associate { it.name to str(it.label) }) { reload() } }
            val signs = w.pictures
            only(signs.isNotEmpty() && now != null, str(R.string.card_widget)) {
                Tiles(c) { l -> l.map { i -> ImageView(c).apply { signs.getOrNull(i.toInt())?.let { setTag(R.id.tile_ground, WidgetBox.GROUND); setImageDrawable(w.drawn(it)) } } } }.add(str(R.string.picture)) {
                    isPersistent = false; dialogTitle = str(R.string.picture); entryValues = (listOf(-1) + signs.indices).map { "$it" }.toTypedArray(); entries = (listOf(str(R.string.none)) + signs.indices.map { str(R.string.picture_n, it + 1) }).toTypedArray()
                    value = w.kept?.picture?.let { s -> signs.again(s) { it.spot } }.let { "${signs.indexOf(it)}" }; summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
                    setOnPreferenceChangeListener { _, i -> w.choose(signs.getOrNull((i as String).toInt())); true }
                }
            }
        }
        if (v != null) note(str(if (all.isEmpty()) R.string.widget_unread else R.string.widget_tells))
    }
    /** Something else is on the widget now. */
    private val onWidget: () -> Unit = { if (arguments?.getString("page") == "weather") again() }
    override fun onStart() { super.onStart(); if (arguments?.getString("page") == "weather") { app.weatherWidget.watchers += onWidget; app.weatherWidget.look(this) } }
    override fun onStop() { app.weatherWidget.watchers -= onWidget; app.weatherWidget.leave(this); super.onStop() }

    private fun chooseWidget() = weatherWidget.launch(Intent(ctx, PickerActivity::class.java).putExtra(PickerActivity.EXTRA_MODE, PickerActivity.WIDGET).putExtra(PickerActivity.EXTRA_NOW, app.weatherWidget.kept?.provider?.flattenToString().orEmpty()))
    private val weatherWidget = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val name = r.data?.getStringExtra(PickerActivity.RESULT_WIDGET) ?: return@registerForActivityResult; val w = app.weatherWidget
        val info = android.appwidget.AppWidgetManager.getInstance(ctx).installedProviders.firstOrNull { it.provider.flattenToString() == name } ?: return@registerForActivityResult
        if (w.take(info)) configure() else try { allowWidget.launch(w.ask(info)) } catch (_: android.content.ActivityNotFoundException) { gaveUp() }
    }
    private val allowWidget = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> if (r.resultCode == android.app.Activity.RESULT_OK) configure() else gaveUp() }
    private fun configure() { if (!app.weatherWidget.configure(requireActivity(), SettingsScreen.WIDGET_SET)) ready(true) }
    /** The widget's own settings were left. */
    fun ready(fine: Boolean) { if (fine) { app.weatherWidget.begin(); WeatherFrom.use(ctx, WeatherFrom.WIDGET); begun() } else gaveUp() }
    private fun gaveUp() { app.weatherWidget.giveUp(); reload() }

    /** One thing that needs the internet: asks before it is turned on, and [then] does what belongs to that. */
    private fun goOnline(what: Online, name: Int, tells: Int, x: Pref<String>, then: () -> Unit = {}) {
        val at = Place.read(p[x]); val on = what.allowed(ctx); val here = { isAdded && !isStateSaved }
        link(str(name), if (on) at?.name ?: str(R.string.choose_place) else str(R.string.off)) {
            if (!on) GoOnline.ask(ctx, what, name, tells, x, here, { then(); reload() }) { reload() }
            else Question(ctx).setTitle(str(name)).setItems(arrayOf(str(R.string.choose_place), str(R.string.stay_offline))) { _, k -> if (k == 0) GoOnline.place(ctx, what, x, here) { reload() } else { what.allow(ctx, false); p[x] = ""; reload() } }.show()
        }
    }

    private val cardTimes by lazy { linkedMapOf(Card.ALWAYS to str(R.string.card_always), Card.HOURS to str(R.string.card_hours), Card.HEADPHONES to str(R.string.card_headphones), Card.DEVICE to str(R.string.card_device), Card.WIFI to str(R.string.card_wifi), Card.SKY to str(R.string.card_sky), Card.CHARGING to str(R.string.card_charging)) }
    /** The days of a week, from the one it begins with where the user is. */
    private val week get() = java.time.temporal.WeekFields.of(ctx.resources.configuration.locales[0]).firstDayOfWeek.let { f -> List(7) { f.plus(it.toLong()) } }
    private fun dayName(d: java.time.DayOfWeek, how: java.time.format.TextStyle) = d.getDisplayName(how, ctx.resources.configuration.locales[0])
    private fun daysOf(x: Card) = week.filter { it.value in x.days }.joinToString { dayName(it, java.time.format.TextStyle.SHORT_STANDALONE) }
    private fun schedule(x: Card) = listOf(whenShown(x), daysOf(x)).filter { it.isNotEmpty() }.joinToString(" · ")
    private fun whenShown(x: Card) = when (x.shown) {
        Card.HOURS -> str(R.string.card_between, clock(x.from), clock(x.to)); Card.DEVICE -> str(R.string.card_device_is, x.having)
        Card.SKY -> str(R.string.card_sky_is, Signs.SKY.entries.firstOrNull { it.key.name == x.having }?.let { str(it.value) }.orEmpty())
        else -> cardTimes[x.shown].orEmpty()
    }

    /** How many of a card's rows a widget needs. */
    private fun rowsOf(w: String) = android.appwidget.AppWidgetManager.getInstance(ctx).installedProviders.firstOrNull { it.provider.flattenToString() == w }?.let { kotlin.math.ceil(it.minHeight / ctx.dp(72).toFloat()).toInt().coerceIn(1, 6) } ?: 2
    private fun widgetName(s: String) = android.content.ComponentName.unflattenFromString(s)?.let { n -> android.appwidget.AppWidgetManager.getInstance(ctx).installedProviders.firstOrNull { it.provider == n }?.loadLabel(ctx.packageManager) ?: n.packageName } ?: str(R.string.none)
    /** Android keeps a number for every widget until it is told that it is gone. */
    private fun dropWidget(x: Card) { if (x.widgetId >= 0) android.appwidget.AppWidgetHost(ctx.applicationContext, Widgets.HOST_ID).deleteAppWidgetId(x.widgetId) }

    /** One card, on a page of its own. */
    private fun card(i: Int) {
        val all = Card.read(p[P.cards]); val card = all.getOrNull(i) ?: return; val c = ctx
        fun choose(slot: Int) { pendingCard = intArrayOf(i, slot); pick.launch(Intent(c, PickerActivity::class.java).putExtra(PickerActivity.EXTRA_MODE, PickerActivity.TARGET)) }
        link(str(R.string.card_title), card.title.ifEmpty { str(R.string.none) }) {
            val field = TextField(c).apply { setText(card.title); setSingleLine() }
            Question(c).setTitle(str(R.string.card_title)).setView(android.widget.FrameLayout(c).apply { setPadding(c.dp(22), c.dp(8), c.dp(22), 0); addView(field) }).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok) { _, _ -> save(i) { copy(title = field.text.toString().trim()) }; (activity as? SettingsScreen)?.retitle() }.show()
        }
        link(str(R.string.card_shown), whenShown(card)) {
            Question(c).setTitle(str(R.string.card_shown)).setItems(cardTimes.values.toTypedArray()) { _, k ->
                val kind = cardTimes.keys.elementAt(k)
                if (kind == Card.DEVICE) {
                    val there = Card.devices(c).toTypedArray()
                    if (there.isEmpty()) Question(c).setTitle(str(R.string.card_device)).setMessage(str(R.string.card_device_none)).setPositiveButton(android.R.string.ok, null).show()
                    else Question(c).setTitle(str(R.string.card_device)).setItems(there) { _, n -> save(i) { copy(shown = kind, having = there[n]) } }.show()
                } else if (kind == Card.SKY) {
                    val skies = Signs.SKY.entries.toList()
                    if (!WeatherFrom.sky(c)) Question(c).setTitle(str(R.string.card_sky)).setMessage(str(R.string.card_sky_needs)).setPositiveButton(android.R.string.ok, null).show()
                    else Question(c).setTitle(str(R.string.card_sky)).setItems(skies.map { str(it.value) }.toTypedArray()) { _, n -> save(i) { copy(shown = kind, having = skies[n].key.name) } }.show()
                } else if (kind != Card.HOURS) save(i) { copy(shown = kind) } else {
                    val h24 = android.text.format.DateFormat.is24HourFormat(c)
                    fun ask(title: Int, m: Int, then: (Int) -> Unit) = if (!isAdded) Unit else android.app.TimePickerDialog(c, { _, h, min -> then(h * 60 + min) }, m / 60, m % 60, h24).apply { setTitle(str(title)) }.over(c).show()
                    ask(R.string.from, card.from) { a -> ask(R.string.until, card.to) { b -> save(i) { copy(shown = kind, from = a, to = b) } } }
                }
            }.show()
        }
        link(str(R.string.card_days), daysOf(card).ifEmpty { str(R.string.card_every_day) }) {
            val on = week.map { card.days.isEmpty() || it.value in card.days }.toBooleanArray()
            Question(c).setTitle(str(R.string.card_days)).setMultiChoiceItems(week.map { dayName(it, java.time.format.TextStyle.FULL_STANDALONE) }.toTypedArray(), on) { _, k, x -> on[k] = x }.setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok) { _, _ -> save(i) { copy(days = week.filterIndexed { k, _ -> on[k] }.map { it.value }.toSet().takeIf { it.size < 7 }.orEmpty()) } }.show()
        }
        link(str(R.string.card_opens), PickerActivity.describe(c, card.main)) { choose(-1) }
        val at = Place.read(card.place)
        link(str(R.string.map), if (at == null) str(R.string.none) else if (Online.MAP.allowed(c)) at.name else at.name + " · " + str(R.string.off)) {
            fun find() = GoOnline.may(c, Online.MAP, R.string.map, R.string.map_tells) { GoOnline.place(c, Online.MAP, { isAdded && !isStateSaved }) { save(i) { copy(place = it.write()) } } }
            if (at == null) find() else Question(c).setTitle(str(R.string.map)).setItems(arrayOf(str(R.string.choose_place), str(R.string.none))) { _, k -> if (k == 0) find() else save(i) { copy(place = "") } }.show()
        }
        link(str(R.string.card_widget), widgetName(card.widget)) { pendingCard = intArrayOf(i, WIDGET); pick.launch(Intent(c, PickerActivity::class.java).putExtra(PickerActivity.EXTRA_MODE, PickerActivity.WIDGET).putExtra(PickerActivity.EXTRA_NOW, card.widget)) }
        if (card.widget.isNotEmpty()) { val rows = Array(6) { count(R.plurals.n_rows, it + 1) }; link(str(R.string.card_widget_height), rows[card.rows - 1]) { Question(c).setTitle(str(R.string.card_widget_height)).setItems(rows) { _, n -> save(i) { copy(rows = n + 1) } }.show() } }
        section(str(R.string.card_buttons)) {
            card.buttons.forEachIndexed { n, b -> link(str(R.string.button_n, n + 1), PickerActivity.describe(c, b)) { choose(n) } }
            if (card.buttons.size < Card.MAX_BUTTONS) link(str(R.string.add_button)) { choose(card.buttons.size) }
        }
        link(str(R.string.remove_card)) { dropWidget(card); p[P.cards] = Card.write(all.filterIndexed { n, _ -> n != i }); parentFragmentManager.popBackStack() }
    }

    // The steps of the first setup: the same settings as elsewhere, only fewer.

    /** Adjusts the chosen shape, if it is one that can be. */
    private fun dial(shape: Pref<String>, all: Map<String, Pref<Int>>) {
        val d = Shapes.dials[p[shape]] ?: return
        slider(all.getValue(p[shape]), str(when (p[shape]) { "SQUIRCLE" -> R.string.roundness; "FLOWER" -> R.string.petals; "CYLINDER" -> R.string.curve; else -> R.string.corner_size }), d.low, d.high, str(R.string.percent))
    }

    private fun pageDots() = choice(P.indicator, str(R.string.page_indicator), mapOf("DOTS" to str(R.string.indicator_dots), "CIRCLE" to str(R.string.indicator_circles), "LINE" to str(R.string.line), "NONE" to str(R.string.none)), pictures = { l -> l.map { Turning(ctx, it, p[P.indicatorColor]) } }) { reload() }
    private fun folderPreview() = choice(P.folderPreview, str(R.string.preview), mapOf("GRID" to str(R.string.preview_grid), "GRID_9" to str(R.string.preview_small_grid), "STACK" to str(R.string.preview_stack), "FAN" to str(R.string.preview_fan), "LINE" to str(R.string.line), "RADIAL_5" to str(R.string.preview_ring), "RADIAL_9" to str(R.string.preview_large_ring), "FIRST" to str(R.string.preview_first), "NONE" to str(R.string.nothing)), pictures = { v -> v.map { folderTile(ctx, it, p.shape(P.folderIconShape)) } })
    private fun shape() {
        choice(P.iconShape, str(R.string.icon_shape), shapes(), pictures = inShapes(P.iconShape)) { app.icons.refresh(); if (p[P.iconShape] == "PACK" && p.shape(P.iconShape) == "DEFAULT") toast(str(R.string.pack_no_shape)); reload() }
        dial(P.iconShape, P.iconDials)
    }
    private fun corners() = only(p[P.iconShape] == "CUSTOM" || p[P.folderIconShape] == "CUSTOM", str(R.string.icon_shape)) { P.corners.zip(CORNERS.values).forEach { (c, name) -> choice(c, str(name), names(KINDS), pictures = inShapes { kind -> "CORNERS=" + P.corners.joinToString(",") { if (it === c) kind else p[it] } }) } }
    private fun shapes() = names(if (p[P.iconPack].isEmpty()) SHAPES - "PACK" else SHAPES)

    private fun nights() = mapOf("OFF" to str(R.string.off), "ALWAYS" to str(R.string.always_on)) + (if (Support.systemNight) mapOf("SYSTEM" to str(R.string.follow_system)) else emptyMap()) + mapOf("SUN" to str(R.string.night_sun), "TIME" to str(R.string.on_schedule))

    private fun setupIcons() {
        sample(P.desktopCell)
        choice(P.iconShape, str(R.string.icon_shape), shapes() - "CUSTOM", pictures = inShapes(P.iconShape)) { app.icons.refresh(); reload() }; dial(P.iconShape, P.iconDials); slider(P.desktopCell.iconScale, str(R.string.icon_size), 40, 220, str(R.string.percent), 5)
        switch(P.desktopCell.label, str(R.string.show_labels)); switch(P.iconShadow, str(R.string.icon_shadow))
        choice(P.nightMode, str(R.string.page_night), nights())
    }

    private fun setupSearch() {
        choice(P.searchBar, str(R.string.search_bar), mapOf("WIDGET" to str(R.string.setup_bar_page), "TOP" to str(R.string.placement_top), "DOCK_ABOVE" to str(R.string.placement_above), "DOCK_BELOW" to str(R.string.placement_below)))
        choice(P.searchProvider, str(R.string.search_engine), Actions.PROVIDERS.mapValues { it.value.first.ifEmpty { str(R.string.provider_system) } } + Actions.quickly(ctx)) { if (p[P.searchProvider] == Engines.KAGI && Kagi.token(ctx).isEmpty()) editKnown(Engines.KAGI) }
        switch(P.searchCards, str(R.string.search_cards)); switch(P.searchContacts, str(R.string.include_contacts), str(R.string.include_contacts_about)) { if (it) contacts.launch(Manifest.permission.READ_CONTACTS) }
    }

    private fun setupDrawer() {
        sample(P.drawerCell)
        choice(P.drawerStyle, str(R.string.drawer_style), mapOf("VERTICAL" to str(R.string.style_vertical), "HORIZONTAL" to str(R.string.style_horizontal), "LIST" to str(R.string.style_list)))
        slider(P.drawerCols, str(R.string.columns), 2, 12); surface("DRAWER", str(R.string.background_color))
        switch(P.drawerSmart, str(R.string.smart_folders), str(R.string.smart_folders_about)) { if (it) toast(count(R.plurals.n_sorted, SmartFolders.fill(app))) }
        switch(P.drawerFrequent, str(R.string.frequent_row))
    }

    // ---- Permissions ----------------------------------------------------------------------------------------------

    /** Each permission with what it is for, and whether Mira has it. */
    private fun permissions(setup: Boolean = false) {
        note(str(R.string.permissions_about))
        for (a in Access.entries) {
            if (a == Access.SEND && (setup || android.os.Build.VERSION.SDK_INT < 33)) continue // asked for by the one button that needs it
            if (a == Access.BREEZY && (setup || !app.breezy.installed())) continue // the page about the weather asks for it
            val on = a.allowed(ctx)
            link(str(a.label), str(if (on) R.string.access_on else R.string.access_off, str(a.why))) { ask(a) }.apply { setIcon(if (on) R.drawable.ic_check_on else R.drawable.ic_check_off); isIconSpaceReserved = true }
            // Without a style, there is nothing to see on the icons. Later, that is on the page about notifications.
            if (setup && a == Access.NOTIFICATIONS && on) badgeStyle(str(R.string.page_badges)).isIconSpaceReserved = true
        }
        // Since Android 13, apps installed from a file are refused these two at first.
        if (android.os.Build.VERSION.SDK_INT >= 33 && !(BadgeService.enabled(ctx) && ActionService.enabled(ctx))) link(str(R.string.restricted), str(R.string.restricted_about)) { settings(Access.appInfo(ctx)) }.isIconSpaceReserved = true
        section(str(R.string.access_given)) { val has = ctx.packageManager.getPackageInfo(ctx.packageName, android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty(); for ((p, why) in Access.GIVEN) if (p.any { it in has }) note(str(why)) }
        section(str(R.string.access_never)) { note(str(R.string.access_never_about)) }
    }

    /** Opens the first of these that this phone has, or says that it has none. */
    private fun settings(vararg pages: Intent) {
        for (i in pages) try { return startActivity(i) } catch (_: android.content.ActivityNotFoundException) { } catch (_: SecurityException) { }
        toast(str(R.string.no_such_settings))
    }

    private var asked: Access? = null
    private var explained = false
    private val answer = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val a = asked ?: return@registerForActivityResult
        if (ok) { a.turnsOn?.let { p[it] = true }; if (a == Access.SEND) testBadge() }
        // After two refusals, Android answers by itself, without showing a question.
        else if (!explained && !shouldShowRequestPermissionRationale(a.permission!!)) Question(ctx).setTitle(str(a.label)).setMessage(str(R.string.access_refused))
            .setPositiveButton(str(R.string.open_settings)) { _, _ -> if (isAdded) settings(Access.appInfo(ctx)) }.setNegativeButton(android.R.string.cancel, null).show()
        reload()
    }
    /** Android's own switch for these does not say what Mira does with them, so that comes first. Whoever has them on is only led to the switch. */
    private fun agree(a: Access, tells: Int, then: () -> Unit) {
        if (a.allowed(ctx)) then()
        else Question(ctx).setTitle(str(a.label)).setMessage(str(tells)).setPositiveButton(str(R.string.agree)) { _, _ -> if (isAdded) then() }.setNegativeButton(str(R.string.no_thanks), null).show()
    }
    private fun ask(a: Access) = when {
        a == Access.HOME -> settings(Intent(Settings.ACTION_HOME_SETTINGS))
        a == Access.NOTIFICATIONS -> agree(a, R.string.agree_notifications) { settings(*Access.notifications(ctx).toTypedArray()) }
        a == Access.ACTIONS -> agree(a, R.string.agree_actions) { settings(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        a == Access.CLOCK -> clockCommand()
        a.allowed(ctx) -> settings(Access.appInfo(ctx))
        else -> { asked = a; explained = shouldShowRequestPermissionRationale(a.permission!!); answer.launch(a.permission) }
    }

    private fun clockCommand() = Question(ctx).setTitle(str(R.string.clock)).setMessage(str(R.string.clock_permission, Clock.command(ctx)))
        .setNeutralButton(str(R.string.copy_text)) { _, _ -> ctx.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("adb", Clock.command(ctx))) }
        .setPositiveButton(android.R.string.ok, null).show()

    private fun badgeStyle(name: String, f: (() -> Unit)? = null) = choice(P.badgeStyle, name, mapOf("OFF" to str(R.string.off), "COUNT" to str(R.string.badge_number), "DOT" to str(R.string.badge_dot), "DYNAMIC" to str(R.string.badge_icon)), f = f)

    private fun testBadge() { BadgeService.test(ctx); toast(str(R.string.test_notification_sent)) }

    private fun badges() {
        if (!BadgeService.enabled(ctx)) link(str(R.string.allow_notifications), str(R.string.allow_notifications_about)) { ask(Access.NOTIFICATIONS) }
        badgeStyle(str(R.string.badge_style)) { reload() }
        only(p[P.badgeStyle] != "OFF", str(R.string.badge_style)) {
            val corners = mapOf("TOP_RIGHT" to str(R.string.top_right), "TOP_LEFT" to str(R.string.top_left), "BOTTOM_RIGHT" to str(R.string.bottom_right), "BOTTOM_LEFT" to str(R.string.bottom_left))
            // Where it is shown, it is chosen around the sample.
            if (keep("spot") { Spot(ctx, str(R.string.position), corners) { p[P.badgePosition] = it } } == null) choice(P.badgePosition, str(R.string.position), corners)
            slider(P.badgeSize, str(R.string.size), 50, 200, str(R.string.percent), 10); slider(P.badgeRadius, str(R.string.corner_radius), 0, 100, str(R.string.percent), 5)
            val on = { Look.textOn(p[P.badgeColor]) }
            switch(P.badgeAutoColor, str(R.string.match_icon)); color(P.badgeColor, str(R.string.badge_colour), f = again)
            only(p[P.badgeStyle] != "DOT", str(R.string.badge_style)) { color(P.badgeText, str(R.string.badge_text_colour), auto = on) }
            switch(P.badgeOutline, str(R.string.outline)) { again() }; only(p[P.badgeOutline], str(R.string.outline)) { slider(P.badgeLineWidth, str(R.string.outline_width), 50, 300, str(R.string.percent), 25); color(P.badgeLine, str(R.string.outline_colour), auto = on) }
            switch(P.badgeOngoing, str(R.string.count_ongoing))
        }
        SwitchPreferenceCompat(ctx).add(str(R.string.badge_menu), str(R.string.badge_menu_about)) {
            val menus = listOf(P.popupItems, P.popupItemsDrawer); isPersistent = false; isChecked = menus.any { "NOTIFICATIONS" in p[it] }
            setOnPreferenceChangeListener { _, on -> menus.forEach { p[it] = if (on as Boolean) p[it] + "NOTIFICATIONS" else p[it] - "NOTIFICATIONS" }; true }
        }
        only(p[P.badgeStyle] != "OFF", str(R.string.badge_style)) {
            link(str(R.string.test_notification), str(R.string.test_notification_about)) { if (Access.SEND.allowed(ctx)) testBadge() else ask(Access.SEND) }
        }
    }

    /** All of it or a part, to a file or straight to another app. */
    private fun backUp() {
        val c = ctx; var chosen = MiraBackup.Part.ALL
        fun name() = "mira-${if (chosen == MiraBackup.Part.ALL) "" else chosen.name.lowercase() + "-"}${LocalDate.now()}.mirabackup"
        Question(c).setTitle(str(R.string.back_up)).setSingleChoiceItems(arrayOf(str(R.string.back_up_all), str(R.string.back_up_layout), str(R.string.back_up_settings)), 0) { _, i -> chosen = MiraBackup.Part.entries[i] }
            .setPositiveButton(str(R.string.save)) { _, _ -> if (isAdded && !isStateSaved) { part = chosen; save.ask(c, name()) } }
            .setNeutralButton(str(R.string.share)) { _, _ ->
                try {
                    val f = java.io.File(c.cacheDir, "shared").run { deleteRecursively(); mkdirs(); java.io.File(this, name()) }
                    f.outputStream().use { MiraBackup.write(app.store.snapshot(p), it, chosen, Themes(app).files(), Themes(app).state()) }
                    val send = Intent(Intent.ACTION_SEND).setType("application/octet-stream").putExtra(Intent.EXTRA_STREAM, androidx.core.content.FileProvider.getUriForFile(c, "${c.packageName}.files", f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    if (isAdded) startActivity(Intent.createChooser(send, null))
                } catch (e: IOException) { toast(str(R.string.backup_failed, e.message.orEmpty())) }
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun backup() {
        link(str(R.string.back_up), str(R.string.back_up_about)) { backUp() }
        link(str(R.string.restore), str(R.string.restore_about)) { startActivity(Intent(ctx, ImportActivity::class.java)) }
        link(str(R.string.import_launcher), str(R.string.import_launcher_about)) { startActivity(Intent(ctx, ImportActivity::class.java).putExtra(ImportActivity.EXTRA_LAUNCHERS, true)) }
        if (ImportActivity.canUndo(ctx)) link(str(R.string.undo_import), str(R.string.undo_import_about)) { startActivity(Intent(ctx, ImportActivity::class.java).putExtra(ImportActivity.EXTRA_UNDO, true)) }
        val left = p[P.unmapped]
        if (left.isNotEmpty()) link(str(R.string.not_carried), count(R.plurals.n_from_last_import, left.lines().size)) { Question(ctx).setTitle(str(R.string.not_carried_title)).setMessage(left)
            .setNeutralButton(str(R.string.copy_text)) { _, _ ->
                ctx.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText(str(R.string.not_carried), left))
                if (android.os.Build.VERSION.SDK_INT < 33) toast(str(R.string.copied)) // newer versions say so themselves
            }.setPositiveButton(android.R.string.ok, null).show() }
        link(str(R.string.reset_settings), str(R.string.reset_settings_about)) {
            Question(ctx).setMessage(str(R.string.reset_question))
                .setPositiveButton(str(R.string.reset)) { _, _ ->
                    val was = p.snapshot(); val keep = was.filterKeys { it in Store.LAYOUT_KEYS || it in Store.DRAWER_KEYS }
                    if (p.putAll(keep + (P.onboarded.key to true), clearFirst = true)) { Themes(app).restore(emptyMap()); toast(str(R.string.settings_reset)) }
                    else { p.putAll(was, clearFirst = true); toast(str(R.string.error_not_stored)) }
                }
                .setNegativeButton(android.R.string.cancel, null).show()
        }
    }

    /** Shows all of it before any of it goes anywhere. */
    private fun report() {
        val c = ctx; val text = Report.write(app)
        fun copy() = c.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText(str(R.string.page_report), text))
        link(str(R.string.report_open), str(R.string.report_open_about)) {
            copy()
            try { startActivity(Intent(Intent.ACTION_VIEW, Report.form(c))) } catch (_: android.content.ActivityNotFoundException) { toast(str(R.string.no_browser)) }
        }
        link(str(R.string.report_copy)) { copy(); toast(str(R.string.copied)) }
        link(str(R.string.report_save)) { saveReport.ask(ctx, "Mira report.txt") }
        section(str(R.string.report_all)) { LongText(c).add(str(R.string.report_none_of), text) { isSelectable = false } }
    }

    private fun about() {
        link(str(R.string.page_report), str(R.string.page_report_about)) { go("report") }
        link(str(R.string.version, ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName.orEmpty()), str(R.string.about_text)) {}
        link(str(R.string.page_versions), str(R.string.page_versions_about)) { go("versions") }
        link(str(R.string.setup_again), str(R.string.setup_again_about)) { startActivity(Intent(ctx, SetupActivity::class.java)) }
        link(str(R.string.privacy_policy), PRIVACY) { settings(Intent(Intent.ACTION_VIEW, PRIVACY.toUri())) }
        switch(P.automation, str(R.string.allow_automation), str(R.string.allow_automation_about, "app.miralauncher.ACTION"))
        link(str(R.string.action_restart)) { app.icons.forgetAll(); app.apps.reload(); app.changed(); toast(str(R.string.restarted)) }
    }

    /** What depends on the Android version: first on this phone, then version by version. */
    private fun versions() {
        val here = android.os.Build.VERSION.SDK_INT; val all = Support.limits
        section(str(R.string.android_n_here, Support.version(here))) {
            note(str(R.string.versions_count, all.count { it.works() }.toString(), all.size.toString()))
            for (x in all.sortedBy { it.works() }) {
                val limit = if (here < x.since) str(R.string.needs_android, Support.version(x.since)) else str(R.string.up_to_android, Support.version(x.until))
                VersionLine(ctx, false).add(str(x.name), if (x.works()) str(R.string.works_here) else listOfNotNull(limit, x.without.takeIf { it != 0 }?.let { str(it) }).joinToString(" ")) {
                    setIcon(if (x.works()) R.drawable.ic_tick else R.drawable.ic_none); isIconSpaceReserved = true
                }
            }
            note(str(R.string.version_makers))
        }
        section(str(R.string.every_version)) {
            for (v in (Support.versions.keys + here).sortedDescending()) {
                fun names(l: List<Support.Limit>) = l.joinToString(" · ") { str(it.name) }
                val new = all.filter { it.since == v && v > Support.OLDEST }; val gone = all.filter { it.until == v - 1 }
                val lines = listOfNotNull(str(R.string.version_oldest).takeIf { v == Support.OLDEST }, new.takeIf { it.isNotEmpty() }?.let { str(R.string.version_new, names(it)) }, gone.takeIf { it.isNotEmpty() }?.let { str(R.string.version_gone, names(it)) })
                VersionLine(ctx, v == here).add(str(if (v == here) R.string.android_n_here else R.string.android_n, Support.version(v)), lines.joinToString("\n").ifEmpty { str(R.string.version_same) }) {}
            }
        }
    }

    companion object {
        /** Followed by its number: the page of one card. */
        const val CARD = "card:"
        /** Stands for the widget where the places on a card are counted. */
        private const val WIDGET = -2
        /** Pages about something that can be seen on the home screen or in the drawer, with the pages within them. */
        /** Where everything can be taken back: see [Past]. */
        val STUDIOS = setOf("icons_studio", "themes_studio")
        val SHOWN = setOf("home", "dock", "drawer", "folders", "icons", "packs", "fill", "themes", "bars", "gestures", "search", "menu", "badges", "cards")
        /** All pages. Those within another have its name before theirs. */
        val TITLES = mapOf(
            "home" to R.string.page_home, "dock" to R.string.page_dock, "drawer" to R.string.action_app_drawer, "folders" to R.string.folders, "icons" to R.string.icons, "themes" to R.string.page_colours, "wallpaper" to R.string.menu_wallpaper, "bars" to R.string.page_bars,
            "gestures" to R.string.page_gestures, "search" to R.string.search, "menu" to R.string.long_press_menu, "badges" to R.string.page_badges, "cards" to R.string.page_cards, "weather" to R.string.weather, "backup" to R.string.page_backup, "permissions" to R.string.page_permissions, "about" to R.string.page_help,
            "packs" to R.string.icon_pack, "fill" to R.string.fill, "report" to R.string.page_report, "versions" to R.string.page_versions,
            "home_grid" to R.string.grid, "home_edges" to R.string.edges, "home_widgets" to R.string.menu_widgets, "home_cell" to R.string.icons_and_labels, "home_names" to R.string.name_style, "home_bar" to R.string.search_bar, "home_scroll" to R.string.scrolling, "home_indicator" to R.string.page_indicator, "home_feed" to R.string.feed,
            "dock_cell" to R.string.icons_and_labels, "dock_names" to R.string.name_style, "dock_corners" to R.string.corners, "dock_space" to R.string.space_around_icons,
            "drawer_order" to R.string.order, "drawer_missing" to R.string.missing_apps, "drawer_tabs" to R.string.tabs, "drawer_rows" to R.string.extra_rows, "drawer_grid" to R.string.grid, "drawer_cell" to R.string.icons_and_labels, "drawer_names" to R.string.name_style, "drawer_colours" to R.string.background_and_cards, "drawer_search" to R.string.search_bar, "drawer_menu" to R.string.menu_entries, "search_engines" to R.string.search_engines, "drawer_scroll" to R.string.scrolling, "drawer_open" to R.string.opening_and_closing,
            "folders_icon" to R.string.shape_and_colour, "folders_grid" to R.string.grid, "folders_window" to R.string.background, "folders_name" to R.string.folder_name, "folders_cell" to R.string.icons_and_labels, "folders_names" to R.string.name_style, "folders_animation" to R.string.animation,
            "icons_uncovered" to R.string.uncovered_icons, "icons_older" to R.string.older_icons, "icons_move" to R.string.movement, "themes_night" to R.string.night_colours, "icons_studio" to R.string.icon_studio, "themes_studio" to R.string.theme_studio,
        )
        /** Pages that became part of another. */
        val MOVED = mapOf("look" to "icons", "night" to "themes")
        /** What a page was called before, so that a search for it still finds what was there. */
        private const val PRIVACY = "https://miralauncher.app/privacy"
        private val OLD = mapOf("icons" to R.string.page_look, "bars" to R.string.page_look, "menu" to R.string.page_look, "about" to R.string.page_about)
        private val CELLS = mapOf("home" to P.desktopCell, "dock" to P.dockCell, "drawer" to P.drawerCell, "folders" to P.folderCell)
        private val CHIPS = setOf(P.drawerStyle, P.folderStyle, P.nightMode, P.badgeStyle)
        private val ICONS = mapOf("packs" to R.drawable.ic_page_look, "fill" to R.drawable.ic_page_look,
            "home" to R.drawable.ic_page_home, "dock" to R.drawable.ic_page_dock, "drawer" to R.drawable.ic_page_drawer, "folders" to R.drawable.ic_page_folders, "icons" to R.drawable.ic_page_look, "themes" to R.drawable.ic_page_themes, "wallpaper" to R.drawable.ic_page_wallpaper, "bars" to R.drawable.ic_page_bars,
            "gestures" to R.drawable.ic_page_gestures, "search" to R.drawable.ic_page_search, "menu" to R.drawable.ic_page_menu, "badges" to R.drawable.ic_page_badges, "cards" to R.drawable.ic_page_cards, "weather" to R.drawable.ic_cloud, "permissions" to R.drawable.ic_page_permissions, "backup" to R.drawable.ic_page_backup, "report" to R.drawable.ic_page_report, "about" to R.drawable.ic_page_about, "versions" to R.drawable.ic_info,
        )
        private val EFFECTS = Effects.names.zip(listOf(R.string.effect_simple, R.string.effect_cube, R.string.effect_card_stack, R.string.effect_tablet, R.string.effect_accordion, R.string.effect_flip, R.string.effect_wipe, R.string.effect_throw, R.string.effect_zoom, R.string.effect_revolving_door, R.string.effect_fade, R.string.effect_flip_vertical, R.string.effect_in_and_out)).toMap()
        private val SHAPES = Shapes.names.zip(listOf(R.string.shape_default, R.string.shape_circle, R.string.shape_squircle, R.string.shape_rounded, R.string.shape_square, R.string.shape_teardrop, R.string.shape_cylinder, R.string.shape_hexagon, R.string.shape_octagon, R.string.shape_pentagon, R.string.shape_heptagon, R.string.shape_hexagon_tall, R.string.shape_flower, R.string.shape_pebble, R.string.shape_vessel, R.string.shape_crop, R.string.shape_custom, R.string.shape_pack)).toMap()
        private val CORNERS = linkedMapOf("TOP_LEFT" to R.string.top_left, "TOP_RIGHT" to R.string.top_right, "BOTTOM_RIGHT" to R.string.bottom_right, "BOTTOM_LEFT" to R.string.bottom_left)
        private val KINDS = Shapes.corners.zip(listOf(R.string.shape_circle, R.string.shape_squircle, R.string.shape_rounded, R.string.shape_square, R.string.shape_cut)).toMap()
    }
}
