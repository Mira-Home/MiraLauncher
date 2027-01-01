package app.miralauncher.ui

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import app.miralauncher.R
import app.miralauncher.model.Card
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.online.Net
import app.miralauncher.online.Online
import app.miralauncher.online.Place
import app.miralauncher.online.Tiles
import app.miralauncher.online.Weather
import app.miralauncher.service.BadgeService
import app.miralauncher.settings.PickerActivity
import app.miralauncher.str
import app.miralauncher.weather.WeatherFrom
import java.time.LocalTime

/** How the weather is shown and called. */
object Signs {
    val SKY = mapOf(Weather.Sky.CLEAR to R.string.sky_clear, Weather.Sky.CLOUDS to R.string.sky_clouds, Weather.Sky.FOG to R.string.sky_fog, Weather.Sky.RAIN to R.string.sky_rain, Weather.Sky.SNOW to R.string.sky_snow, Weather.Sky.STORM to R.string.sky_storm)
}

/** Media controls and the user's own cards, on a surface of colour [bg]. Takes no room when there is nothing to show. */
@SuppressLint("ViewConstructor")
class CardsView(private val l: LauncherActivity, private val bg: Int) : LinearLayout(l) {
    private val p = l.app.prefs
    private val fg = Look.textOn(bg)
    private val sessions = l.getSystemService(MediaSessionManager::class.java)
    private val listener = MediaSessionManager.OnActiveSessionsChangedListener { follow(it.orEmpty()) }
    private var players: List<MediaController> = emptyList()
    private var watching = false
    /** Nothing is fetched for a card that nobody sees. */
    private var seen = false
    private val onWeather = ::refresh
    private val callback = object : MediaController.Callback() {
        /** Some apps report how far they are every second. Only the bar has to know. */
        override fun onPlaybackStateChanged(state: PlaybackState?) { if (players.map(::plays) != shown) refresh() else track?.follow() }
        override fun onMetadataChanged(data: MediaMetadata?) = refresh()
    }

    /** How far the track is, if the card that is there shows that. */
    private var track: Track? = null

    /** Whether each player played, paused or was quiet when the cards were made. */
    private var shown = emptyList<Boolean?>()
    private fun plays(c: MediaController): Boolean? = (c.playbackState?.state ?: PlaybackState.STATE_NONE).let { if (it in QUIET) null else it == PlaybackState.STATE_PLAYING }

    init { orientation = VERTICAL; refresh() }

