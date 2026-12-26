package app.miralauncher.weather

import android.content.Context
import android.graphics.drawable.Drawable
import androidx.annotation.StringRes
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.model.P
import app.miralauncher.online.Online
import app.miralauncher.online.Place
import app.miralauncher.online.Weather
import app.miralauncher.str
import app.miralauncher.ui.Signs
import app.miralauncher.ui.SkySign

/** Who tells Mira about the weather. Only one of them at a time, and only the first is on the internet. */
enum class WeatherFrom(@StringRes val label: Int) {
    ONLINE(R.string.from_online), BREEZY(R.string.from_breezy), WIDGET(R.string.from_widget);

    /** The weather in a few words, for a bar or a card. Without a [sign] there is only the temperature. [said] is for whoever listens. */
    class Glance(val sign: Drawable?, val text: String, val said: String)

    companion object {
        /** What the user has chosen, or null as long as that is nothing. */
        fun chosen(c: Context) = (entries.firstOrNull { it.name == App.of(c).prefs[P.weatherFrom] } ?: ONLINE).takeIf { it != ONLINE || Online.WEATHER.allowed(c) }

        /** The same, but only once it is ready to be used. After a backup from another phone it may not be. */
        fun ready(c: Context) = chosen(c)?.takeIf { when (it) {
            ONLINE -> Place.read(App.of(c).prefs[P.weatherPlace]) != null; BREEZY -> App.of(c).breezy.allowed(); WIDGET -> App.of(c).weatherWidget.kept?.number != null
        } }

        /** Whether it is known if the sun shines, and not only how warm it is. */
        fun sky(c: Context) = ready(c).let { it == ONLINE || it == BREEZY }

        /** Goes over to [from], or to none, and leaves nothing behind of what was there before. */
        fun use(c: Context, from: WeatherFrom?) {
            val app = App.of(c)
            if (from != ONLINE) { Online.WEATHER.allow(c, false); app.prefs[P.weatherPlace] = "" }
            if (from != BREEZY) app.breezy.forget()
            if (from != WIDGET) app.weatherWidget.drop()
            app.prefs[P.weatherFrom] = (from ?: ONLINE).name
        }

        /** What is known now. Asks for something newer only while somebody is [looking], and then calls [changed]. */
        fun glance(c: Context, looking: Boolean, ink: Int, changed: () -> Unit): Glance? =
            if (ready(c) == WIDGET) App.of(c).weatherWidget.glance(ink)
            else Weather.at(c, looking, changed)?.let { w -> Glance(SkySign(c, w.code, w.day, ink), w.text(c), "${c.str(Signs.SKY.getValue(w.sky))}, ${w.text(c)}") }

        /** Where that is, or at least who says so. */
        fun place(c: Context): String = when (ready(c)) {
            ONLINE -> Place.read(App.of(c).prefs[P.weatherPlace])?.name?.substringBefore(","); BREEZY -> App.of(c).breezy.place; WIDGET -> App.of(c).weatherWidget.appName; null -> null
        }.orEmpty()

        /** The app that tells it, if it is one. */
        fun app(c: Context): String? = when (ready(c)) { BREEZY -> Breezy.APP; WIDGET -> App.of(c).weatherWidget.kept?.provider?.packageName; else -> null }

        /** South of the equator the moon is seen the other way round. */
        fun south(c: Context) = if (chosen(c) == BREEZY) App.of(c).breezy.south else (Place.read(App.of(c).prefs[P.weatherPlace])?.lat ?: 0.0) < 0
    }
}
