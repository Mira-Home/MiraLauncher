package app.miralauncher.weather

import android.annotation.SuppressLint
import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.RemoteViews
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.str
import app.miralauncher.online.Degrees
import app.miralauncher.ui.opens
import app.miralauncher.weather.WidgetReader.again
import org.json.JSONException
import org.json.JSONObject
import java.io.File

/**
 * A widget of some weather app that Mira keeps out of sight, to show the temperature on it elsewhere. Android hands a widget over as plain
 * views, so what is written on it can be read. It is only as new as that app keeps it, and Mira knows nothing about it but what can be seen.
 */
class WeatherWidget(private val app: App) {
    /** Belongs to this phone, so it is not among the settings: a backup must not take the [id] elsewhere. */
    class Kept(val id: Int, val provider: ComponentName, /** Null as long as there is none. */ val number: Spot? = null, /** Null: none is wanted, or none was found. */ val picture: Spot? = null, /** The user has chosen the picture, or that there is none. */ val settled: Boolean = false)

    private val file get() = File(app.noBackupFilesDir, "weather_widget")
    private var read = false
    var kept: Kept? = null
        get() { if (!read) { read = true; field = load() }; return field }
        private set(x) { read = true; field = x; if (x == null) file.delete() else file.writeText(JSONObject().put("id", x.id).put("provider", x.provider.flattenToString()).put("number", x.number?.write()).put("picture", x.picture?.write()).put("settled", x.settled).toString()) }
    private fun load() = try {
        file.takeIf { it.exists() }?.readText()?.let(::JSONObject)?.run { Kept(getInt("id"), ComponentName.unflattenFromString(getString("provider"))!!, Spot.read(optString("number")), Spot.read(optString("picture")), optBoolean("settled")) }
    } catch (_: JSONException) { null } catch (_: java.io.IOException) { null }

    private val manager get() = AppWidgetManager.getInstance(app)
    // With a number of its own: the home screen gives back all of its widgets that it does not know, and stops listening when it is left.
    private val host by lazy { object : AppWidgetHost(app, HOST_ID) { override fun onCreateView(c: Context, id: Int, info: AppWidgetProviderInfo?): AppWidgetHostView = Hidden(app) } }
    val info: AppWidgetProviderInfo? get() = kept?.let { manager.getAppWidgetInfo(it.id) }
    val appName get() = kept?.provider?.packageName?.let { try { app.packageManager.getApplicationLabel(app.packageManager.getApplicationInfo(it, 0)).toString() } catch (_: android.content.pm.PackageManager.NameNotFoundException) { it } }.orEmpty()