    /** Listens only while it can be seen. */
    override fun onVisibilityAggregated(visible: Boolean) { super.onVisibilityAggregated(visible); seen = visible; watch(visible); if (visible) refresh() }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); l.app.weatherWidget.watchers += onWeather }
    override fun onDetachedFromWindow() { watch(false); l.app.weatherWidget.watchers -= onWeather; super.onDetachedFromWindow() }

    private fun watch(on: Boolean) {
        if (on == watching) return
        if (on) {
            if (!p[P.cardMedia] || !BadgeService.enabled(l)) return
            val me = ComponentName(l, BadgeService::class.java)
            try { sessions.addOnActiveSessionsChangedListener(listener, me); watching = true; follow(sessions.getActiveSessions(me)) } catch (_: SecurityException) { watching = false }
        } else { sessions.removeOnActiveSessionsChangedListener(listener); follow(emptyList()); watching = false }
    }

    private fun follow(all: List<MediaController>) {
        players.forEach { it.unregisterCallback(callback) }
        players = all.filter { c -> p[P.cardMediaSkip].none { it.startsWith(c.packageName + "/") } }
        players.forEach { it.registerCallback(callback) }
        refresh()
    }

    fun refresh() {
        removeAllViews(); track = null; shown = players.map(::plays)
        // What plays comes before what is paused. A player can stop at any moment, so each is asked only once.
        if (p[P.cardMedia]) players.zip(shown).filter { it.second != null }.sortedBy { it.second != true }.firstNotNullOfOrNull { (c, on) -> c.metadata?.let { Triple(c, it, on == true) } }?.let { (c, m, on) -> media(c, m, on) }
        weather(); map()
        val all = Card.read(p[P.cards]); if (all.isEmpty()) return
        val now = Card.Now(LocalTime.now().run { hour * 60 + minute }, headphones(), charging(), wifi(), Card.devices(l), if (all.any { it.shown == Card.SKY }) forecast()?.sky?.name else null, java.time.LocalDate.now().dayOfWeek.value)
        all.forEachIndexed { i, c -> if (!c.empty && !(c.onlyMap && !Online.MAP.allowed(l)) && c.due(now)) own(c, i) }
    }

    private fun headphones() = l.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in HEADPHONES }
    private fun wifi() = l.getSystemService(android.net.ConnectivityManager::class.java).run { getNetworkCapabilities(activeNetwork)?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true }
    private fun charging() = (l.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0

    private fun card(fill: LinearLayout.() -> Unit) = addView(LinearLayout(l).apply {
        orientation = VERTICAL; background = Look.pressable(ColorUtils.blendARGB(ColorUtils.setAlphaComponent(bg, 255), fg, .08f), dp(18).toFloat()); setPadding(dp(12), dp(10), dp(12), dp(10)); fill()
    }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { setMargins(dp(12), dp(4), dp(12), dp(4)) })

    private fun words(s: CharSequence, size: Float, faint: Boolean = false) = TextView(l).apply { textAlignment = View.TEXT_ALIGNMENT_VIEW_START; text = s; textSize = size; setTextColor(fg); alpha = if (faint) .7f else 1f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }

    private fun LinearLayout.button(icon: Int, name: Int, size: Int, act: () -> Unit) = addView(ImageView(l).apply {
        setImageResource(icon); setColorFilter(fg); contentDescription = str(name); setPadding(dp(size / 4), dp(size / 4), dp(size / 4), dp(size / 4)); background = Look.pressable(Color.TRANSPARENT, dp(size).toFloat()); setOnClickListener { act() }
    }, LayoutParams(dp(size), dp(size)))

    private fun media(c: MediaController, m: MediaMetadata, playing: Boolean) = card {
        val small = p[P.cardMediaCompact]
        val title = (m.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: m.getText(MediaMetadata.METADATA_KEY_TITLE) ?: "").toString()
        val by = (m.getText(MediaMetadata.METADATA_KEY_ARTIST) ?: m.getText(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: m.getText(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: "").toString()
        val what = listOf(title, by).filter { it.isNotBlank() }.joinToString(" – ")
        setOnClickListener { l.app.apps.all.firstOrNull { it.component.packageName == c.packageName }?.let { l.actions.open(it.target) } }
        // A small card keeps its room for the name of the track. The arrow brings the other buttons back.
        val extras = if (small && resources.configuration.screenWidthDp < 480) emptySet() else p[P.cardMediaButtons]
        val controls: LinearLayout.() -> Unit = {
            val s = if (small) 40 else 48
            if ("SHARE" in extras) button(R.drawable.ic_share, R.string.share, s) { l.actions.open(Launchable.Launch(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, what), null), "")) }
            if (!small) button(R.drawable.ic_previous, R.string.previous_track, s) { c.transportControls.skipToPrevious() }
            button(if (playing) R.drawable.ic_pause else R.drawable.ic_play, if (playing) R.string.pause else R.string.play, s) { c.transportControls.run { if (playing) pause() else play() } }
            button(R.drawable.ic_next, R.string.next_track, s) { c.transportControls.skipToNext() }
            if ("SEARCH" in extras) button(R.drawable.ic_search, R.string.search, s) { l.actions.searchIn(c.packageName, what) }
        }
        addView(LinearLayout(l).apply {
            gravity = Gravity.CENTER_VERTICAL
            val art = m.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
                ?: l.app.apps.all.firstOrNull { it.component.packageName == c.packageName }?.let(l.app.icons::of)
            val side = dp(if (small) 40 else 64)
            addView(ImageView(l).apply { setImageBitmap(art); scaleType = ImageView.ScaleType.CENTER_CROP; background = Look.rounded(Color.TRANSPARENT, dp(10).toFloat()); clipToOutline = true }, LayoutParams(side, side).apply { marginEnd = dp(12) })
            addView(LinearLayout(l).apply { orientation = VERTICAL; addView(words(title, 16f)); if (by.isNotBlank()) addView(words(by, 13f, true)) }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            if (small) controls()
            button(R.drawable.ic_up, if (small) R.string.player_larger else R.string.player_smaller, 40) { p[P.cardMediaCompact] = !small; refresh() }
            if (small) getChildAt(childCount - 1).rotation = 180f
        })
        val long = m.getLong(MediaMetadata.METADATA_KEY_DURATION)
        if (!small && long > 0) Track(l, c, long, fg).let { track = it; addView(it) }
        if (!small) addView(LinearLayout(l).apply { gravity = Gravity.CENTER; controls() })
    }

    private fun forecast() = Weather.at(l, seen, onWeather)

    private fun weather() {
        val from = WeatherFrom.ready(l) ?: return
        val w = forecast(); val now = WeatherFrom.glance(l, seen, fg, onWeather)
        card {
            // On a widget there is nothing but the temperature to be sure of.
            val sky = if (w != null) str(Signs.SKY.getValue(w.sky)) else if (now == null) str(R.string.weather_waiting) else null
            if (from != WeatherFrom.ONLINE) setOnClickListener { l.actions.weather() }
            addView(LinearLayout(l).apply {
                gravity = Gravity.CENTER_VERTICAL
                now?.sign?.let { addView(ImageView(l).apply { setImageDrawable(it) }, LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(12) }) }
                addView(LinearLayout(l).apply { orientation = VERTICAL; addView(words(WeatherFrom.place(l).ifEmpty { str(R.string.weather) }, 16f)); if (sky != null) addView(words(sky, 13f, true)) }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                if (now != null) addView(words(now.text, 28f))
            })
            val days = w?.days.orEmpty().filter { !it.date.isBefore(java.time.LocalDate.now().minusDays(1)) }
            if (days.isNotEmpty()) addView(LinearLayout(l).apply {
                setPadding(0, dp(10), 0, dp(4))
                for (d in days) addView(LinearLayout(l).apply {
                    orientation = VERTICAL; gravity = Gravity.CENTER; val name = d.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())
                    val range = w!!.range(l, d); contentDescription = "$name, ${str(Signs.SKY.getValue(d.sky))}, $range"
                    addView(words(name, 12f, true).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER }); addView(ImageView(l).apply { setImageDrawable(SkySign(l, d.code, true, fg)) }, LayoutParams(dp(24), dp(24)).apply { topMargin = dp(4); bottomMargin = dp(4) }); addView(words(range, 12f).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER })
                }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            })
            if (from == WeatherFrom.ONLINE) source(R.string.weather_source, "https://open-meteo.com/")
        }
    }

    private fun map() {
        if (!Online.MAP.allowed(l)) return
        val at = Place.read(p[P.mapPlace]) ?: return
        card { map(at) }
    }
    private fun LinearLayout.map(at: Place) {
        setOnClickListener { l.actions.open(Launchable.Launch(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("geo:${at.lat},${at.lon}?q=${at.lat},${at.lon}(${android.net.Uri.encode(at.name)})")), "")) }
        addView(words(at.name.substringBefore(","), 16f))
        // Drawn at half the density, so that names on the map can be read and few tiles are needed.
        addView(MapPicture(l, at, { seen }) { refresh() }, LayoutParams(LayoutParams.MATCH_PARENT, dp(160)).apply { topMargin = dp(8); bottomMargin = dp(4) })
        source(R.string.map_source, "https://www.openstreetmap.org/copyright")
    }

    /** Who the data is from, which they ask to be told wherever it shows. */
    private fun LinearLayout.source(name: Int, url: String) = addView(words(str(name), 11f, true).apply { textAlignment = TEXT_ALIGNMENT_VIEW_END; setOnClickListener { l.actions.open(Launchable.Launch(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)), "")) } })

    /** The widget is asked for its number once, on the card itself. A widget can be in one place only: where it can be seen. */
    private fun LinearLayout.widget(c: Card, i: Int) {
        val v = if (!seen) View(l) else l.widgets.onCard(c.widget, c.widgetId) { id ->
            val all = Card.read(p[P.cards]); if (all.getOrNull(i)?.widget == c.widget) p[P.cards] = Card.write(all.toMutableList().apply { this[i] = this[i].copy(widgetId = id) }); refresh()
        }
        addView(v, LayoutParams(LayoutParams.MATCH_PARENT, dp(72 * c.rows)).apply { topMargin = if (childCount > 0) dp(8) else 0 })
    }

    private fun own(c: Card, i: Int) = card {
        val name = c.title.ifEmpty { c.main?.let { PickerActivity.describe(l, it) }.orEmpty() }
        c.main?.let { t -> setOnClickListener { l.actions.open(t) } }
        if (name.isNotEmpty() || c.main != null) addView(LinearLayout(l).apply {
            gravity = Gravity.CENTER_VERTICAL
            c.main?.let { addView(ImageView(l).apply { setImageDrawable(l.app.icons.of(it)?.let(l.app.icons::image)) }, LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(12) }) }
            addView(words(name, 16f), LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        })
        if (c.widget.isNotEmpty()) widget(c, i)
        if (Online.MAP.allowed(l)) Place.read(c.place)?.let { at ->
            // What the card opens stays with its name, and the map opens the place.
            if (childCount == 0) map(at) else addView(LinearLayout(l).apply { orientation = VERTICAL; setPadding(0, dp(8), 0, 0); map(at) })
        }
        if (c.buttons.isNotEmpty()) addView(LinearLayout(l).apply {
            setPadding(0, dp(8), 0, 0); weightSum = maxOf(4, c.buttons.size).toFloat()
            for (t in c.buttons) addView(LinearLayout(l).apply {
                orientation = VERTICAL; gravity = Gravity.CENTER; val says = PickerActivity.describe(l, t); contentDescription = says
                background = Look.pressable(Color.TRANSPARENT, dp(12).toFloat()); setOnClickListener { l.actions.open(t) }; setPadding(0, dp(4), 0, dp(4))
                addView(ImageView(l).apply { setImageDrawable(l.app.icons.of(t)?.let(l.app.icons::image)) }, LayoutParams(dp(36), dp(36))); addView(words(says, 11f, true).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER })
            }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        })
    }

    private companion object {
        val QUIET = setOf(PlaybackState.STATE_NONE, PlaybackState.STATE_STOPPED, PlaybackState.STATE_ERROR)
        val HEADPHONES = setOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_USB_HEADSET, 26 /* TYPE_BLE_HEADSET, new in Android 12 */)
    }
}

