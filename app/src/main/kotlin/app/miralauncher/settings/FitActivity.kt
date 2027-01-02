package app.miralauncher.settings

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.lifecycle.ViewModel
import app.miralauncher.R
import app.miralauncher.backup.Wallpapers
import app.miralauncher.icons.Fit
import app.miralauncher.str
import app.miralauncher.ui.LauncherActivity
import kotlin.concurrent.thread

/** What is being placed. It stays when the phone is turned, and goes with the page. */
class Fitting : ViewModel() { var fit: Fit? = null }

/** Where the user chooses which part of a photo becomes the wallpaper. After that it is seen behind their own icons. */
class FitActivity : ShadedActivity() {
    private val held by viewModels<Fitting>()
    private var page: FitPage? = null
    private val at get() = intent.getIntExtra(LauncherActivity.EXTRA_AT, LauncherActivity.ELSEWHERE)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state); title = str(R.string.fit_photo); supportActionBar?.setDisplayHomeAsUpEnabled(true)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) { override fun handleOnBackPressed() = back() })
        val fit = held.fit ?: Paper.trying?.let { t -> Paper.trying = null; Fit(t.picture, Wallpapers.upright(this).let { (w, h) -> h / w.toFloat() }) }?.also { held.fit = it } ?: return back()
        page = FitPage(this, fit, false) { next(fit) }.also(::setContentView); fitSystemBars(findViewById(android.R.id.content))
    }

    /** To where the photo was chosen. */
    private fun back() { if (at != LauncherActivity.ELSEWHERE) startActivity(Intent(this, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, LauncherActivity.PAPER).putExtra(SettingsScreen.EXTRA_AT, at)); finish() }

    override fun onCreateOptionsMenu(m: Menu): Boolean { page?.menu(m, shades?.bar?.text ?: -1); return page != null }
    override fun onOptionsItemSelected(i: MenuItem) = if (i.itemId == android.R.id.home) true.also { back() } else super.onOptionsItemSelected(i)

    private fun next(fit: Fit) {
        val from = fit.now()
        thread(name = "wallpaper") {
            val t = try { from.turned().let { (b, seen) -> Paper.Trial(b, true, seen) } } catch (_: OutOfMemoryError) { null }
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                if (t == null) { Toast.makeText(this, str(R.string.file_not_read), Toast.LENGTH_SHORT).show(); return@runOnUiThread back() }
                Paper.trying = t
                startActivity(Intent(this, LauncherActivity::class.java).putExtra(LauncherActivity.EXTRA_PREVIEW, LauncherActivity.PAPER).putExtra(LauncherActivity.EXTRA_AT, at).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish()
            }
        }
    }

    companion object { fun start(c: Context, t: Paper.Trial, at: Int) { Paper.trying = t; c.startActivity(Intent(c, FitActivity::class.java).putExtra(LauncherActivity.EXTRA_AT, at)) } }
}
