package app.miralauncher.settings

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.result.ActivityResultCaller
import androidx.activity.result.contract.ActivityResultContracts
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.model.P
import app.miralauncher.online.Online
import app.miralauncher.str
import app.miralauncher.weather.Breezy
import app.miralauncher.weather.WeatherFrom

/** Goes over to one of those who tell the weather, once the user has read what that means and has agreed. [a] is the screen to ask on, as long as it is there. */
class WeatherSetup(caller: ActivityResultCaller, private val a: () -> Activity?) {
    private var then: (() -> Unit)? = null
    private var explained = false
    private val answer = caller.registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val a = a() ?: return@registerForActivityResult
        if (ok) take(a)
        // After two refusals, Android answers by itself, without showing a question.
        else if (!explained && !a.shouldShowRequestPermissionRationale(Breezy.PERMISSION)) Question(a).setTitle(a.str(R.string.breezy)).setMessage(a.str(R.string.access_refused))
            .setPositiveButton(a.str(R.string.open_settings)) { _, _ -> this.a()?.startActivity(Access.appInfo(a)) }.setNegativeButton(android.R.string.cancel, null).show()
    }
    private fun take(a: Activity) { WeatherFrom.use(a, WeatherFrom.BREEZY); then?.invoke(); then = null }

    /** [done] comes once there is a place to know the weather for. [yes] comes before that, once the user has agreed. */
    fun online(yes: () -> Unit = {}, done: () -> Unit) {
        val a = a() ?: return
        GoOnline.ask(a, Online.WEATHER, R.string.weather, R.string.weather_tells, P.weatherPlace, { this.a() != null }, { WeatherFrom.use(a, WeatherFrom.ONLINE); yes() }) { WeatherFrom.use(a, WeatherFrom.ONLINE); done() }
    }

    fun breezy(done: () -> Unit) {
        val a = a() ?: return
        if (!App.of(a).breezy.installed()) Question(a).setTitle(a.str(R.string.breezy)).setMessage(a.str(R.string.breezy_missing)).setNegativeButton(android.R.string.cancel, null).setPositiveButton(a.str(R.string.breezy_get)) { _, _ -> get(a) }.show()
        else Question(a).setTitle(a.str(R.string.from_breezy)).setMessage(a.str(R.string.breezy_tells)).setNegativeButton(android.R.string.cancel, null).setPositiveButton(a.str(R.string.agree)) { _, _ ->
            val here = this.a() ?: return@setPositiveButton; then = done
            if (App.of(a).breezy.allowed()) take(here) else { explained = here.shouldShowRequestPermissionRationale(Breezy.PERMISSION); answer.launch(Breezy.PERMISSION) }
        }.show()
    }

    /** From an app store, or else from where it is for everybody. */
    private fun get(a: Activity) { for (x in listOf("market://details?id=${Breezy.APP}", "https://f-droid.org/packages/${Breezy.APP}/")) try { return a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(x))) } catch (_: ActivityNotFoundException) { } }
}

/** The widget that the temperature is read from, as its app draws it. It is there to look at: a tap on it does nothing. */
@SuppressLint("ViewConstructor")
class WidgetBox(c: Context, private val widget: View, private val size: Pair<Int, Int>) : Preference(c) {
    init { layoutResource = R.layout.shelf; isSelectable = false }
    override fun onBindViewHolder(h: PreferenceViewHolder) {
        super.onBindViewHolder(h); val box = h.itemView as ViewGroup; if (widget.parent?.parent === box) return
        (widget.parent as? ViewGroup)?.removeView(widget); box.removeAllViews()
        box.addView(Hole(context).apply { addView(object : FrameLayout(context) { override fun onInterceptTouchEvent(e: android.view.MotionEvent) = true }.apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS; addView(widget, FrameLayout.LayoutParams(size.first, size.second, android.view.Gravity.CENTER))
        }, LinearLayout.LayoutParams(-1, size.second)) }, FrameLayout.LayoutParams(-1, size.second))
    }
    /** For its pictures. They are made to lie on a wallpaper: white as well as black can be seen on this. */
    companion object { const val GROUND = 0xFF55608A.toInt() }
}
