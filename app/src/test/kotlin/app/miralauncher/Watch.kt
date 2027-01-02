package app.miralauncher

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import app.miralauncher.TestPhone.all
import app.miralauncher.ui.AppDrawer
import app.miralauncher.ui.CellLayout
import app.miralauncher.ui.FolderWindow
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration
import java.util.concurrent.TimeUnit

/**
 * Looks at what is seen on the way, and not only at how it ends. Whatever is on the screen before a change is looked at again in every single frame
 * that follows. If it is not among what the change is about, then it has to be the very same view, in the same place and just as visible.
 */
object Watch {
    private class Was(val name: String, val v: View, val x: Int, val y: Int, val alpha: Float)

    private fun place(a: LauncherActivity, v: View) = IntArray(2).also(v::getLocationInWindow)
    /** How much can be seen of it, with all that it is in. */
    private fun alpha(v: View): Float = generateSequence(v) { it.parent as? View }.fold(1f) { f, x -> if (x.visibility != View.VISIBLE) 0f else f * x.alpha * x.transitionAlpha }

    /** What lies on the pages, in the dock, in the drawer and in folders, and the windows of those. */
    private fun everything(a: LauncherActivity): List<Pair<String, View>> = a.root.all().filter { it.isShown && it.width > 0 }.mapNotNull { v ->
        when {
            v is IconView -> v.label.ifEmpty { "${v.contentDescription}" } to v
            v is FolderWindow -> "a folder's window" to v.panel
            v is AppDrawer -> "the drawer" to v
            v is CellLayout -> (if (generateSequence(v.parent) { it.parent }.any { it is FolderWindow }) "a folder's page" else "a page") to v
            v.parent is CellLayout -> v.javaClass.simpleName.ifEmpty { "something on a page" } to v
            else -> null
        }
    }

    /** Does [act], and says what else was touched by it. [about] are the names of what it is about. */
    fun changes(a: LauncherActivity, vararg about: String, frames: Int = 30, each: () -> Unit = {}, act: () -> Unit): List<String> {
        val before = everything(a).filter { it.first !in about && alpha(it.second) > 0 }.map { (n, v) -> val p = place(a, v); Was(n, v, p[0], p[1], alpha(v)) }
        check(before.isNotEmpty()) { "nothing to look at" }
        val bad = LinkedHashMap<String, String>(); var frame = 0
        val look = ViewTreeObserver.OnPreDrawListener {
            frame++
            for (w in before) if (w.name !in bad) {
                val p = place(a, w.v)
                val what = if (!w.v.isAttachedToWindow) "was replaced" else if (kotlin.math.abs(p[0] - w.x) > 1 || kotlin.math.abs(p[1] - w.y) > 1) "went from ${w.x}, ${w.y} to ${p[0]}, ${p[1]}"
                    else if (kotlin.math.abs(alpha(w.v) - w.alpha) > .01f) "was ${alpha(w.v)} instead of ${w.alpha} visible" else continue
                bad[w.name] = "${w.name} $what in frame $frame"
            }
            true
        }
        ShadowChoreographer.setPaused(true); ShadowChoreographer.setFrameDelay(Duration.ofMillis(16)) // or an animation is over at once
        try {
            act(); a.root.viewTreeObserver.addOnPreDrawListener(look)
            repeat(frames) { shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS); look.onPreDraw(); each() }
        } finally { a.root.viewTreeObserver.removeOnPreDrawListener(look); ShadowChoreographer.setPaused(false) }
        return bad.values.toList()
    }
}