    /** Built with the application's context, as Android does not let widgets use the views that an activity puts in the place of its own. */
    @SuppressLint("ViewConstructor")
    private inner class Hidden(c: Context) : app.miralauncher.ui.WidgetView(c) {
        override fun updateAppWidget(v: RemoteViews?) { super.updateAppWidget(v); soon() }
        /** Where it can be seen, the page it is on decides when it is laid out, and before that its pictures have no size. */
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) { super.onLayout(changed, l, t, r, b); if (early) { early = false; soon() } }
    }
    private var made: AppWidgetHostView? = null
    /** It has been read before it was laid out. */
    private var early = false

    /** The widget itself, for the page where the user chooses what to read. */
    fun view(): View? {
        val k = kept ?: return null; made?.takeIf { it.appWidgetId == k.id }?.let { return it }
        val i = manager.getAppWidgetInfo(k.id) ?: return null
        val v = host.createView(app, k.id, i); made = v
        val m = app.resources.displayMetrics; val (w, h) = size(i); val wide = (w / m.density).toInt(); val high = (h / m.density).toInt()
        // Many widgets show more when they have more room.
        manager.updateAppWidgetOptions(k.id, Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, wide); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, wide); putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, high); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, high)
        })
        soon(); return v
    }

    /** As wide as the screen allows, and at least two rows high. */
    fun size(i: AppWidgetProviderInfo): Pair<Int, Int> { val m = app.resources.displayMetrics; fun dp(n: Int) = (n * m.density).toInt()
        return minOf(m.widthPixels, m.heightPixels) - dp(32) to i.minHeight.coerceIn(dp(140), dp(280)) }

    // ---- Listening ------------------------------------------------------------------------------------------------

    private val looking = HashSet<Any>()
    /** Android tells about changes only while somebody looks. What changed meanwhile comes with the first look. */
    fun look(who: Any) { if (looking.add(who) && looking.size == 1) listen(); if (kept != null) { view(); soon() } }
    fun leave(who: Any) { if (looking.remove(who) && looking.isEmpty()) try { host.stopListening() } catch (_: RuntimeException) { } }
    // Too much at once is lost, but later changes do arrive: see the widgets on the home screen.
    private fun listen() { if (kept != null) try { host.startListening() } catch (e: RuntimeException) { android.util.Log.w("Mira", "The weather widget is fetched anew", e); made = null } }

    /** Everybody who shows something of it. */
    val watchers = LinkedHashSet<() -> Unit>()
    private val ui = Handler(Looper.getMainLooper())
    private val see = Runnable { see() }
    private fun soon() { ui.removeCallbacks(see); ui.post(see) }

    // Icons are drawn in the background.
    @Volatile private var value: WidgetReader.Number? = null
    @Volatile private var sign: Bitmap? = null
    /** A picture in one colour was made for the widget's own ground and takes the colour of what is around it here. */
    @Volatile var plain = false; private set
    private var seen = 0L
    var numbers: List<WidgetReader.Number> = emptyList(); private set
    var pictures: List<WidgetReader.Picture> = emptyList(); private set

    private fun see() {
        val v = made ?: return; val k = kept ?: return
        if (v.parent == null) manager.getAppWidgetInfo(k.id)?.let { i -> val (w, h) = size(i); v.measure(exactly(w), exactly(h)); v.layout(0, 0, w, h) }
        early = v.isLayoutRequested
        numbers = WidgetReader.numbers(v); pictures = WidgetReader.pictures(v)
        // The temperature now is usually the largest one, and the sign for the weather the largest picture. The user can choose others.
        val number = k.number ?: numbers.filter { it.degrees }.maxByOrNull { it.size }?.spot
        val picture = if (k.settled || number == null) k.picture else k.picture ?: pictures.filter { it.likely }.maxByOrNull { it.view.width * it.view.height }?.spot
        if (number != k.number || picture != k.picture) kept = Kept(k.id, k.provider, number, picture, k.settled)
        val now = number?.let { s -> numbers.again(s) { it.spot } }
        // Some say "Updating…" for a while. The last number is good enough for that, but not for the whole day.
        if (now != null) { value = now; seen = System.currentTimeMillis() } else if (System.currentTimeMillis() - seen !in 0..LAST) value = null
        if (now != null || value == null) picture?.let { s -> pictures.again(s) { it.spot } }.let { p -> val b = p?.view?.let(::draw); if (b == null || sign?.let { it.width == b.width && dots(it).contentEquals(dots(b)) } != true) { sign = b; plain = b?.let(::oneColour) == true } }
        watchers.toList().forEach { it() }; app.icons.tick()
    }
    private fun exactly(n: Int) = View.MeasureSpec.makeMeasureSpec(n, View.MeasureSpec.EXACTLY)

    /** The same for as long as the same can be seen on it. Null as long as nothing is known. */
    val moment: Any? get() = value?.let { listOf(it.text(app, Degrees.ofWidget(app.prefs)), sign) }

    /** What is known now. In one line with other things there, a picture in one colour gets their [ink], if there is one. */
    fun glance(ink: Int?): WeatherFrom.Glance? {
        val n = value ?: return null; val t = n.text(app, Degrees.ofWidget(app.prefs))
        return WeatherFrom.Glance(sign?.let { BitmapDrawable(app.resources, it).apply { if (plain && ink != null) colorFilter = PorterDuffColorFilter(ink, PorterDuff.Mode.SRC_IN) } }, t, t)
    }

    fun drawn(p: WidgetReader.Picture): Drawable? = draw(p.view)?.let { BitmapDrawable(app.resources, it) }

    /** The picture as it is on the widget, without the empty space around it. */
    private fun draw(v: View): Bitmap? {
        if (v.width <= 0 || v.height <= 0) return null
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); try { v.draw(Canvas(b)) } catch (_: IllegalArgumentException) { return null } // only screens can show this one
        val all = dots(b); val r = Rect(b.width, b.height, 0, 0)
        for (y in 0 until b.height) for (x in 0 until b.width) if (Color.alpha(all[y * b.width + x]) > 20) { r.left = minOf(r.left, x); r.right = maxOf(r.right, x + 1); r.top = minOf(r.top, y); r.bottom = maxOf(r.bottom, y + 1) }
        if (r.isEmpty) return null
        val side = maxOf(r.width(), r.height()); return Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also { Canvas(it).drawBitmap(b, r, Rect((side - r.width()) / 2, (side - r.height()) / 2, (side + r.width()) / 2, (side + r.height()) / 2), null) }
    }

    private fun dots(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    private fun oneColour(b: Bitmap): Boolean {
        val all = dots(b).filter { Color.alpha(it) > 200 }; if (all.isEmpty()) return true
        fun span(of: (Int) -> Int) = all.maxOf(of) - all.minOf(of)
        return span(Color::red) < 40 && span(Color::green) < 40 && span(Color::blue) < 40
    }

    // ---- Choosing -------------------------------------------------------------------------------------------------

    /** The one that is being chosen, by its number. It is not in use before [begin], so that whatever there was stays if it comes to nothing. In a file, as Mira may be ended while the user is in the settings of the widget. */
    private var trying: Int?
        get() = try { next.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() } catch (_: java.io.IOException) { null }
        set(x) { if (x == null) next.delete() else next.writeText("$x") }
    private val next get() = File(app.noBackupFilesDir, "weather_widget_next")

    /** Takes a widget of [i] in. What Android wants to be asked for that, [ask] does: true if it does not need to be. */
    fun take(i: AppWidgetProviderInfo): Boolean {
        giveUp(); val id = host.allocateAppWidgetId(); trying = id
        return manager.bindAppWidgetIdIfAllowed(id, i.profile, i.provider, null)
    }
    /** Android's question whether Mira may show widgets. */
    fun ask(i: AppWidgetProviderInfo) = android.content.Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, trying!!).putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, i.provider).putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, i.profile)

    /** Shows the widget's own settings, if it has any that come first. False if not. */
    fun configure(a: Activity, code: Int): Boolean {
        val id = trying ?: return false; if (manager.getAppWidgetInfo(id)?.configure == null) return false
        return try { host.startAppWidgetConfigureActivityForResult(a, id, 0, code, opens()); true } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }
    }
    /** It is there, and set up. Only now it takes the place of the one before it. */
    fun begin() {
        val id = trying ?: return; val i = manager.getAppWidgetInfo(id) ?: return giveUp()
        drop(); kept = Kept(id, i.provider); trying = null; if (looking.isNotEmpty()) { listen(); view() }
    }
    fun giveUp() { trying?.let(host::deleteAppWidgetId); trying = null }

    fun choose(n: WidgetReader.Number) { kept = kept?.run { Kept(id, provider, n.spot, picture, settled) }; soon() }
    fun choose(p: WidgetReader.Picture?) { kept = kept?.run { Kept(id, provider, number, p?.spot, true) }; soon() }

    fun drop() {
        (made?.parent as? ViewGroup)?.removeView(made); made = null; value = null; sign = null; seen = 0; numbers = emptyList(); pictures = emptyList()
        kept?.let { host.deleteAppWidgetId(it.id) }; kept = null
    }

    private companion object {
        const val HOST_ID = 0x0B7B
        const val LAST = 3 * 3_600_000L
    }
}
