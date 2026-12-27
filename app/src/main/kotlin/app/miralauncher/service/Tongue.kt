package app.miralauncher.service

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.LocaleList
import android.os.Looper
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.annotation.VisibleForTesting
import java.util.concurrent.Executors

/**
 * Since Android 13, Mira can have another language than the phone. If it is changed while Mira is not running, Android starts Mira with the new one, but the
 * home screen, which it remembers, still has the old one, and at once all of Mira follows that. Only the setting itself can be trusted then.
 */
object Tongue {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    /** The setting that Android was last reminded of. Once is enough for each. */
    private var told: String? = null

    /** What the home screen has to be made with, as Android would not take it. */
    var instead: String? = null; private set

    /** Whether something with the languages [has] is wrong if [own] are set for Mira, or none are, and [phone] are those of the phone. */
    fun wrong(own: LocaleList, phone: LocaleList, has: LocaleList): Boolean {
        fun all(l: LocaleList) = (0 until l.size()).map { l[it].stripExtensions() }
        if (has.isEmpty) return false
        // Of the phone's languages, Android puts the first that Mira has before the others.
        return if (own.isEmpty) !phone.isEmpty && all(phone).toSet() != all(has).toSet() else own[0].stripExtensions() != has[0].stripExtensions()
    }

    /** [a] has come to the front. */
    fun check(a: Activity) {
        if (Build.VERSION.SDK_INT < 33) return
        val c = a.applicationContext
        worker.execute {
            val m = c.getSystemService(LocaleManager::class.java) ?: return@execute
            val (own, phone) = try { m.applicationLocales to m.systemLocales } catch (e: RuntimeException) { Log.w("Mira", "No word on the language", e); return@execute }
            // What Android gave it, whatever the screen has made of that.
            main.post { if (!a.isDestroyed && !a.isFinishing) compare(a, c, own, phone, listOf(c, a.baseContext).map { it.resources.configuration.locales }) }
        }
    }
    @RequiresApi(33) private fun compare(a: Activity, c: Context, own: LocaleList, phone: LocaleList, has: List<LocaleList>) {
        if (has.none { wrong(own, phone, it) }) { told = null; instead = null; return }
        val tags = own.toLanguageTags(); if (told == tags) return
        told = tags; instead = null; Log.i("Mira", "Has ${has.map { it.toLanguageTags() }}, but should have ${tags.ifEmpty { phone.toLanguageTags() }}")
        worker.execute {
            try { tell(c, own) } catch (e: RuntimeException) {
                // Android refuses it for as long as this process runs. Until then, at least what is on the screen can be right.
                Log.w("Mira", "The language stays for now", e)
                main.post { Shown.renew(); if (!own.isEmpty && !a.isDestroyed && !a.isFinishing && wrong(own, phone, a.resources.configuration.locales)) { instead = tags; a.recreate() } }
            }
        }
    }
    /** Set again, it reaches everything that Mira has, even though it is the same. */
    @RequiresApi(33) @VisibleForTesting internal var tell: (Context, LocaleList) -> Unit = { c, own -> c.getSystemService(LocaleManager::class.java).applicationLocales = own }

    /** For tests: waits until it has made up its mind. */
    @VisibleForTesting internal fun settle() = worker.submit { }.get()
}
