package app.miralauncher

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.HardwareRenderer
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.media.ImageReader
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.launcher
import app.miralauncher.TestPhone.once
import app.miralauncher.TestPhone.settle
import app.miralauncher.backup.Choice
import app.miralauncher.backup.MiraBackup
import app.miralauncher.backup.ThemeFile
import app.miralauncher.backup.Themes
import app.miralauncher.backup.Wallpapers
import app.miralauncher.icons.Cast
import app.miralauncher.icons.IconStyle
import app.miralauncher.model.Box
import app.miralauncher.model.Launchable
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.P
import app.miralauncher.model.Store
import app.miralauncher.settings.ImportActivity
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.settings.widgetTile
import app.miralauncher.ui.Dress
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.Look
import app.miralauncher.ui.PopupMenu
import app.miralauncher.ui.dp

/** Widgets of other apps that go with the theme. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-xxhdpi")
class DressTest {
    private val app = ApplicationProvider.getApplicationContext<App>()
    private val c: Context = app
    private fun Bitmap.save(name: String) { System.getenv("PICTURES")?.let { File(it, "$name.png").outputStream().use { o -> compress(Bitmap.CompressFormat.PNG, 100, o) } } }

    // ---- What apps make ---------------------------------------------------------------------------------------------

    private fun say(name: String, color: Int, size: Float = 14f) = TextView(c).apply { text = name; tag = name; textSize = size; setTextColor(color); maxLines = 1 }
    private fun wall(color: Int, round: Int = 20) = GradientDrawable().apply { setColor(color); cornerRadius = c.dp(round).toFloat() }
    private fun column(vararg v: View) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(c.dp(14), c.dp(10), c.dp(14), c.dp(10)); gravity = Gravity.CENTER_VERTICAL; v.forEach { addView(it, LinearLayout.LayoutParams(-1, -2).apply { topMargin = c.dp(3) }) } }
    private fun row(vararg v: View) = LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL; v.forEach { addView(it, if (it is TextView || it is ViewGroup) LinearLayout.LayoutParams(0, -2, 1f) else LinearLayout.LayoutParams(c.dp(30), c.dp(30)).apply { marginEnd = c.dp(8) }) } }
    private fun sign(color: Int, name: String = "sign") = ImageView(c).apply { tag = name; setImageResource(R.drawable.ic_bell); setPadding(c.dp(3), c.dp(3), c.dp(3), c.dp(3)); setColorFilter(color) }
    /** Something with many colours, as a photo has. */
    private fun photo(w: Int = 90, h: Int = 90) = BitmapDrawable(c.resources, createBitmap(w, h).also { b -> val k = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFFF7B267.toInt(), 0xFF5B2A86.toInt(), Shader.TileMode.CLAMP); k.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p); p.shader = null
        p.color = 0xFFFFE8A3.toInt(); k.drawCircle(w * .62f, h * .4f, h * .16f, p); p.color = 0xFF1B1030.toInt(); for (i in 0..5) k.drawRect(w * i / 6f, h * (.6f + .07f * (i * 5 % 4)), w * (i + .8f) / 6f, h.toFloat(), p) })

    private fun calendar() = column(
        say("Sunday 27", 0xFF1D1B20.toInt(), 20f), say("Two events", 0xFF79747E.toInt()),
        column(say("Lunch", 0xFF041E49.toInt())).apply { background = wall(0xFFC2D7FB.toInt(), 8); tag = "chip" }, column(say("Call", 0xFF1D1B20.toInt())).apply { background = wall(0xFFE2DDE6.toInt(), 8); tag = "card" },
    ).apply { id = android.R.id.background; background = wall(0xFFF7F2FA.toInt()) }
    /** As older apps do it: the background is a picture that lies under everything. */
    private fun weather() = FrameLayout(c).apply {
        addView(ImageView(c).apply { tag = "sky"; scaleType = ImageView.ScaleType.FIT_XY; setImageDrawable(GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFF2F80ED.toInt(), 0xFF56CCF2.toInt())).apply { cornerRadius = c.dp(12).toFloat(); setSize(400, 300) }) }, FrameLayout.LayoutParams(-1, -1))
        addView(column(row(ImageView(c).apply { tag = "photo"; setImageDrawable(photo()) }, say("-888°", Color.WHITE, 26f)), say("Partly cloudy", 0xD0FFFFFF.toInt())), FrameLayout.LayoutParams(-1, -1))
    }
    private fun music() = column(
        row(ImageView(c).apply { tag = "photo"; setImageDrawable(photo()) }, column(say("A long song", Color.WHITE), say("Somebody", 0xFFB0B0B8.toInt(), 12f))),
        row(sign(Color.WHITE, "back"), ImageView(c).apply { tag = "play"; background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF1ED760.toInt()) }; setImageResource(R.drawable.ic_play); setColorFilter(Color.BLACK) }, sign(Color.WHITE, "next"), column(ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal).apply { tag = "bar"; progress = 40 })),
    ).apply { background = wall(0xFF1C1B1F.toInt(), 16) }
    private fun clock() = column(say("10:09", Color.WHITE, 40f))
    private fun frame() = FrameLayout(c).apply { background = photo(300, 160); addView(say("Last summer", Color.WHITE)) }

    private fun <T : View> View.named(name: String): T { @Suppress("UNCHECKED_CAST") return (all().first { it.tag == name } as T) }
    private fun host(v: View, w: Int = 220, h: Int = 170) = FrameLayout(c).apply { addView(v, FrameLayout.LayoutParams(-1, -1)); lay(this, w, h) }
    private fun lay(v: View, w: Int = 220, h: Int = 170) { v.measure(View.MeasureSpec.makeMeasureSpec(c.dp(w), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(c.dp(h), View.MeasureSpec.EXACTLY)); v.layout(0, 0, c.dp(w), c.dp(h)) }
    private fun use(id: String) { app.prefs[P.onboarded] = true; val t = Themes(app); t.use(Choice(t.ready().first { it.id == "mira.$id" })) }
    private fun dress(style: String = Dress.THEME, bent: Boolean = false) = Dress.of(c, Look(c, app.prefs), style, if (bent) { _ -> { _, _, _, _, _ -> false } } else null)!!
    private fun reads(ink: Int, on: Int) = ColorUtils.calculateContrast(ColorUtils.compositeColors(ink, on or Color.BLACK), on or Color.BLACK)

    /** As small as it likes, in the middle of the room that it was given. */
    private fun small(v: View, high: Int = 60) = FrameLayout(c).apply { addView(v, FrameLayout.LayoutParams(-1, c.dp(high), android.view.Gravity.CENTER).apply { setMargins(c.dp(12), 0, c.dp(12), 0) }) }
    private fun messages() = column(
        column(say("Messages", Color.WHITE)).apply { tag = "head"; background = ColorDrawable(0xFF689F38.toInt()) },
        column(say("See you soon", 0xFF202020.toInt()), say("10:09", 0xFF757575.toInt(), 12f)).apply { tag = "body"; background = ColorDrawable(Color.WHITE) },
    )
    private fun searching() = small(column(column(say("", Color.BLACK)).apply { tag = "field"; background = object : android.graphics.drawable.ShapeDrawable() {
        override fun draw(on: Canvas) { val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG); p.color = 0xFFF0F0F0.toInt(); on.drawRect(bounds, p); p.color = 0xFF909090.toInt(); p.textSize = bounds.height() * .8f; p.typeface = android.graphics.Typeface.DEFAULT_BOLD; on.drawText("Logo", bounds.width() * .2f, bounds.height() * .8f, p) }
    } }).apply { tag = "pill"; background = wall(Color.WHITE, 8) })
    private class Hands(c: android.content.Context) : View(c) { override fun onDraw(on: Canvas) { val p = android.graphics.Paint().apply { color = Color.WHITE; style = android.graphics.Paint.Style.STROKE; strokeWidth = width / 20f }; on.drawCircle(width / 2f, height / 2f, height * .4f, p); on.drawLine(width / 2f, height / 2f, width / 2f, height * .2f, p) } }

    // ---- One by one -------------------------------------------------------------------------------------------------

    /** The background of a widget need not fill the room that it has on the home screen. */
    @Test fun aSmallWidgetHasItsBackgroundReplacedToo() {
        use("mira"); val card = column(say("One line", 0xFF202020.toInt())).apply { tag = "card"; background = wall(Color.WHITE, 8) }; val v = small(card); val h = host(v); val was = card.background; val d = dress(); assertTrue(d.over(h)); d.over(h)
        assertNotSame(was, card.background); assertNull("nothing around it", v.background); assertNull(h.background); assertTrue(reads(card.all().filterIsInstance<TextView>().first().currentTextColor, d.ground) >= 4.5)
        // The same as a picture under the rest.
        val under = ImageView(c).apply { scaleType = ImageView.ScaleType.FIT_XY; setImageDrawable(wall(Color.WHITE, 8)) }; val w = small(FrameLayout(c).apply { addView(under, FrameLayout.LayoutParams(-1, -1)); addView(say("One line", 0xFF202020.toInt())) }); val o = host(w); assertTrue(d.over(o)); assertEquals(0, under.imageAlpha)
        assertTrue(reads(w.all().filterIsInstance<TextView>().first().currentTextColor, d.ground) >= 4.5)
    }

    /** A line in the calendar's violet could hardly be read on glass. */
    @Test fun smallWordsStandOutMoreThanLargeOnes() {
        for (theme in listOf("glass", "aurora", "mira", "chalk", "retro")) for (style in listOf(Dress.THEME, Dress.GLASS)) for (own in listOf(0xFF6A4C93, 0xFF44546F, 0xFFB3261E, 0xFF757575)) {
            use(theme); val d = dress(style); val v = column(say("Small", own.toInt(), 14f), say("Large", own.toInt(), 40f)).apply { background = wall(Color.WHITE, 8) }; val h = host(v); d.over(h)
            val (small, large) = v.all().filterIsInstance<TextView>().toList(); val say = "$theme, $style, ${java.lang.Long.toHexString(own)}"
            val end = maxOf(reads(Color.WHITE, d.ground), reads(Color.BLACK, d.ground))
            assertTrue("$say small ${reads(small.currentTextColor, d.ground)} of $end", reads(small.currentTextColor, d.ground) >= minOf(5.0, end) - .01)
            assertTrue("$say large ${reads(large.currentTextColor, d.ground)}", reads(large.currentTextColor, d.ground) >= 3.3)
        }
    }

    @Test fun eachPartHasABackgroundOfItsOwn() {
        for (theme in listOf("mira", "chalk", "glass", "neon")) for (style in listOf(Dress.THEME, Dress.GLASS)) for (picture in listOf(false, true)) {
            use(theme); val d = dress(style); val v = messages(); val body = v.named<ViewGroup>("body"); val plate = ImageView(c).apply { scaleType = ImageView.ScaleType.FIT_XY; setImageDrawable(ColorDrawable(Color.WHITE)) }
            if (picture) { body.background = null; v.removeView(body); v.addView(FrameLayout(c).apply { addView(plate, FrameLayout.LayoutParams(-1, -1)); addView(body, FrameLayout.LayoutParams(-1, -1)) }) }
            for (i in 0 until v.childCount) v.getChildAt(i).layoutParams = LinearLayout.LayoutParams(-1, c.dp(45))
            val h = host(v, 220, 90); assertFalse("only the wallpaper is behind all of it", d.over(h)); d.over(h); val say = "$theme, $style, as a picture $picture"
            assertEquals(say, Color.WHITE, v.named<ViewGroup>("head").all().filterIsInstance<TextView>().first().currentTextColor); assertNull(say, v.named<View>("head").backgroundTintList)
            val (first, second) = body.all().filterIsInstance<TextView>().toList(); assertTrue("$say: ${Integer.toHexString(first.currentTextColor)} on ${Integer.toHexString(d.ground)}", reads(first.currentTextColor, d.ground) >= 4.5); assertTrue(say, reads(second.currentTextColor, d.ground) >= 3)
            if (theme in listOf("mira", "chalk", "glass") && !picture) { val b = createBitmap(h.width, h.height); h.draw(Canvas(b)); b.save("dress-parts-$theme-${style.lowercase()}") }
            val changed = if (picture) plate.imageTintList != null || plate.imageAlpha == 0 else body.backgroundTintList != null || body.background !is ColorDrawable; assertTrue(say, changed)
        }
    }

    /** The empty cover of a music app: a grey disc on a slightly different grey. */
    @Test fun aFaintDrawingStays() {
        fun cover(disc: Int = 0xFF3F3F3F.toInt()) = ImageView(c).apply {
            tag = "cover"; scaleType = ImageView.ScaleType.FIT_XY; layoutParams = LinearLayout.LayoutParams(c.dp(60), c.dp(60))
            setImageBitmap(createBitmap(180, 180).also { b -> Canvas(b).run { drawColor(0xFF4F4F4F.toInt()); val p = Paint(Paint.ANTI_ALIAS_FLAG); p.color = disc; drawCircle(90f, 90f, 48f, p); p.color = 0xFF4F4F4F.toInt(); drawCircle(90f, 90f, 22f, p) } })
        }
        for (id in listOf("glass", "chalk")) {
            use(id); val v = host(row(cover(), column(say("Nothing plays", Color.WHITE)).apply { background = wall(0xFF282828.toInt(), 0) })); val i = v.named<ImageView>("cover"); val was = i.seen()
            dress(if (id == "glass") Dress.GLASS else Dress.THEME).over(v); assertTrue("$id: the disc is still there", i.seen().sameAs(was))
            // Nothing to be seen on it, or a background after all.
            val flat = host(row(cover(0xFF4F4F4F.toInt()), column(say("Nothing plays", Color.WHITE)).apply { background = wall(0xFF282828.toInt(), 0) })); val j = flat.named<ImageView>("cover"); val plain = j.seen()
            dress(if (id == "glass") Dress.GLASS else Dress.THEME).over(flat); assertFalse("$id: a plain square", j.seen().sameAs(plain))
            val under = host(row(FrameLayout(c).apply { addView(cover(), FrameLayout.LayoutParams(c.dp(120), c.dp(60))); addView(say("Song", Color.WHITE), FrameLayout.LayoutParams(-2, -2)) })); val k = under.named<ImageView>("cover"); val full = k.seen()
            dress(if (id == "glass") Dress.GLASS else Dress.THEME).over(under); assertFalse("$id: with a name on it", k.seen().sameAs(full))
        }
    }

    /** The word in the search widget of a browser is no text, but what stands there for as long as there is none. */
    @Test fun whatStandsInAnEmptyFieldIsReadable() {
        for ((id, style, on) in listOf(Triple("glass", Dress.GLASS, null), Triple("mira", Dress.THEME, Color.WHITE), Triple("aurora", Dress.THEME, Color.WHITE), Triple("chalk", Dress.THEME, 0xFF202124.toInt()))) {
            val under = on ?: Color.WHITE; use(id)
            val field = say("", Color.BLACK).apply { tag = "field"; hint = "Search"; setHintTextColor(if (under == Color.WHITE) 0xFF5F6368.toInt() else 0xFF9AA0A6.toInt()) }
            val v = host(row(field).apply { background = wall(under) }, 340, 60); val d = dress(style); assertTrue(id, d.over(v))
            assertTrue("$id: ${reads(field.currentHintTextColor, d.ground)}", reads(field.currentHintTextColor, d.ground) >= 4.5)
            val once = field.hintTextColors; d.over(v); assertSame("$id: only once", once, field.hintTextColors)
            // The app gives it another one.
            field.setHintTextColor(0xFF777777.toInt()); d.over(v); assertTrue("$id: again ${reads(field.currentHintTextColor, d.ground)}", reads(field.currentHintTextColor, d.ground) >= 4.5)
        }
    }

    @Test fun aLogoInABackgroundStays() {
        use("mira"); val v = searching(); val h = host(v); val d = dress(); val pill = v.named<View>("pill").background; assertTrue(d.over(h)); d.over(h)
        assertNotSame(pill, v.named<View>("pill").background); assertNull("or the logo would be gone", v.named<View>("field").backgroundTintList)
    }

    /** A white clock with hands on a light wallpaper. */
    @Test fun whatDrawsItselfIsAsReadableAsTheLabels() {
        use("chalk"); val v = Hands(c); val h = host(FrameLayout(c).apply { addView(v, FrameLayout.LayoutParams(-1, -1)) }, 100, 100); val d = dress(); assertFalse(d.over(h)); d.over(h)
        val b = createBitmap(h.width, h.height); h.draw(Canvas(b)); val seen = b.getPixel(h.width / 2, (h.height * .3f).toInt()); assertEquals(Look(c, app.prefs).desktop(c).color or Color.BLACK, seen)
    }

    @Test fun everyThemeCanDressWidgetsInEveryWay() {
        for (theme in Themes(app).ready().map { it.id.removePrefix("mira.") }) for (night in listOf(false, true)) { use(theme); app.prefs[P.nightMode] = if (night) "ALWAYS" else "OFF"
            for (style in Dress.all - Dress.OWN) for (make in listOf(::calendar, ::weather, ::music)) { val v = make(); val h = host(v); val d = dress(style); assertTrue(d.over(h)); h.draw(Canvas(createBitmap(h.width, h.height)))
                val on = d.ground; for (t in v.all().filterIsInstance<TextView>()) if (t.tag != "Lunch") assertTrue("$theme, $style, night $night: ${t.text} ${Integer.toHexString(t.currentTextColor)} on ${Integer.toHexString(on)}", reads(t.currentTextColor, on) >= 3.4) }
        }
    }

    @Test fun aLightWidgetGoesWithADarkThemeAndTheOtherWayRound() {
        for (theme in listOf("mira", "chalk", "forest", "neon", "ink", "retro", "blossom")) for ((name, make) in listOf("calendar" to ::calendar, "weather" to ::weather, "music" to ::music)) {
            use(theme); val v = make(); val h = host(v); val ground = Look(c, app.prefs).folder; assertTrue("$theme, $name", dress().over(h))
            for (t in v.all().filterIsInstance<TextView>()) if (t.tag != "Lunch") assertTrue("$theme, $name: ${t.text} ${Integer.toHexString(t.currentTextColor)} on ${Integer.toHexString(ground)}", reads(t.currentTextColor, ground) >= 3.4)
            h.draw(Canvas(createBitmap(h.width, h.height)))
        }
    }

    @Test fun whatMattersStaysTheSame() {
        use("mira"); val v = calendar(); val h = host(v); dress().over(h)
        val title = v.named<TextView>("Sunday 27").currentTextColor; val under = v.named<TextView>("Two events").currentTextColor; val ground = Look(c, app.prefs).folder
        assertTrue("one is still fainter than the other", reads(under, ground) < reads(title, ground) - 1); assertEquals(app.prefs[P.folderCell.labelColor], title)
        assertEquals("a coloured spot stays, and so does what is on it", 0xFF041E49.toInt(), v.named<TextView>("Lunch").currentTextColor); assertNull(v.named<View>("chip").backgroundTintList)
        assertNotNull("a grey one goes along", v.named<View>("card").backgroundTintList); assertTrue(reads(v.named<TextView>("Call").currentTextColor, ground) >= 4.5)

        val m = music(); use("chalk"); dress().over(host(m)); assertNull(m.named<ImageView>("photo").imageTintList); assertNull(m.named<ImageView>("photo").colorFilter)
        assertNull("a coloured button", m.named<View>("play").backgroundTintList)
        fun seen(i: ImageView) = createBitmap(i.width, i.height).also { b -> i.draw(Canvas(b)) }.let { b -> val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height); px.filter { Color.alpha(it) == 255 } }
        assertTrue("a white symbol is dark on a light ground", seen(m.named("back")).let { p -> p.isNotEmpty() && p.all { reads(it, Look(c, app.prefs).folder) > 4 } })
        val w = weather(); dress().over(host(w)); assertEquals("the sky is gone", 0, w.named<ImageView>("sky").imageAlpha); assertNotNull(w.named<View>("sky").background)
    }

    @Test fun aWidgetThatIsAPictureStaysOne() {
        use("mira"); val f = frame(); val was = f.background; assertFalse(dress().over(host(f))); assertSame(was, f.background); assertEquals(Color.WHITE, f.named<TextView>("Last summer").currentTextColor)
        assertSame(was, f.background)
    }

    @Test fun oneWithoutABackgroundGetsNone() {
        for (style in Dress.all - Dress.OWN) for (theme in listOf("chalk", "glass")) {
            use(theme); val v = clock(); val h = host(v); val d = dress(style); assertFalse(d.over(h)); assertTrue(h.all().all { it.background == null }); assertEquals("as the names of the icons", app.prefs[P.desktopCell.labelColor], v.named<TextView>("10:09").currentTextColor)
            // Once the app comes with one of its own, that is replaced, and gone again without it.
            h.removeAllViews(); val w = calendar(); val was = w.background; h.addView(w); lay(h); assertTrue(d.over(h)); assertNotSame(was, w.background); assertNull(h.background)
            w.background = null; assertFalse(d.over(h)); assertNull(w.background)
        }
    }

    /** What the weather is like, as many weather apps draw it: the sun, a cloud in front of it, the moon, or [kind] 3 for one that goes over from one colour into another. */
    private fun sky(kind: Int, side: Int = 90): Bitmap = createBitmap(side, side).also { b ->
        val on = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG); val w = side.toFloat(); val m = w / 2
        fun sun(y: Float, r: Float) = repeat(2) { on.save(); on.rotate(45f * it, m, y); on.drawRect(m - r, y - r, m + r, y + r, p); on.restore() }
        when (kind) {
            0 -> { p.color = 0xFFF3B54A.toInt(); sun(m, w * .3f) }
            1 -> { p.color = 0xFFF2A83E.toInt(); sun(w * .38f, w * .27f); p.color = 0xFFC9CBCF.toInt(); on.drawCircle(m, w * .58f, w * .2f, p); on.drawRoundRect(w * .1f, w * .6f, w * .9f, w * .92f, w * .16f, w * .16f, p); on.drawCircle(w * .7f, w * .66f, w * .2f, p) }
            2 -> { p.color = 0xFFC381E0.toInt(); on.drawPath(Path().apply { addCircle(m, m, w * .42f, Path.Direction.CW); op(Path().apply { addCircle(w * .72f, w * .3f, w * .36f, Path.Direction.CW) }, Path.Op.DIFFERENCE) }, p) }
            else -> { p.shader = android.graphics.LinearGradient(0f, 0f, 0f, w, 0xFFFFE070.toInt(), 0xFFE8682A.toInt(), android.graphics.Shader.TileMode.CLAMP); on.drawCircle(m, m, w * .4f, p) }
        }
    }
    private fun drawing(kind: Int, size: Int = 32) = ImageView(c).apply { tag = "sky$kind"; setImageBitmap(sky(kind)); layoutParams = LinearLayout.LayoutParams(c.dp(size), c.dp(size)) }
    /** The time, and the weather of today and the next days, right on the wallpaper. */
    private fun forecast(): View {
        fun words(x: String, s: Float, thin: Boolean = false) = say(x, Color.WHITE, s).apply { if (thin) typeface = android.graphics.Typeface.create("sans-serif-light", 0); includeFontPadding = false }
        fun group(o: Int, g: Int, vararg v: View) = LinearLayout(c).apply { orientation = o; gravity = g; v.forEach { addView(it, it.layoutParams as? LinearLayout.LayoutParams ?: LinearLayout.LayoutParams(-2, -2)) } }
        fun <T : View> T.sized(w: Int, h: Int = -2, weight: Float = 0f) = apply { layoutParams = LinearLayout.LayoutParams(w, h, weight) }
        val time = group(1, Gravity.START, group(0, Gravity.BOTTOM, words("10", 60f, true), words("43", 42f, true), words(" pm", 20f, true)), words("SUN, 27 DEC | LISBON", 14f))
        val now = group(1, Gravity.END, sign(Color.WHITE).sized(c.dp(20), c.dp(20)), words("Feels like: 18°", 14f), group(0, Gravity.CENTER, drawing(2, 34), words(" 21°", 32f, true)), words("Clear", 14f))
        val days = listOf("SUN" to 0, "MON" to 1, "TUE" to 3, "WED" to 0, "THU" to 1).map { (d, k) -> group(1, Gravity.CENTER_HORIZONTAL, words(d, 14f), drawing(k), words("28°/12°", 14f)).sized(0, weight = 1f) }
        return group(1, Gravity.CENTER, group(0, Gravity.CENTER_VERTICAL, time.sized(0, weight = 1f), now).sized(-1), group(0, Gravity.CENTER, *days.toTypedArray()).sized(-1)).apply { setPadding(c.dp(18), 0, c.dp(18), 0) }
    }
    /** What [v] draws, on nothing. */
    private fun ImageView.seen() = createBitmap(width, height).also { draw(Canvas(it)) }
    private fun Bitmap.chroma(): Double { val lab = DoubleArray(3); val px = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }.filter { Color.alpha(it) > 60 }; return px.sumOf { ColorUtils.colorToLAB(it or Color.BLACK, lab); kotlin.math.hypot(lab[1], lab[2]) } / px.size }

    @Test fun theWeatherIsMadeOfGlass() {
        use("glass"); fun dressed(style: String) = forecast().also { val h = host(it, 340, 300); assertFalse(dress(style).over(h)) }
        for ((style, own) in listOf(Dress.GLASS to false, Dress.GLASS_COLOR to true, Dress.THEME to false)) {
            val v = dressed(style); val all = v.all().filterIsInstance<ImageView>().toList(); val (sky, plain) = all.partition { "${it.tag}".startsWith("sky") }; assertEquals(6, sky.size)
            for (i in sky) { assertTrue("$style ${i.tag}", i.drawable is Dress.Piece); assertEquals("$style ${i.tag}: ${i.seen().chroma()}", own, i.seen().chroma() > 14) }
            assertTrue("a bell is too thin for that", plain.single().drawable !is Dress.Piece)
        }
        // A symbol on a surface of its own is a button, and has to be seen as well as before.
        for (style in listOf(Dress.GLASS, Dress.GLASS_COLOR)) { val m = music(); assertTrue(dress(style).over(host(m))); for (i in listOf("play", "photo", "back")) assertTrue("$style $i", m.named<ImageView>(i).drawable !is Dress.Piece) }
        dressed(Dress.GLASS).let { v -> val i = v.named<ImageView>("sky2"); val d = dress(Dress.GLASS); d.over(v.parent as ViewGroup); assertTrue(i.drawable is Dress.Piece); i.background = wall(0xFF1ED760.toInt()); d.over(v.parent as ViewGroup); assertTrue("it has one now", i.drawable is BitmapDrawable) }
        // So is a plain one that is as small as symbols are, unless it is one of several drawings that have a colour. A larger one is a cloud.
        fun pause(size: Int) = ImageView(c).apply { tag = "pause"; setImageBitmap(createBitmap(90, 90).also { b -> Canvas(b).run { val p = Paint().apply { color = Color.WHITE }; drawRect(15f, 15f, 40f, 75f, p); drawRect(50f, 15f, 75f, 75f, p) } }); layoutParams = LinearLayout.LayoutParams(c.dp(size), c.dp(size)) }
        fun glazed(vararg v: View): Boolean { val box = LinearLayout(c).apply { v.forEach(::addView) }; dress(Dress.GLASS).over(host(box)); return box.named<ImageView>("pause").drawable is Dress.Piece }
        assertFalse(glazed(pause(24))); assertTrue(glazed(pause(24), drawing(0, 26))); assertFalse(glazed(pause(24), drawing(0, 60))); assertTrue(glazed(pause(34)))
        // To go with the theme is to go with its icons.
        app.prefs[P.iconStyle] = "GLASS_COLOR"; assertTrue(dressed(Dress.THEME).named<ImageView>("sky2").seen().chroma() > 25)
        app.prefs[P.iconStyle] = "NORMAL"; assertTrue(dressed(Dress.THEME).named<ImageView>("sky2").drawable is BitmapDrawable)
    }

    @Test fun eachPartOfADrawingIsAPieceOfGlass() {
        val dp = 3.5f; fun cast(b: Bitmap, own: Boolean = true) = Cast.of(b, dp, own, false)
        fun at(b: Bitmap, x: Float, y: Float) = b.getPixel((x * b.width).toInt(), (y * b.height).toInt())
        val both = cast(sky(1, 120))!!.light; fun hue(x: Float, y: Float) = DoubleArray(3).also { ColorUtils.colorToLAB(at(both, x, y) or Color.BLACK, it) }
        assertTrue("the sun is yellow", hue(.5f, .22f)[2] > 40); assertTrue("the cloud is grey", kotlin.math.abs(hue(.4f, .78f)[2]) < 12)
        // Light runs along where the cloud is in front of the sun, and the clear cloud is brighter than what is behind it.
        val clear = cast(sky(1, 120), false)!!.light; fun much(x: Float, y: Float) = Color.alpha(at(clear, x, y))
        assertTrue(much(.4f, .78f) > much(.5f, .22f) + 25); assertTrue((34..44).maxOf { much(.5f, it / 100f) } > much(.5f, .22f) + 60)
        // One that goes over into another colour is one piece: no light in the middle of it.
        cast(sky(3, 120), false)!!.light.let { b -> val down = (30..70).map { Color.alpha(at(b, .5f, it / 100f)) }; assertTrue("$down", down.zipWithNext { x, y -> kotlin.math.abs(x - y) }.max() < 4) }
        assertNull("nothing there", cast(createBitmap(120, 120)))
        assertNull("a photo", cast(createBitmap(120, 120).also { b -> val r = java.util.Random(4); for (y in 0 until 120) for (x in 0 until 120) if (kotlin.math.hypot(x - 60f, y - 60f) < 55) b.setPixel(x, y, Color.rgb(r.nextInt(255), r.nextInt(255), r.nextInt(255))) }))
        assertSame("worked out once", cast(sky(0, 120)), cast(sky(0, 120)))
    }

    @Test fun drawingsOfGlassFollowTheApp() {
        use("glass"); val v = forecast(); val h = host(v, 340, 300); val d = dress(Dress.GLASS_COLOR); d.over(h); val i = v.named<ImageView>("sky2"); val moon = i.drawable
        d.over(h); assertSame("nothing to do", moon, i.drawable); assertEquals("it takes up as much room", 90, moon.intrinsicWidth)
        i.setImageBitmap(sky(0)); d.over(h); assertNotSame(moon, i.drawable); assertTrue(i.drawable is Dress.Piece)
        // What was a thin symbol before and had the colour of the words.
        i.setImageResource(R.drawable.ic_bell); d.over(h); assertTrue(i.drawable !is Dress.Piece); assertNotNull(i.imageTintList); i.setImageBitmap(sky(0)); d.over(h); assertTrue("in its own colour again", i.seen().chroma() > 25)
        // An app that has all the weather in one drawing.
        i.setImageDrawable(android.graphics.drawable.LevelListDrawable().apply { addLevel(0, 0, BitmapDrawable(c.resources, sky(0))); addLevel(1, 1, BitmapDrawable(c.resources, sky(2))) }); d.over(h); val before = i.seen(); i.setImageLevel(1); assertTrue(i.drawable is Dress.Piece); assertFalse(before.sameAs(i.seen()))
        i.imageAlpha = 0; assertTrue("nothing to be seen", i.seen().sameAs(createBitmap(i.width, i.height))); i.imageAlpha = 255
        // A plain symbol to tap stays one, and so does a photo.
        val round = createBitmap(90, 90).also { b -> Canvas(b).drawCircle(45f, 45f, 40f, Paint().apply { color = Color.WHITE }) }; i.setImageBitmap(round); i.setOnClickListener { }; d.over(h); assertTrue(i.drawable is BitmapDrawable)
        i.isClickable = false; i.setImageBitmap(round.copy(Bitmap.Config.ARGB_8888, true)); d.over(h); assertTrue("a grey cloud", i.drawable is Dress.Piece); i.setImageDrawable(photo()); d.over(h); assertTrue(i.drawable is BitmapDrawable)
    }

    @Test fun whatTheAppChangesLaterGoesAlong() {
        use("mira"); val v = calendar(); val h = host(v); val d = dress(); d.over(h); val panel = v.background; val t = v.named<TextView>("Sunday 27"); val ink = t.currentTextColor
        d.over(h); assertSame("nothing to do", panel, v.background); assertEquals(ink, t.currentTextColor)
        t.setTextColor(Color.BLACK); v.background = wall(Color.WHITE); d.over(h); assertNotSame(panel, v.background); assertFalse(Color.BLACK == t.currentTextColor)
        // Words with a colour of their own keep it if they can be read.
        t.text = SpannableString("Red and black").apply { setSpan(ForegroundColorSpan(0xFFFF6B6B.toInt()), 0, 3, 0); setSpan(ForegroundColorSpan(Color.BLACK), 8, 13, 0) }; d.over(h)
        val spans = (t.text as android.text.Spanned).let { s -> s.getSpans(0, s.length, ForegroundColorSpan::class.java).sortedBy(s::getSpanStart).map { it.foregroundColor } }
        assertEquals(0xFFFF6B6B.toInt(), spans[0]); assertTrue(reads(spans[1], Look(c, app.prefs).folder) >= 4.5); val said = t.text; d.over(h); assertSame(said, t.text)
        // Another symbol in the same place.
        val m = music(); val g = host(m); d.over(g); val i = m.named<ImageView>("back"); i.setImageDrawable(photo()); i.clearColorFilter(); d.over(g); assertTrue(i.imageTintList == null && i.colorFilter == null)
    }

    // ---- On the home screen -----------------------------------------------------------------------------------------

    private fun furnish(vararg made: Pair<Int, () -> View>): List<Item> = made.mapIndexed { i, (h, _) ->
        val info = AppWidgetProviderInfo().apply { provider = ComponentName("a.b", "a.b.W$i") }; shadowOf(AppWidgetManager.getInstance(app)).addBoundWidget(70 + i, info)
        Item(type = ItemType.WIDGET, provider = info.provider, widgetId = 70 + i, x = (i % 2) * 2f, y = made.take(i / 2 * 2).chunked(2).sumOf { it[0].first }.toFloat(), w = 2f, h = h.toFloat()).also(app.store::save)
    }
    private fun LauncherActivity.hosts() = root.all().filterIsInstance<AppWidgetHostView>()
    private fun fill(l: LauncherActivity, vararg made: Pair<Int, () -> View>) { l.hosts().forEach { h -> h.removeAllViews(); h.addView(made[h.appWidgetId - 70].second(), FrameLayout.LayoutParams(-1, -1)) }; settle() }
    private fun drawn(l: LauncherActivity, id: Int) = l.hosts().first { it.appWidgetId == id }.also { it.viewTreeObserver.dispatchOnPreDraw() }

    private fun chip(v: View, paper: Bitmap): Bitmap {
        val w = v.width; val h = v.height; val node = RenderNode("all").apply { setPosition(0, 0, w, h) }
        node.beginRecording(w, h).let { c -> c.drawBitmap(paper, null, android.graphics.Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG)); v.draw(c) }; node.endRecording()
        return ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 1).use { reader ->
            HardwareRenderer().run { setSurface(reader.surface); setContentRoot(node); createRenderRequest().setWaitForPresent(true).syncAndDraw(); destroy() }
            reader.acquireNextImage().use { i -> val p = i.planes[0]; val b = createBitmap(p.rowStride / p.pixelStride, h); b.copyPixelsFromBuffer(p.buffer); Bitmap.createBitmap(b, 0, 0, w, h) }
        }
    }

    @Test @Config(sdk = [36]) fun widgetsGoWithEveryTheme() {
        val made = arrayOf<Pair<Int, () -> View>>(2 to ::calendar, 2 to ::weather, 2 to ::music, 2 to ::clock, 1 to ::frame); furnish(*made)
        for (id in listOf("glass", "mira", "chalk", "neon", "retro", "forest")) for (own in if (id == "glass") listOf(true, false) else listOf(false)) {
            use(id); if (own) app.prefs[P.widgetStyle] = Dress.OWN
            launcher { l ->
                val paper = Wallpapers.paint(id.uppercase(), l.root.width, l.root.height); if (id == "glass") { l.wallpaperIs(android.app.WallpaperColors.fromBitmap(paper)); settle(); app.backdrop.stand(paper) }; fill(l, *made)
                l.hosts().first().viewTreeObserver.dispatchOnPreDraw(); var b = chip(l.root, paper); if (id == "glass") for (i in 0..60) { Thread.sleep(20); settle(); l.root.all().forEach(View::invalidate); b = chip(l.root, paper) }
                b.save(if (own) "dress-own" else "dress-$id"); app.backdrop.stand(null)
            }
        }
    }

    @Test @Config(sdk = [36]) fun glassWeatherOnTheWallpaper() {
        for ((id, style) in listOf("glass" to Dress.GLASS, "glass" to Dress.GLASS_COLOR, "retro" to Dress.GLASS, "retro" to Dress.GLASS_COLOR, "chalk" to Dress.GLASS)) {
            use(id); app.prefs[P.widgetStyle] = style; app.prefs[P.desktopCols] = 4; app.store.items.toList().forEach(app.store::delete); val (item) = furnish(3 to ::forecast); item.w = 4f; app.store.save(item)
            launcher { l ->
                val paper = Wallpapers.paint(id.uppercase(), l.root.width, l.root.height); l.wallpaperIs(android.app.WallpaperColors.fromBitmap(paper)); settle(); app.backdrop.stand(paper); fill(l, 3 to ::forecast); val h = l.hosts().first(); h.viewTreeObserver.dispatchOnPreDraw()
                var b = chip(l.root, paper); for (i in 0..12) { Thread.sleep(20); settle(); l.root.all().forEach(View::invalidate); b = chip(l.root, paper) }; b.save("forecast-$id-${style.lowercase()}")
                val moon = h.named<ImageView>("sky2"); assertTrue(moon.drawable is Dress.Piece); assertNull(h.background); val r = Rect(0, 0, moon.width, moon.height).also { l.root.offsetDescendantRectToMyCoords(moon, it) }
                val part = Bitmap.createBitmap(b, r.left, r.top, r.width(), r.height()); moon.visibility = View.INVISIBLE; val without = Bitmap.createBitmap(chip(l.root, paper), r.left, r.top, r.width(), r.height()); fun Bitmap.light(x: Int, y: Int) = ColorUtils.calculateLuminance(getPixel(x, y))
                val apart = (0 until r.height() step 3).flatMap { y -> (0 until r.width() step 3).map { x -> kotlin.math.abs(part.light(x, y) - without.light(x, y)) } }.sortedDescending().take(40).average(); assertTrue("$id $style: it can be seen, $apart", apart > .06); app.backdrop.stand(null)
            }
        }
    }

    /** A theme has the widgets go along unless it or the user says otherwise. */
    @Test fun themesDressWidgetsUnlessToldNotTo() {
        val p = app.prefs; val t = Themes(app); p[P.widgetRadius] = 9
        fun ready(id: String) = t.ready().first { it.id == "mira.$id" }
        assertEquals(Dress.OWN, p[P.widgetStyle]); assertTrue(t.dresses(ready("chalk").first))
        t.use(Choice(ready("chalk"))); assertEquals(Dress.THEME, p[P.widgetStyle]); t.use(Choice(ready("blueprint"))); assertEquals(Dress.THEME, p[P.widgetStyle]); assertEquals("square, as the rest", 4, p[P.widgetRadius])
        t.undo(); assertEquals(Dress.OWN, p[P.widgetStyle]); assertEquals(9, p[P.widgetRadius])
        t.use(Choice(ready("blueprint"), mine = listOf(P.widgetStyle))); assertEquals(Dress.OWN, p[P.widgetStyle]); assertEquals(9, p[P.widgetRadius]); assertTrue("known when the theme is updated", P.widgetStyle in t.again(ready("blueprint"), 0).mine)
        t.undo(); p[P.widgetStyle] = Dress.GLASS; t.use(Choice(ready("neon"), mine = listOf(P.widgetStyle))); assertEquals("what the user has chosen", Dress.GLASS, p[P.widgetStyle]); t.undo(); p[P.widgetStyle] = Dress.OWN
        // One that says no.
        fun read(w: String) = ThemeFile.read(app, """{"id":"x","name":"X","look":{"widgets":{"style":"$w"}}}""".toByteArray())
        assertFalse(t.dresses(read("own").first)); t.use(Choice(read("own"))); assertEquals(Dress.OWN, p[P.widgetStyle]); assertEquals(emptyList<String>(), read("glass").first.unknown); t.use(Choice(read("glass"))); assertEquals(Dress.GLASS, p[P.widgetStyle]); t.undo(); assertEquals(emptyList<String>(), read("glass-color").first.unknown); t.use(Choice(read("glass-color"))); assertEquals(Dress.GLASS_COLOR, p[P.widgetStyle]); t.undo()
        // The user's own look is kept as it is.
        t.keep(t.current("Mine", null)); assertFalse(t.dresses(t.named("Mine")!!.first))
    }

    @Test @Config(sdk = [28, 36]) fun theThemesPageAsksAboutWidgets() {
        val f = File(app.cacheDir, "x.miratheme").apply { writeText("""{"id":"x","name":"X","look":{"folders":{"color":"#102030"}}}""") }
        for (on in listOf(true, false)) androidx.test.core.app.ActivityScenario.launch<ImportActivity>(android.content.Intent(app, ImportActivity::class.java).setData(android.net.Uri.fromFile(f))).use { s -> s.once(R.id.theme_widgets) { a ->
            val box = a.findViewById<android.widget.CheckBox>(R.id.theme_widgets); assertTrue("on unless switched off", box.isChecked); box.isChecked = on
            a.window.decorView.all().first { (it as? TextView)?.text == a.getString(R.string.theme_apply) }.performClick(); settle(); assertEquals(if (on) Dress.THEME else Dress.OWN, app.prefs[P.widgetStyle])
        } }
    }

    @Test fun theSettingsShowEachLook() {
        use("chalk"); val opened = org.robolectric.Robolectric.buildActivity(SettingsScreen::class.java).setup(); val a = opened.get()
        val row = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; Dress.all.chunked(2).forEach { two -> addView(LinearLayout(a).apply { two.forEach { addView(widgetTile(a, it), LinearLayout.LayoutParams(a.dp(150), a.dp(110))) } }) } }; a.setContentView(row); settle()
        val seen = row.all().filterIsInstance<TextView>().filter { it.textSize > a.dp(16) }.map { it.currentTextColor }.toList(); assertEquals(4, seen.size); assertEquals(0xFF1D2433.toInt(), seen[0]); assertEquals("in the theme's ink", app.prefs[P.folderCell.labelColor], seen[1])
        val faint = row.all().filterIsInstance<TextView>().filter { it.textSize < a.dp(16) }.map { it.currentTextColor }.toList(); assertEquals("a grey is one even if it is a little blue", app.prefs[P.folderCell.labelColor] and 0xFFFFFF, faint[1] and 0xFFFFFF)
        val skies = row.all().filterIsInstance<ImageView>().toList(); assertEquals(listOf(false, false, true, true), skies.map { it.drawable is Dress.Piece }); assertTrue("one in its own colours, one clear", skies[3].seen().chroma() > skies[2].seen().chroma() + 10)
        createBitmap(row.width, a.dp(220)).also { row.draw(Canvas(it)) }.save("dress-tiles"); opened.close()
    }

    private val SORTED = ", sorted INTEGER NOT NULL DEFAULT 0"
    /** From before there was such a choice. */
    @Test fun anOlderHomeScreenIsKept() {
        val name = "older.db"; app.deleteDatabase(name); Store(app, name).run { save(Item(title = "A", x = 1f)); close() }; val f = app.getDatabasePath(name)
        android.database.sqlite.SQLiteDatabase.openDatabase(f.path, null, 0).use { d ->
            val made = d.rawQuery("SELECT sql FROM sqlite_master WHERE name = 'items'", null).use { c -> c.moveToFirst(); c.getString(0) }; val rest = d.rawQuery("SELECT * FROM items", null).use { c -> c.columnNames.filter { it != "look" && it != "sorted" } }.joinToString()
            assertTrue(made, ", look TEXT" in made); d.execSQL("ALTER TABLE items RENAME TO newer"); d.execSQL(made.replace(", look TEXT", "").also { assertTrue(it, SORTED in it) }.replace(SORTED, "")); d.execSQL("CREATE TABLE before AS SELECT id, title, type, ord, hideFromAll, apps, icon FROM groups"); d.execSQL("DROP TABLE groups"); d.execSQL("ALTER TABLE before RENAME TO groups"); d.execSQL("INSERT INTO items SELECT $rest FROM newer"); d.execSQL("DROP TABLE newer"); d.version = 3
        }
        Store(app, name).run { val i = items.single(); assertEquals("A", i.title); assertNull(i.look); i.look = Dress.GLASS; save(i); close() }; Store(app, name).run { assertEquals(Dress.GLASS, items.single().look); close() }
    }

    @Test @Config(sdk = [27, 36]) fun aWidgetsMenuHasItsLook() {
        furnish(2 to ::calendar); app.prefs[P.onboarded] = true
        launcher { l ->
            fill(l, 2 to ::calendar); val plain = drawn(l, 70); assertTrue("as its app made it", (plain.getChildAt(0).background as GradientDrawable).color!!.defaultColor == 0xFFF7F2FA.toInt())
            fun choose(name: Int) { l.beginPress(app.store.items.first { it.type == ItemType.WIDGET }, l.hosts().first(), false); settle(); fun tap(s: String) { l.root.all().filterIsInstance<TextView>().last { it.isShown && "${it.text}" == s && it.parentOfMenu() }.let { v -> generateSequence<View>(v) { it.parent as? View }.first { it.isClickable }.performClick() }; settle() }
                tap(app.str(R.string.menu_widget_style)); tap(if (name == R.string.widget_style_same) app.str(name, app.str(R.string.widget_style_own)) else app.str(name)) }
            choose(R.string.icon_style_liquid); assertEquals("GLASS", app.store.items.first { it.type == ItemType.WIDGET }.look); fill(l, 2 to ::calendar); assertNotSame("made anew", plain, drawn(l, 70)); assertTrue(drawn(l, 70).getChildAt(0).background is IconStyle.Panel)
            assertEquals("it lasts", "GLASS", Store(app).run { items.first { it.type == ItemType.WIDGET }.look.also { close() } })
            assertEquals("and is in a backup", "GLASS", MiraBackup.readAny(app, java.io.ByteArrayOutputStream().also { o -> MiraBackup.write(app.store.snapshot(app.prefs), o) }.toByteArray().inputStream()).snapshot.items.first { it.type == ItemType.WIDGET }.look)
            fun same() = app.str(R.string.widget_style_same, app.str(R.string.widget_style_own))
            assertEquals("Same as in settings (As the app made it)", same())
            choose(R.string.widget_style_same); assertNull(app.store.items.first { it.type == ItemType.WIDGET }.look); fill(l, 2 to ::calendar); assertTrue(drawn(l, 70).getChildAt(0).background is GradientDrawable)
        }
    }
    /** Only where the app says that they may be opened again. */
    @Test @Config(sdk = [27, 28, 36]) fun aWidgetsMenuHasItsSettings() {
        val (item) = furnish(2 to ::calendar); app.prefs[P.onboarded] = true; val info = AppWidgetManager.getInstance(app).getAppWidgetInfo(item.widgetId)!!
        launcher { l ->
            fill(l, 2 to ::calendar); fun has(): Boolean { l.closePopup(); l.beginPress(item, l.hosts().first(), false); settle(); val names = l.root.all().filterIsInstance<TextView>().filter { it.isShown && it.parentOfMenu() }.map { "${it.text}" }.toList(); assertTrue("$names", app.str(R.string.menu_widget_style) in names || app.prefs[P.desktopLock]); return app.str(R.string.settings) in names }
            assertFalse("it has none", has()); info.configure = ComponentName("a.b", "a.b.Settings"); assertFalse("only for when it is placed", has()); if (android.os.Build.VERSION.SDK_INT < 28) return@launcher
            info.widgetFeatures = AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE; assertTrue(has()); System.getenv("PICTURES")?.let { l.root.run { createBitmap(width, height).also { b -> draw(Canvas(b)) } }.save("widget-menu-settings") }; app.prefs[P.desktopLock] = true; assertFalse("nothing is to change", has())
        }
    }
    private fun View.parentOfMenu() = generateSequence(parent) { it.parent }.any { it is PopupMenu }
}