/** A still map around [at]. Asks only for the tiles that it shows, and keeps them for a month. */
@SuppressLint("ViewConstructor")
class MapPicture(private val l: LauncherActivity, private val at: Place, private val seen: () -> Boolean, private val changed: () -> Unit) : View(l) {
    private val tiles = HashMap<String, android.graphics.Bitmap?>()
    private val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val grow = maxOf(1f, resources.displayMetrics.density / 1.5f)

    init { contentDescription = str(R.string.map_of, at.name); background = Look.rounded(0xFFE4E0D8.toInt(), dp(12).toFloat()); clipToOutline = true }

    override fun onDraw(c: android.graphics.Canvas) {
        val w = (width / grow).toInt(); val h = (height / grow).toInt(); if (w <= 0 || h <= 0) return
        c.save(); c.scale(grow, grow)
        for ((url, x, y) in Tiles.around(at, w, h)) tile(url)?.let { c.drawBitmap(it, x.toFloat(), y.toFloat(), paint) }
        c.restore()
        paint.color = 0xFFFFFFFF.toInt(); c.drawCircle(width / 2f, height / 2f, dp(9).toFloat(), paint)
        paint.color = 0xFFD5472B.toInt(); c.drawCircle(width / 2f, height / 2f, dp(6).toFloat(), paint)
    }

    private fun tile(url: String) = tiles.getOrPut(url) { Net.kept(l, Online.MAP, url, MONTH, seen()) { if (isAttachedToWindow) { tiles.clear(); invalidate() } else changed() }?.let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) } }

    private companion object { const val MONTH = 30 * 86_400_000L }
}
