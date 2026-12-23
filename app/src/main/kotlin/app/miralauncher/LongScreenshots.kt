package app.miralauncher

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.os.Build
import android.util.Log
import android.view.Display
import java.util.concurrent.Executor

/**
 * A long screenshot is taken in steps that Android runs within the app. From Android 12 to 15 it runs a step even if the screenshot was
 * cancelled while the step was waiting: what the step needs is gone by then, and the app crashes (ScrollCaptureConnection, which checks
 * for that since Android 16). Such a step is left out here. It would have had nothing to do any more.
 *
 * Android runs the steps with the main executor of the context that a window is made with. For a screen that comes from [App], and for a
 * question or a list on top of it from the activity.
 */
object LongScreenshots {
    private val here get() = Build.VERSION.SDK_INT in 31..35

    fun guard(c: Context): Context = if (!here) c else object : ContextWrapper(c) {
        private val guarded = guard(c.mainExecutor)
        override fun getMainExecutor() = guarded
        override fun createConfigurationContext(o: Configuration) = guard(super.createConfigurationContext(o))
        override fun createDisplayContext(d: Display) = guard(super.createDisplayContext(d))
    }

    fun guard(main: Executor): Executor = if (!here) main else Executor { step -> main.execute { run(step) } }

    private fun run(step: Runnable) {
        try { step.run() } catch (e: NullPointerException) {
            val above = e.stackTrace.map { it.className }.let { all -> all.indexOf("android.view.ScrollCaptureConnection").let { if (it < 0) throw e else all.take(it) } }
            if (above.any { it.startsWith("app.miralauncher") }) throw e // Mira's own fault, which must not be hidden
            Log.i("Mira", "A long screenshot was cancelled", e)
        }
    }
}
