package app.miralauncher.settings

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import app.miralauncher.LongScreenshots
import app.miralauncher.R
import app.miralauncher.backup.Wallpapers
import app.miralauncher.str
import app.miralauncher.ui.LauncherActivity
import java.io.IOException
import kotlin.concurrent.thread

/** Where photo apps send a picture that the user wants to use as the wallpaper. It is seen behind their icons first, as one chosen in the settings is. */
class UseAs : Activity() {
    @androidx.annotation.RequiresApi(28) override fun getMainExecutor() = LongScreenshots.guard(super.getMainExecutor())

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val uri = intent.data; if (uri == null || !Paper.settable(this)) return none()
        // The other app lends the picture only as long as this is open.
        thread(name = "wallpaper") {
            val t = try { Wallpapers.upright(this).let { (w, h) -> Paper.Trial(Wallpapers.photo(contentResolver, uri, w, h), true) } } catch (_: IOException) { null } catch (_: RuntimeException) { null } catch (_: OutOfMemoryError) { null }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread; if (t == null) return@runOnUiThread none()
                Paper.trying = t
                startActivity(Intent(this, LauncherActivity::class.java).putExtra(LauncherActivity.EXTRA_PREVIEW, LauncherActivity.PAPER).putExtra(LauncherActivity.EXTRA_AT, LauncherActivity.ELSEWHERE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish()
            }
        }
    }
    private fun none() { Toast.makeText(applicationContext, str(if (Paper.settable(this)) R.string.file_not_read else R.string.theme_wallpaper_failed), Toast.LENGTH_SHORT).show(); finish() }
}
