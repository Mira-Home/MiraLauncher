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
class Fitting : ViewModel() {
    var fit: Fit? = null
    /** What the page that is there by then does once a picture has been read. */
    var come: (() -> Unit)? = null
    override fun onCleared() { come = null }
}

/** Where the user chooses which part of a photo becomes the wallpaper. After that it is seen behind their own icons. */
class FitActivity : ShadedActivity() {
    private val held by viewModels<Fitting>()
    private var page: FitPage? = null
    /** Whether the photo is to be one of the user's wallpapers. Otherwise another app has sent it, and it becomes the wallpaper next. */
    private val mine get() = intent.getIntExtra(LauncherActivity.EXTRA_AT, LauncherActivity.ELSEWHERE) == MINE

    override fun onCreate(state: Bundle?) {
        super.onCreate(state); title = str(R.string.fit_photo); supportActionBar?.setDisplayHomeAsUpEnabled(true)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) { override fun handleOnBackPressed() = finish() })
        val fit = held.fit ?: Paper.trying?.let { t -> Paper.trying = null; Fit(t.picture, Wallpapers.upright(this).let { (w, h) -> h / w.toFloat() }) }?.also { held.fit = it } ?: return finish()
        page = FitPage(this, fit, false, if (mine) R.string.fit_add else R.string.fit_next) { next(fit) }.also(::setContentView); fitSystemBars(findViewById(android.R.id.content))
    }

    override fun onCreateOptionsMenu(m: Menu): Boolean { page?.menu(m, shades?.bar?.text ?: -1); return page != null }
    override fun onOptionsItemSelected(i: MenuItem) = if (i.itemId == android.R.id.home) true.also { finish() } else super.onOptionsItemSelected(i)

    private fun next(fit: Fit) {
        val from = fit.now()
        thread(name = "wallpaper") {
            val t = try { from.turned().let { (b, seen) -> Paper.Trial(b, true, seen) } } catch (_: OutOfMemoryError) { null }
            val kept = try { if (mine && t != null) Mine.add(this, t.picture, t.seen!!) else null } catch (_: java.io.IOException) { null }
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                if (t == null || mine && kept == null) { Toast.makeText(this, str(R.string.file_not_read), Toast.LENGTH_SHORT).show(); return@runOnUiThread finish() }
                if (kept != null) { PickActivity.want = PickWallpaper.PHOTO + kept.file.name; return@runOnUiThread finish() }
                Paper.trying = t
                startActivity(Intent(this, LauncherActivity::class.java).putExtra(LauncherActivity.EXTRA_PREVIEW, LauncherActivity.PAPER).putExtra(LauncherActivity.EXTRA_AT, LauncherActivity.ELSEWHERE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish()
            }
        }
    }

    companion object { const val MINE = 1
        fun start(c: Context, t: Paper.Trial, at: Int) { Paper.trying = t; c.startActivity(Intent(c, FitActivity::class.java).putExtra(LauncherActivity.EXTRA_AT, at)) } }
}
