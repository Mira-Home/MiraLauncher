package app.miralauncher

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.app
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.press
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.TestPhone.texts
import app.miralauncher.icons.ContentFill
import app.miralauncher.icons.Frame
import app.miralauncher.icons.IconPack
import app.miralauncher.model.P
import app.miralauncher.settings.SettingsScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File

/** Icons that go on past their edges. All pictures here are drawn by the tests. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ContentFillTest {
    private val n = 144
    private val orange = 0xFFF08020.toInt(); private val black = 0xFF101014.toInt(); private val blue = 0xFF2050C0.toInt(); private val red = 0xFFD02828.toInt(); private val sky = 0xFF41BFFF.toInt()

    /** Android gives everybody who asks for an icon a copy of their own; Robolectric gives all the same one, which two threads may then draw at once. */
    private class Own(make: () -> android.graphics.drawable.Drawable) : android.graphics.drawable.Drawable() {
        private val mine = ThreadLocal.withInitial(make)
        override fun setBounds(l: Int, t: Int, r: Int, b: Int) = mine.get()!!.setBounds(l, t, r, b)
        override fun draw(c: Canvas) = mine.get()!!.draw(c)
        override fun setAlpha(a: Int) {}
        override fun setColorFilter(f: android.graphics.ColorFilter?) {}
        @Deprecated("") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }

    private fun Bitmap.px() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
    private fun near(a: Int, b: Int, by: Int = 30) = listOf(Color::red, Color::green, Color::blue).all { f -> kotlin.math.abs(f(a) - f(b)) < by }
    /** A square with round corners of [round] pixels, of which a part is drawn on. */
    private fun icon(ground: Int, round: Float = 0f, more: (Canvas, Paint) -> Unit = { _, _ -> }): Bitmap = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also { b ->
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ground }; val c = Canvas(b)
        c.clipPath(android.graphics.Path().apply { addRoundRect(0f, 0f, n.toFloat(), n.toFloat(), round, round, android.graphics.Path.Direction.CW) }); c.drawColor(ground); more(c, p)
    }
    /** In a frame that is a square but for a margin of 8 pixels, with the icon at 80 %: it is from 21 to 123. */
    private fun fill(b: Bitmap, o: ContentFill.Options = ContentFill.Options(.8f), name: String? = null): IntArray {
        val hole = ContentFill.Hole(n, RectF(8f, 8f, 136f, 136f), FloatArray(n * n) { if (it % n in 8..135 && it / n in 8..135) 1f else 0f })
        return ContentFill.fill(b.px(), hole, o) { it.drawBitmap(b, null, RectF(0f, 0f, n.toFloat(), n.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG)) }.also { px ->
            System.getenv("PICTURES")?.let { d -> name?.let { File(d, "fill-$it.png").outputStream().use { s -> Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, s) } } }
        }
    }
    private operator fun IntArray.get(x: Int, y: Int) = this[y * n + x]

    @Test fun whatIsAtTheEdgeGoesOn() {
        // Orange above black, as in a picture with a bar at the bottom, and a line that crosses the edge at an angle.
        val px = fill(icon(orange, 26f) { c, p -> p.color = black; c.drawRect(0f, 100f, 144f, 144f, p); p.color = blue; p.strokeWidth = 22f; c.drawLine(72f, 60f, 144f, 24f, p) }, name = "lines")
        assertTrue("above", near(orange, px[60, 10])); assertTrue("beside", near(orange, px[10, 50])); assertTrue("the corner", near(orange, px[10, 10])); assertTrue("beside the bar", near(black, px[10, 112])); assertTrue("below", near(black, px[72, 132]))
        // Its middle meets the edge at y 41 and goes on upward with the same slope.
        assertTrue("the line goes on", near(blue, px[131, 33], 60)); assertFalse("in its own direction", near(blue, px[131, 48], 60))
        assertTrue("no gaps", (8..135).all { y -> (8..135).all { x -> Color.alpha(px[x, y]) == 255 } })
    }

    @Test fun anEvenBackgroundStaysEven() {
        val px = fill(icon(blue) { c, p -> p.color = Color.WHITE; c.drawCircle(72f, 72f, 40f, p) })
        for (y in 8..135) for (x in 8..135) if (x !in 24..120 || y !in 24..120) assertEquals("$x $y", blue, px[x, y])
        // A circle goes on too.
        val round = fill(icon(blue, 72f) { c, p -> p.color = Color.WHITE; c.drawCircle(72f, 72f, 40f, p) }, name = "round"); assertTrue(near(blue, round[10, 10])); assertTrue(near(blue, round[133, 133]))
    }

    @Test fun aBorderOfItsOwnFollowsTheFrame() {
        for (corner in listOf(0f, 26f)) {
            val b = icon(red, corner) { c, p -> p.color = blue; c.drawRoundRect(4f, 4f, 140f, 140f, 22f, 22f, p); p.color = Color.WHITE; c.drawCircle(72f, 72f, 30f, p) }
            val keep = fill(b, name = "border-${corner.toInt()}")
            for ((x, y) in listOf(10 to 72, 133 to 72, 72 to 10, 72 to 133, 10 to 10)) assertTrue("$corner: border at $x $y", near(red, keep[x, y], 50))
            assertTrue("$corner: no wider than it was", listOf(14 to 72, 72 to 14, 129 to 72, 72 to 129).all { (x, y) -> near(blue, keep[x, y], 50) })
            assertFalse("$corner: gone", fill(b, ContentFill.Options(.8f, border = "REMOVE")).let { px -> (8..135).any { near(red, px[it, 10], 50) || near(red, px[10, it], 50) } })
            assertTrue("$corner: wider", fill(b, ContentFill.Options(.8f, border = "CONTINUE")).let { px -> near(red, px[10, 72]) && near(red, px[18, 72]) })
        }
        // Something at one side only is no border.
        val half = fill(icon(blue) { c, p -> p.color = red; c.drawRect(0f, 0f, 144f, 5f, p); c.drawRect(0f, 0f, 5f, 144f, p) }); assertTrue(near(blue, half[133, 72])); assertTrue(near(blue, half[72, 133]))
    }

    @Test fun aSignKeepsItsShape() {
        val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888); Canvas(b).drawPath(android.graphics.Path().apply { moveTo(72f, 4f); lineTo(140f, 138f); lineTo(4f, 138f); close() }, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = red })
        assertFalse(ContentFill.hasGround(b.px(), n)); assertTrue(ContentFill.hasGround(icon(red).px(), n)); assertTrue(ContentFill.hasGround(icon(red, 72f).px(), n)); assertFalse("nothing at all", ContentFill.hasGround(IntArray(n * n), n))
        val pale = fill(b); assertTrue("a pale red", pale[10, 10].let { Color.red(it) > 240 && Color.green(it) in 200..235 }); assertTrue(near(red, pale[72, 90]))
        assertEquals("the user's colour", 0xFF123456.toInt(), fill(b, ContentFill.Options(paper = 0x00123456))[10, 10])
    }

    // ---- In the launcher ----------------------------------------------------------------------------------------------

    /** A pack with nothing but a frame. */
    private fun pack() = object : IconPack(app.packageName, app.resources) { override fun back(seed: Int): Drawable = GradientDrawable().apply { setColor(sky); cornerRadius = 40f; setStroke(4, 0xFF3E4444.toInt()); setSize(144, 144) } }
        .apply { parse(XmlPullParserFactory.newInstance().newPullParser().apply { setInput("<resources><iconback img1=\"x\"/><scale factor=\"0.7\"/></resources>".reader()) }) }
    private fun raw() = BitmapDrawable(app.resources, icon(orange) { c, p -> p.color = black; c.drawRect(0f, 100f, 144f, 144f, p); p.color = Color.WHITE; c.drawRect(2f, 40f, 12f, 60f, p) })

    @Test fun iconsAreThereAtOnceAndContinuedLater() {
        TestPhone.install("t.a" to "Aa"); val e = app.apps[TestPhone.key("t.a")]!!; val p = pack(); val dir = File(app.cacheDir, "fill")
        fun now() = app.icons.framed(p, raw(), e).px()
        app.prefs[P.iconFrames] = "FILL"; val enlarged = now()
        app.prefs[P.iconFrames] = "CONTINUE"; assertTrue("until then, as it would be without", now().contentEquals(enlarged))
        fun wait(files: Int) { val end = System.currentTimeMillis() + 20_000; while (dir.list().orEmpty().count { !it.endsWith(".new") } < files) { assertTrue("in time", System.currentTimeMillis() < end); Thread.sleep(20) }; settle() }
        wait(1); val first = now(); assertFalse(first.contentEquals(enlarged)); assertTrue("nothing of the pack's colour", first.none { near(sky, it) && Color.alpha(it) == 255 })
        assertEquals("not worked out again", 1, dir.list()!!.size)
        app.prefs[P.fillSize] = 78; now(); wait(2); assertFalse("another size", now().contentEquals(first))
        app.prefs[P.fillNot] = setOf(e.key); assertTrue("not for this app", now().contentEquals(enlarged)); assertEquals(2, dir.list()!!.size)
    }

    @Test fun thePageShowsWhatItDoes() {
        TestPhone.install("t.a" to "Aa", "t.b" to "Bb"); app.prefs[P.iconFrames] = "CONTINUE"
        val c = Robolectric.buildActivity(SettingsScreen::class.java, Intent().putExtra(SettingsScreen.EXTRA_PAGE, "fill")).setup(); val a = c.get(); settle()
        assertTrue("${a.texts()}", a.texts().any { it.startsWith("Experimental") })
        assertTrue("no older icons", a.texts().any { it == a.getString(R.string.fill_no_legacy) } || run { Thread.sleep(500); settle(); a.getString(R.string.fill_no_legacy) in a.texts() })
        val end = System.currentTimeMillis() + 20_000; while (a.shown().filterIsInstance<app.miralauncher.ui.IconView>().count { it.icon != null && it.label == a.getString(R.string.example) } < 4) { assertTrue("examples instead", System.currentTimeMillis() < end); Thread.sleep(30); settle() }
        app.prefs[P.fillSize] = 80; app.prefs[P.fillGrain] = "NONE"
        a.window.decorView.all().filterIsInstance<androidx.recyclerview.widget.RecyclerView>().first().let { it.scrollToPosition(it.adapter!!.itemCount - 1) }; settle()
        a.press(R.string.reset_defaults); assertEquals(90, app.prefs[P.fillSize]); assertEquals("FULL", app.prefs[P.fillGrain]); c.close()
    }

    @Test fun oneAppCanBeLeftOut() {
        TestPhone.install("t.a" to "Aa", "t.b" to "Bb"); app.prefs[P.iconPack] = app.packageName; app.icons.refresh(); ReflectionHelpers.setField(app.icons, "pack", pack())
        val e = app.apps[TestPhone.key("t.a")]!!; assertFalse(app.icons.continues(e)); app.prefs[P.iconFrames] = "CONTINUE"
        assertFalse("one in layers fills a frame by itself", app.icons.continues(e))
        for (x in app.apps.all) { x.info.activityInfo.icon = 77; org.robolectric.Shadows.shadowOf(app.packageManager).addDrawableResolution(x.component.packageName, 77, raw()) }
        assertTrue(app.icons.continues(e))
        val c = Robolectric.buildActivity(SettingsScreen::class.java, Intent().putExtra(SettingsScreen.EXTRA_PAGE, "fill")).setup(); val a = c.get()
        val end = System.currentTimeMillis() + 20_000; while (a.texts().none { it.startsWith("About") }) { assertTrue("in time: ${a.texts()}", System.currentTimeMillis() < end); Thread.sleep(50); settle() }
        a.picture("fill-page"); c.close()
        TestPhone.launcher { l ->
            ReflectionHelpers.setField(app.icons, "pack", pack())
            fun edit() { l.openDrawer(); settle(); l.shown().filterIsInstance<app.miralauncher.ui.IconView>().first { it.label == "Aa" }.performLongClick(); settle(); l.press(R.string.edit) }
            val dialog = { org.robolectric.shadows.ShadowDialog.getLatestDialog() }
            edit(); val s = dialog().window!!.decorView.all().filterIsInstance<android.widget.CompoundButton>().single { it.isShown }; assertTrue(s.isChecked)
            fun seen() = ((dialog().window!!.decorView.findViewById<android.view.ViewGroup>(R.id.edit_icon).getChildAt(0) as android.widget.ImageView).drawable as BitmapDrawable).bitmap.px()
            s.performClick(); settle(); val without = seen(); s.performClick(); settle()
            val soon = System.currentTimeMillis() + 20_000; while (seen().contentEquals(without)) { assertTrue("the window shows what the switch does", System.currentTimeMillis() < soon); Thread.sleep(20); settle() }
            s.performClick(); settle(); assertTrue(seen().contentEquals(without))
            (dialog() as android.app.AlertDialog).getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick(); settle(); assertEquals(setOf(e.key), app.prefs[P.fillNot])
        }
    }

    @Test fun thePreviewFollowsEverySetting() {
        TestPhone.install("t.a" to "Aa", "t.b" to "Bb"); app.prefs[P.iconPack] = app.packageName; app.prefs[P.iconFrames] = "CONTINUE"; app.icons.refresh(); ReflectionHelpers.setField(app.icons, "pack", pack())
        val old = BitmapDrawable(app.resources, icon(blue) { c, p -> p.color = red; c.drawRect(0f, 0f, 144f, 5f, p); c.drawRect(0f, 139f, 144f, 144f, p); c.drawRect(0f, 0f, 5f, 144f, p); c.drawRect(139f, 0f, 144f, 144f, p); val r = java.util.Random(3); for (x in 8..135) for (y in 8..135) { p.color = Color.rgb(30 + r.nextInt(60), 80, 190); c.drawPoint(x.toFloat(), y.toFloat(), p) } })
        for (x in app.apps.all) { x.info.activityInfo.icon = 77; org.robolectric.Shadows.shadowOf(app.packageManager).addDrawableResolution(x.component.packageName, 77, old) }
        val c = Robolectric.buildActivity(SettingsScreen::class.java, Intent().putExtra(SettingsScreen.EXTRA_PAGE, "fill")).setup(); val a = c.get(); val list = a.window.decorView.all().filterIsInstance<androidx.recyclerview.widget.RecyclerView>().first()
        fun now(): IntArray? = a.shown().filterIsInstance<app.miralauncher.ui.IconView>().firstOrNull { it.icon != null }?.icon?.px()
        fun wait(what: String, ok: (IntArray?) -> Boolean): IntArray { val end = System.currentTimeMillis() + 15_000; while (!ok(now())) { assertTrue("the preview never followed: $what", System.currentTimeMillis() < end); Thread.sleep(30); settle() }; return now()!! }
        var last = wait("first") { it != null }
        fun change(what: String, f: () -> Unit) { val b = last; f(); last = wait(what) { it != null && !it.contentEquals(b) } }
        change("size") { app.prefs[P.fillSize] = 76 }; change("border") { app.prefs[P.fillBorder] = "REMOVE" }; change("grain") { app.prefs[P.fillGrain] = "NONE" }
        // Changed further down the page, while the preview is out of sight.
        change("size, from below") { list.scrollToPosition(list.adapter!!.itemCount - 1); settle(); app.prefs[P.fillSize] = 98; settle(); repeat(3) { list.adapter!!.notifyItemChanged(0) }; list.scrollToPosition(0); settle() }
        c.close()
    }

    @Test fun lookAndFeelShowsIconsThePackDoesNotCover() {
        TestPhone.install(*(1..8).map { "t.a$it" to "App $it" }.toTypedArray()); app.prefs[P.iconPack] = app.packageName; app.icons.refresh(); ReflectionHelpers.setField(app.icons, "pack", pack())
        // Only the last one is of the old kind.
        app.apps.all.last().let { x -> x.info.activityInfo.icon = 77; org.robolectric.Shadows.shadowOf(app.packageManager).addDrawableResolution(x.component.packageName, 77, raw()) }; val old = app.apps.all.last().label
        val c = Robolectric.buildActivity(SettingsScreen::class.java, Intent().putExtra(SettingsScreen.EXTRA_PAGE, "icons")).setup(); val a = c.get()
        fun sample() = a.shown().filterIsInstance<app.miralauncher.ui.IconView>()
        fun wait(what: String, ok: () -> Boolean) { val end = System.currentTimeMillis() + 15_000; while (!ok()) { assertTrue("$what: ${sample().map { it.label }}", System.currentTimeMillis() < end); Thread.sleep(30); settle() } }
        wait("an older icon is shown") { sample().any { it.label == old } }; assertEquals(4, sample().size)
        val before = sample().first { it.label == old }.icon!!.px(); app.prefs[P.iconFrames] = "CONTINUE"
        wait("it follows") { !sample().first { it.label == old }.icon!!.px().contentEquals(before) }; c.close()
    }

    @Test fun iconsInLayersStandInForOlderOnes() {
        TestPhone.install("t.a" to "Aa", "t.b" to "Bb"); app.prefs[P.iconPack] = app.packageName; app.prefs[P.iconFrames] = "CONTINUE"; app.icons.refresh(); ReflectionHelpers.setField(app.icons, "pack", pack())
        for (x in app.apps.all) { x.info.activityInfo.icon = 78; org.robolectric.Shadows.shadowOf(app.packageManager).addDrawableResolution(x.component.packageName, 78, android.graphics.drawable.AdaptiveIconDrawable(Own { android.graphics.drawable.ColorDrawable(blue) }, Own { android.graphics.drawable.InsetDrawable(GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(red) }, 20) })) }
        val c = Robolectric.buildActivity(SettingsScreen::class.java, Intent().putExtra(SettingsScreen.EXTRA_PAGE, "fill")).setup(); val a = c.get()
        fun now() = a.shown().filterIsInstance<app.miralauncher.ui.IconView>().firstOrNull { it.icon != null }?.icon?.px()
        fun wait(what: String, ok: () -> Boolean) { val end = System.currentTimeMillis() + 15_000; while (!ok()) { assertTrue(what, System.currentTimeMillis() < end); Thread.sleep(30); settle() } }
        wait("something is shown") { now() != null }; val first = now()!!; app.prefs[P.fillSize] = 75; wait("it follows") { now()?.contentEquals(first) == false }; wait("and says why") { a.getString(R.string.fill_no_icons) in a.texts() }; c.close()
    }

    @Test fun aPackWithoutFramesUsesTheIconShape() {
        TestPhone.install("t.a" to "Aa"); val e = app.apps[TestPhone.key("t.a")]!!; app.prefs[P.iconShape] = "CIRCLE"; val none = IconPack(app.packageName, app.resources); val px = { app.icons.framed(none, raw(), e).px() }
        app.prefs[P.iconFrames] = "CONTINUE"; px(); val dir = File(app.cacheDir, "fill")
        fun wait(files: Int) { val end = System.currentTimeMillis() + 20_000; while (dir.list().orEmpty().count { !it.endsWith(".new") } < files) { assertTrue("in time", System.currentTimeMillis() < end); Thread.sleep(20) }; settle() }
        wait(1); val large = px(); app.prefs[P.fillSize] = 75; px(); wait(2); assertFalse("follows the size", px().contentEquals(large))
        val n = kotlin.math.sqrt(large.size.toFloat()).toInt(); assertEquals("a circle has no corners", 0, Color.alpha(large[n / 12 * n + n / 12])); assertTrue("filled to its edge", near(orange, large[n / 2 + n * (n / 14)]))
    }

    /** A slider has many steps, and each is another shape. What was asked for on the way would fill the memory, and nobody would ever see it. */
    @org.robolectric.annotation.Config(qualifiers = "+560dpi") @Test fun onlyTheShapeThatIsLeftInTheEndIsWorkedOut() {
        val names = ('a'..'t').map { "t.$it" }; TestPhone.install(*names.map { it to it }.toTypedArray()); val all = names.map { app.apps[TestPhone.key(it)]!! }; val dir = File(app.cacheDir, "fill"); val dice = java.util.Random(1)
        // Every app has a picture of its own, and a busy one takes longer.
        val old = all.map { BitmapDrawable(app.resources, icon(orange) { c, p -> repeat(60) { p.color = dice.nextInt() or (255 shl 24); c.drawCircle(dice.nextInt(n).toFloat(), dice.nextInt(n).toFloat(), 4f + dice.nextInt(16), p) } }) }
        app.prefs[P.iconShape] = "TEARDROP"; app.prefs[P.iconFrames] = "CONTINUE"; val dial = P.iconDials.getValue("TEARDROP"); val steps = (10..50 step 2).toList()
        fun now() = all.mapIndexed { i, e -> app.icons.framed(null, old[i], e).px() }
        fun used() = Runtime.getRuntime().run { repeat(3) { gc(); Thread.sleep(50) }; totalMemory() - freeMemory() shr 20 }
        app.prefs[P.iconFrames] = "FILL"; app.prefs[dial] = steps.last(); val enlarged = now(); app.prefs[P.iconFrames] = "CONTINUE"
        val before = used(); for (x in steps) { app.prefs[dial] = x; now() }; val more = used() - before; assertTrue("$more MB", more < 40)
        val end = System.currentTimeMillis() + 120_000; while (now().zip(enlarged).any { (a, b) -> a.contentEquals(b) }) { assertTrue("in time", System.currentTimeMillis() < end); Thread.sleep(50) }
        val made = dir.list()!!.size; assertTrue("$made of ${steps.size * all.size}", made < steps.size * all.size / 2)
    }

    /** The icon shape is all there is without a pack. Those in layers have it already. */
    @Test fun olderIconsNeedNoPackForThat() {
        TestPhone.install("t.a" to "Aa"); val e = app.apps[TestPhone.key("t.a")]!!; app.prefs[P.iconShape] = "CIRCLE"; val dir = File(app.cacheDir, "fill")
        val old = raw(); fun now() = app.icons.framed(null, old, e).px()
        val layers = { android.graphics.drawable.AdaptiveIconDrawable(android.graphics.drawable.ColorDrawable(blue), GradientDrawable().apply { setColor(orange) }) }; fun modern() = app.icons.framed(null, layers(), e).px()
        app.prefs[P.iconFrames] = "FILL"; val enlarged = now(); val as0 = modern(); val n = kotlin.math.sqrt(enlarged.size.toFloat()).toInt(); fun IntArray.at(x: Double, y: Double) = this[(x * n).toInt() + n * (y * n).toInt()]
        app.prefs[P.iconFrames] = "MATCH"; val match = now(); assertEquals("a circle", 0, Color.alpha(match.at(.1, .1))); assertEquals("filled to its edge", 255, Color.alpha(match.at(.5, .08)))
        assertFalse("smaller than one that fills it", match.contentEquals(enlarged)); assertTrue("all of it is there: the ground at its lower corners", listOf(.25, .75).all { near(black, match.at(it, .8)) }); assertTrue(modern().contentEquals(as0))
        app.prefs[P.iconFrames] = "CONTINUE"; assertTrue("until then, as it would be without", now().contentEquals(enlarged)); assertTrue(modern().contentEquals(as0))
        val end = System.currentTimeMillis() + 20_000; while (dir.list().orEmpty().none { !it.endsWith(".new") }) { assertTrue("in time", System.currentTimeMillis() < end); Thread.sleep(20) }; settle()
        val more = now(); assertFalse(more.contentEquals(enlarged)); assertFalse(more.contentEquals(match)); assertEquals(0, Color.alpha(more.at(.1, .1))); assertEquals(255, Color.alpha(more.at(.5, .08)))
        app.prefs[P.maskUnthemed] = false; assertTrue("that is about packs", now().contentEquals(more))
        app.prefs[P.reshapeLegacy] = false; assertEquals("nothing is to be reshaped", 255, Color.alpha(now().at(.12, .12))); assertFalse(app.icons.continues(e))
    }

    @Test fun aWiderBorderIsABorderToo() {
        val n = 192; val b = android.graphics.Bitmap.createBitmap(n, n, android.graphics.Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b); val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        c.drawColor(red); p.color = blue; c.drawRoundRect(8f, 8f, 184f, 184f, 26f, 26f, p); p.color = orange; c.drawCircle(96f, 96f, 40f, p); val px = IntArray(n * n).also { b.getPixels(it, 0, n, 0, 0, n, n) }
        val cover = FloatArray(n * n) { if (kotlin.math.hypot(it % n - 95.5f, it / n - 95.5f) < 90) 1f else 0f }; val hole = ContentFill.Hole(n, android.graphics.RectF(6f, 6f, 186f, 186f), cover)
        fun reds(border: String) = ContentFill.fill(px, hole, ContentFill.Options(border = border)) { it.drawBitmap(b, 0f, 0f, null) }.let { r -> r.indices.count { cover[it] == 1f && near(red, r[it]) } }
        val kept = reds("KEEP"); assertTrue("along the frame: $kept", kept > 1500); assertTrue("removed: ${reds("REMOVE")}", reds("REMOVE") < kept / 20)
    }
}
