package app.miralauncher

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.miralauncher.service.Shown
import app.miralauncher.model.P
import app.miralauncher.ui.LauncherActivity
import org.junit.Assert.assertEquals
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLauncherApps
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter.from
import java.io.File
import java.util.concurrent.TimeUnit

/** The simulated phone has no apps of its own, so tests put made-up ones on it. */
object TestPhone {
    val app get() = App.of(ApplicationProvider.getApplicationContext())
    /** After a change of language Mira ends itself, and here that would end the tests. */
    init { Shown.end = { } }

    fun key(pkg: String) = "$pkg/$pkg.Main#-1"

    /** Installs apps, each a package and its name. Only for the newest Android, whose way of describing an app this copies. */
    fun install(vararg apps: Pair<String, String>, category: Int = ApplicationInfo.CATEGORY_UNDEFINED) {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 36)
        for ((pkg, name) in apps) {
            val i = ActivityInfo().apply {
                packageName = pkg; this.name = "$pkg.Main"; nonLocalizedLabel = name; exported = true
                applicationInfo = ApplicationInfo().apply { packageName = pkg; flags = ApplicationInfo.FLAG_INSTALLED; enabled = true; this.category = category }
            }
            shadowOf(app.packageManager).installPackage(android.content.pm.PackageInfo().apply { packageName = pkg; applicationInfo = i.applicationInfo; activities = arrayOf(i) })
            offer(i)
        }
        app.apps.reload()
    }

    /** Puts something in the list of apps. */
    fun offer(i: ActivityInfo) {
        val inner = Class.forName("android.content.pm.LauncherActivityInfoInternal")
        // Its arguments differ from one Android to the next: fill in those that matter by their type.
        val make = inner.declaredConstructors.first { c -> ActivityInfo::class.java in c.parameterTypes }.apply { isAccessible = true }
        val told = make.newInstance(*make.parameterTypes.map { t ->
            when (t) {
                ActivityInfo::class.java -> i
                UserHandle::class.java -> Process.myUserHandle()
                Boolean::class.java -> true
                Class.forName("android.content.pm.IncrementalStatesInfo") -> ReflectionHelpers.callConstructor(t, from(Boolean::class.java, false), from(Float::class.java, 1f), from(Long::class.java, 0L))
                else -> null
            }
        }.toTypedArray())
        val made = LauncherActivityInfo::class.java.getDeclaredConstructor(Context::class.java, inner).apply { isAccessible = true }.newInstance(app, told)
        org.robolectric.shadow.api.Shadow.extract<ShadowLauncherApps>(app.getSystemService(LauncherApps::class.java)).addActivity(Process.myUserHandle(), made as LauncherActivityInfo)
    }

    fun settle() = shadowOf(Looper.getMainLooper()).idleFor(700, TimeUnit.MILLISECONDS)

    /** Goes on with the page that is on the screen once it has [id]: on the way there, one page can take the place of another. */
    fun <A : Activity> ActivityScenario<A>.once(id: Int, test: (A) -> Unit) {
        var there = false
        for (i in 0 until 200) { onActivity { settle() }; onActivity { there = it.findViewById<View>(id) != null }; if (there) break; Thread.sleep(50) }
        org.junit.Assert.assertTrue("waited for the page in vain", there); onActivity(test)
    }

    /** Opens the launcher as on a phone already set up. */
    fun launcher(test: (LauncherActivity) -> Unit) {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 36)
        app.prefs[P.onboarded] = true
        ActivityScenario.launch(LauncherActivity::class.java).use { s -> s.onActivity { settle(); test(it) } }
    }

    /** Changes the language of the phone. Android tells an app about that, and Robolectric does not. The home screen goes by what Mira was told. */
    fun speak(language: String) {
        RuntimeEnvironment.setQualifiers("+$language"); app.onConfigurationChanged(app.resources.configuration)
        org.junit.Assert.assertEquals(app.resources.configuration.locales.toLanguageTags(), app.languages)
    }

    /** Turns the phone, which Robolectric does not do for the size of the window. */
    fun turn(a: app.miralauncher.ui.LauncherActivity, way: String) {
        RuntimeEnvironment.setQualifiers(way); val c = a.resources.configuration
        a.window.decorView.run { val w = (c.screenWidthDp * 2); val h = c.screenHeightDp * 2; dispatchConfigurationChanged(c); a.onConfigurationChanged(c); measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); layout(0, 0, w, h) }
        settle(); a.window.decorView.run { measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)); layout(0, 0, width, height) }; settle()
    }
    /** A widget of an app that is here, [high] dp high. */
    fun widget(pkg: String, name: String, high: Int, hidden: Boolean = false) {
        val d = app.resources.displayMetrics.density
        shadowOf(android.appwidget.AppWidgetManager.getInstance(app)).addInstalledProvider(org.robolectric.util.ReflectionHelpers.newInstance(android.appwidget.AppWidgetProviderInfo::class.java).apply {
            provider = android.content.ComponentName(pkg, "$pkg.$name"); widgetCategory = android.appwidget.AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN; minWidth = (180 * d).toInt(); minHeight = (high * d).toInt()
            @Suppress("DEPRECATION") run { label = name }; if (hidden) widgetFeatures = android.appwidget.AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER
            org.robolectric.util.ReflectionHelpers.setField(this, "providerInfo", android.content.pm.ActivityInfo().apply { packageName = pkg; this.name = "$pkg.$name"; nonLocalizedLabel = name; applicationInfo = app.packageManager.getApplicationInfo(pkg, 0) })
        })
    }

    /** FileProvider remembers where the app keeps its files, which is somewhere else in every test. */
    fun forgetFolders() = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache").run { isAccessible = true; (get(null) as MutableMap<*, *>).clear() }
    fun View.all(): List<View> = listOf(this) + if (this is ViewGroup) (0 until childCount).flatMap { getChildAt(it).all() } else emptyList()
    fun Activity.shown() = window.decorView.all().filter { it.isShown }
    fun Activity.texts() = shown().mapNotNull { (it as? TextView)?.text?.toString()?.takeIf(String::isNotBlank) }

    /** Taps whatever carries these words. */
    /** Waits for something that is fetched in the background. */
    fun Activity.until(words: String) { for (i in 1..200) { settle(); if (words in texts()) return; Thread.sleep(20) }; throw AssertionError("no $words in ${texts()}") }
    fun Activity.press(words: Int) = press(getString(words))
    fun Activity.press(words: String) {
        val v = shown().last { it.contentDescription == words || (it as? TextView)?.text?.toString() == words }
        generateSequence(v) { it.parent as? View }.first { it.isClickable }.performClick(); settle()
    }

    /** Pictures to look at, only when asked for: PICTURES=/some/folder ./gradlew test */
    fun Activity.picture(name: String) = window.decorView.picture(name)
    /** An alignment goes before the gravity: one that starts where reading does makes nothing of a gravity in the middle or at the end. */
    private fun TextView.contradicts() = textAlignment == View.TEXT_ALIGNMENT_VIEW_START && (gravity and Gravity.RELATIVE_HORIZONTAL_GRAVITY_MASK).let { it == Gravity.CENTER_HORIZONTAL || it == Gravity.END }

    /** Always draws, as some things only happen then, and keeps the picture if there is a place for it. */
    fun View.picture(name: String) {
        assertEquals("$name: meant to be in the middle or at the end", emptyList<String>(), all().filterIsInstance<TextView>().filter { it.isShown && it.contradicts() }.map { it.text.toString() })
        val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(b).run { drawColor(0xFF3A4668.toInt()); draw(this) }
        val dir = System.getenv("PICTURES") ?: return
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

/** How many bright points of [square], an icon in a square, are cut off in [b], the same in [shape]. In a thin one, such as a star, what is on an icon is smaller. */
internal fun cutOff(square: android.graphics.Bitmap, b: android.graphics.Bitmap, shape: String, from: Int = 0): Int {
    val room = app.miralauncher.icons.IconShapes.room(shape); val w = b.width
    fun points(x: android.graphics.Bitmap) = IntArray(w * b.height).also { x.getPixels(it, 0, w, 0, 0, w, b.height) }
    fun bright(c: Int, least: Int) = android.graphics.Color.red(c) > least && android.graphics.Color.alpha(c) > 200
    val seen = points(b); val whole = points(if (room == 1f) square else android.graphics.Bitmap.createBitmap(w, b.height, android.graphics.Bitmap.Config.ARGB_8888).also { android.graphics.Canvas(it).apply { scale(room, room, w / 2f, b.height / 2f); drawBitmap(square, 0f, 0f, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) } })
    // Made smaller in another way, the edge of a letter can lie a point further.
    return (from until whole.size).count { i -> bright(whole[i], 200) && if (room == 1f) !bright(seen[i], 200) else listOf(0, 1, -1, w, -w).none { bright(seen.getOrElse(i + it) { 0 }, 150) } }
}

/** Android gives everybody who asks for an icon a copy of their own; Robolectric gives all the same one, which two threads may then draw at once. */
internal class Own(make: () -> android.graphics.drawable.Drawable) : android.graphics.drawable.Drawable() {
    private val mine = ThreadLocal.withInitial(make)
    override fun setBounds(l: Int, t: Int, r: Int, b: Int) = mine.get()!!.setBounds(l, t, r, b)
    override fun draw(c: android.graphics.Canvas) = mine.get()!!.draw(c)
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: android.graphics.ColorFilter?) {}
    @Deprecated("") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}
