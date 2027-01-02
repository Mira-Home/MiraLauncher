package app.miralauncher.icons

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import app.miralauncher.model.P
import app.miralauncher.model.Pref
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Icons that the user designs: what they are made of, one thing after the other, from the tile at the back to the light along its edge. */
object Studio {
    /** What all of them are made to, as the settings have it. Two that are equal look the same. */
    data class Design(
        val tile: String, val tileColor: Int, val tiles: List<Int>, val glass: Boolean, val dense: Int, val ink: String, val inkColor: Int, val lines: Boolean, val line: Int, val size: Int,
        val relief: String, val depth: Int, val edge: String, val edgeWidth: Int, val edgeColor: Int,
        val texture: String, val textureOn: String, val grain: Int, val strength: Int, val filter: String, val filterOn: String, val much: Int,
        /** The main colour of the wallpaper, where the symbol lies right on that. */ val behind: Int? = null, /** What its glass is like. */ val pane: Pane = Pane.USUAL, /** Null for all of it. */ val only: Part? = null,
    )
    /** What an icon is put together from. TEXTURE and FILTER are seen on a plain tile, as they are nothing by themselves. */
    enum class Part { TILE, TEXTURE, SYMBOL, EDGE, FILTER }
    fun design(get: (Pref<*>) -> Any): Design {
        fun s(p: Pref<String>) = get(p) as String
        fun i(p: Pref<Int>) = get(p) as Int
        return Design(s(P.studioTile), i(P.iconTile), P.iconTiles.map(::i), get(P.studioGlass) as Boolean, i(P.studioDense), s(P.studioInk), i(P.iconGlyph), get(P.studioLines) as Boolean, i(P.studioLine), i(P.studioSize), s(P.studioRelief), i(P.studioDepth),
            s(P.studioEdge), i(P.studioEdgeWidth), i(P.studioEdgeColor), s(P.studioTexture), s(P.studioTextureOn), i(P.studioGrain), i(P.studioStrength), s(P.studioFilter), s(P.studioFilterOn), i(P.studioMuch), pane = Pane(blur = i(P.studioBlur) / 50f, bend = i(P.studioBend) / 50f, shine = i(P.studioShine) / 50f))
    }

    /** What there is to choose from. KEEP: the icon as it is, with only a texture, a filter and an edge. SAME: the background it has. DEEP and PALE: a dark and a light tone of the icon's own colour. */
    val TILES = listOf("KEEP", "NONE", "COLOR", "MANY", "SAME", "OWN", "DEEP", "PALE")
    /** Whether the background of this one is a piece of glass, and whether that is so clear that only what is behind it counts. */
    fun glassy(d: Design) = d.glass && d.tile != "KEEP" && d.tile != "NONE"
    fun clear(d: Design) = glassy(d) && d.dense < CLEAR
    private const val CLEAR = 35
    /** OWN: the colours it has. MAIN: only the one that is most its own. TILE: that of the tile, and a little darker or lighter where no relief tells the two apart. */
    val INKS = listOf("OWN", "MAIN", "COLOR", "TILE")
    val RELIEFS = listOf("FLAT", "RAISED", "CARVED", "GLOW")
    val EDGES = listOf("NONE", "LINE", "GLOW")
    val TEXTURES = listOf("NONE", "PAPER", "LEATHER", "FABRIC", "WOOD", "METAL", "STONE", "WALLPAPER")
    val FILTERS = listOf("NONE", "PASTEL", "VIVID", "MONO", "INVERT", "VINTAGE", "SUNSET", "FOREST", "ICE", "CANDY")
    val PLACES = listOf("BOTH", "TILE", "SYMBOL")

    /** The picture on an icon without its tile. [amount]: how much of the ink each point gets. [px]: its own colours. [tile]: what it was on. [photo]: there is no telling the two apart. */
    class Symbol(val px: IntArray, val amount: FloatArray, val tile: Int?, val photo: Boolean)

    /** [icon] made to this [design]. [symbol] finds the picture on it, for an ink that is pale or not, or in its own colours if that is null. [paper] is a piece of the wallpaper. */
    fun draw(icon: Bitmap, shape: Path, design: Design, paper: Bitmap?, symbol: (Boolean?) -> Symbol): Bitmap {
        val d = design; val w = icon.width; val h = icon.height; val look = Finish(d, if (d.texture == "NONE" || d.strength == 0) null else Textures.of(d.texture, w, d.grain, paper))
        if (d.only == Part.TEXTURE || d.only == Part.FILTER) return sheet(shape, d, w, h, look)
        if (d.tile == "KEEP") return when (d.only) { Part.TILE -> icon; Part.SYMBOL -> createBitmap(w, h); else -> kept(icon, shape, d, look) }
        val own = symbol(null); val main = IconStyle.same("main") { main(own.px, own.amount, own.tile) }
        val tile = tile(icon, d, own, main); val bare = Color.alpha(tile) < 40; val alone = ink(d, main, tile, bare)
        // Its own colours may be those of the new tile: white on what is white now.
        val keeps = d.ink == "OWN" && (own.photo || bare || clear(d) || IconStyle.same("stands") { stands(own, tile) })
        val s = if (keeps) own else symbol(ColorUtils.calculateLuminance(alone or Color.BLACK) > .5)
        var a = s.amount; if (d.lines && !s.photo) a = outline(a, w, d.line * w / 160f)
        val known = HashMap<Int, Int>()
        fun colored(i: Int): Int {
            val c = if (!keeps) alone or Color.BLACK else (s.px[i] or Color.BLACK).let { if (bare || clear(d) || s.photo || a[i] <= 0) it else apart(it, tile, known) }
            return ColorUtils.setAlphaComponent(c, (255 * a[i] * if (keeps) 1f else Color.alpha(alone) / 255f).toInt().coerceIn(0, 255))
        }
        // What goes to the edge of the icon goes to the edge of its new shape too. Any smaller, and it would be a picture in a frame, or a figure that is cut off in the middle of nowhere.
        val whole = s.photo || !bare && !IconStyle.turning && IconStyle.same("cut") { cut(own.px, a, w, h) }
        val front = placed(IntArray(a.size, ::colored), a, w, h, whole, bare, d.size / 100f * if (bare || whole) 1f else IconShapes.room(shape, w / 2f, w * (.5f - Icons.MARGIN)), shape)
        for (i in front.indices) if (Color.alpha(front[i]) > 0) front[i] = ColorUtils.setAlphaComponent(look.onSymbol(front[i], i), Color.alpha(front[i]))
        if (d.only == Part.SYMBOL) return bitmap(front, w, h)
        // ---- One on top of the other.
        val ground = pixels(createBitmap(w, h).also { b -> Canvas(b).drawPath(shape, Paint(Paint.ANTI_ALIAS_FLAG)) })
        if (d.only == Part.TILE) return if (bare) createBitmap(w, h) else bitmap(back(d, tile, ground, w, Finish(d.copy(filter = "NONE"), null)), w, h)
        val b = if (bare || d.only == Part.EDGE) createBitmap(w, h) else bitmap(back(d, tile, ground, w, look), w, h); val c = Canvas(b); val symbols = bitmap(front, w, h)
        fun rim() = edge(b, shape, d, if (look.tileFiltered || look.symbolFiltered) look.filter else { x -> x }, when { d.edgeColor != 0 -> d.edgeColor; d.ink == "TILE" -> tone(tile, if (ColorUtils.calculateLuminance(tile or Color.BLACK) > .3) .3f else .75f, 1f); keeps -> lifted(main); else -> alone })
        if (d.only == Part.EDGE) { rim(); return b }
        if (d.relief == "GLOW") (if (keeps) main else alone).let { light(c, symbols, if (look.symbolFiltered) look.filter(it) else it, w * (.02f + .05f * d.depth / 100f), if (bare) null else shape) }
        if (d.relief == "RAISED") (w * (.008f + .03f * d.depth / 100f)).let { r -> shade(c, symbols, r, r * .7f, r * .9f, 0x70000000, if (bare) null else shape) }
        // A soft shadow lifts it off the glass, as nothing else might tell the two apart.
        if (glassy(d) && d.relief == "FLAT") shade(c, symbols, w * .02f, 0f, w * .012f, 0x40000000, shape)
        c.drawBitmap(symbols, 0f, 0f, null)
        if (d.relief == "RAISED" || d.relief == "CARVED") relief(b, FloatArray(front.size) { Color.alpha(front[it]) / 255f }, ground, bare, d.relief == "RAISED", d.depth / 100f)
        if (glassy(d)) Glass.lit(d.pane.shine) { Glass.edge(c, shape, android.graphics.RectF(0f, 0f, w.toFloat(), h.toFloat()), w.toFloat(), it) }
        rim()
        return b
    }

    /** What is laid over the colours of an icon in the end: the texture, and then the filter. */
    private class Finish(d: Design, val texture: Textures.Texture?) {
        private val much = d.strength / 100f; private val textured = d.textureOn
        val filter: (Int) -> Int = { c -> filtered(c, d.filter, d.much / 100f) }
        val tileFiltered = d.filterOn != "SYMBOL" && d.filter != "NONE"; val symbolFiltered = d.filterOn != "TILE" && d.filter != "NONE"
        private val any = d.filter != "NONE"
        private fun on(c: Int, i: Int, texture: Textures.Texture?, filters: Boolean): Int { val t = texture?.on(c, i, much) ?: c; return if (filters) filter(t) else t }
        /** For [c], which is the point [i] of an icon that stays in one piece, of its tile, or of the symbol. */
        fun onAll(c: Int, i: Int) = on(c, i, texture, any)
        fun onTile(c: Int, i: Int) = on(c, i, texture.takeIf { textured != "SYMBOL" }, tileFiltered)
        fun onSymbol(c: Int, i: Int) = on(c, i, texture.takeIf { textured != "TILE" }, symbolFiltered)
    }

    /** Only the texture, or what the filter makes of every colour. */
    private fun sheet(shape: Path, d: Design, w: Int, h: Int, look: Finish): Bitmap {
        val px = pixels(createBitmap(w, h).also { b -> Canvas(b).drawPath(shape, Paint(Paint.ANTI_ALIAS_FLAG)) }); val all = d.only == Part.FILTER; val plain = Finish(d.copy(filter = "NONE"), look.texture)
        for (i in px.indices) { val a = Color.alpha(px[i]); if (a == 0) continue
            val c = if (!all) plain.onAll(PLATE, i) else if (d.filter == "NONE") PLATE else look.filter(ColorUtils.HSLToColor(floatArrayOf((i % w * 300f / w), .7f, .55f)))
            px[i] = ColorUtils.setAlphaComponent(c, a * (if (all) 200 else 255) / 255) }
        return bitmap(px, w, h)
    }
    private const val PLATE = 0xFF8A8D99.toInt()

    /** The icon as it is, with a finish and an edge. */
    private fun kept(icon: Bitmap, shape: Path, d: Design, look: Finish): Bitmap {
        val px = pixels(icon); val main = IconStyle.same("main") { main(px, null, null) }; if (d.only == Part.EDGE) return createBitmap(icon.width, icon.height).also { edge(it, shape, d, look.filter, d.edgeColor.takeIf { c -> c != 0 } ?: main) }
        for (i in px.indices) { val a = Color.alpha(px[i]); if (a > 0) px[i] = ColorUtils.setAlphaComponent(look.onAll(px[i], i), a) }
        return bitmap(px, icon.width, icon.height).also { edge(it, shape, d, look.filter, d.edgeColor.takeIf { c -> c != 0 } ?: main) }
    }

    /** The colour of the tile. [main]: the one that [icon] is known by. */
    private fun tile(icon: Bitmap, d: Design, own: Symbol, main: Int): Int = when (d.tile) {
        "NONE" -> 0; "MANY" -> IconStyle.same("closest") { IconStyle.closest(icon, d.tiles) }; "OWN" -> main
        "SAME" -> (own.tile?.takeIf { Color.alpha(it) > 0 } ?: main) or Color.BLACK
        "DEEP" -> tone(main, .13f, .75f); "PALE" -> tone(main, .86f, .8f); else -> d.tileColor
    }

    /** The one colour of a symbol that does not keep its own. */
    private fun ink(d: Design, main: Int, tile: Int, bare: Boolean): Int = when (d.ink) {
        "COLOR" -> {
            val c = if (d.tile == "MANY") IconStyle.inkOn(tile, d.inkColor) else d.inkColor
            // The user has chosen the ink, but not this background: both may be light, or dark.
            if (!bare && !glassy(d) && d.tile != "COLOR" && d.tile != "MANY" && ColorUtils.calculateContrast(c or Color.BLACK, tile or Color.BLACK) < 2) standing(c, tile) else c
        }
        "TILE" -> if (bare) d.inkColor else if (d.relief == "RAISED" || d.relief == "CARVED") tile else shaded(tile, if (ColorUtils.calculateLuminance(tile or Color.BLACK) > .18) -.22f else .22f)
        else -> if (bare) d.behind?.let { standing(main, it) } ?: lifted(main) else standing(main, tile)
    }

    /** The tile itself. [ground]: how much of each point is inside of its shape. */
    private fun back(d: Design, tile: Int, ground: IntArray, w: Int, look: Finish): IntArray {
        val much = Color.alpha(tile) / 255f; val h = ground.size / w
        return IntArray(ground.size) { i ->
            val g = Color.alpha(ground[i]) * much
            if (g <= 0) 0 else look.onTile(tile or Color.BLACK, i).let { c -> if (glassy(d)) pane(c, g, (i % w + i / w) / (w + h - 2f), d.dense / 100f) else ColorUtils.setAlphaComponent(c, g.toInt()) }
        }
    }

    /** The shadow of [front] in this [color], [r] out of focus and moved by [x] and [y]. */
    private fun shade(c: Canvas, front: Bitmap, r: Float, x: Float, y: Float, color: Int, within: Path?) {
        val at = IntArray(2); val shade = front.extractAlpha(Paint().apply { maskFilter = BlurMaskFilter(r, BlurMaskFilter.Blur.NORMAL) }, at)
        c.save(); if (within != null) c.clipPath(within); c.drawBitmap(shade, at[0] + x, at[1] + y, Paint().apply { this.color = color }); c.restore()
    }

    /** A point of glass in this color, [at] from 0 at the top left to 1 at the bottom right, where it is thinner. A breath of grey in clear glass lets something light on it be read over a bright wallpaper, too. */
    private fun pane(c: Int, cover: Float, at: Float, dense: Float): Int {
        val a = (dense * (1.25f - .5f * at)).coerceIn(0f, 1f); val grey = .16f * (1 - dense / .5f).coerceIn(0f, 1f); val under = grey * (1 - a); val all = a + under; if (all <= 0) return 0
        fun mix(x: Int, g: Int) = ((x * a + g * under) / all).toInt()
        return Color.argb((cover * all).toInt().coerceIn(0, 255), mix(Color.red(c), 0x1A), mix(Color.green(c), 0x1E), mix(Color.blue(c), 0x28))
    }

    private fun pixels(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
    private fun bitmap(px: IntArray, w: Int, h: Int) = createBitmap(w, h).also { it.setPixels(px, 0, w, 0, 0, w, h) }

    // ---- Colours ------------------------------------------------------------------------------------------------------

    /** The colour that an icon is known by: the one there is most of among those that are colours at all, or a grey if there are none. */
    private fun main(px: IntArray, part: FloatArray?, tile: Int?): Int {
        val hsv = FloatArray(3); if (tile != null) { Color.colorToHSV(tile, hsv); if (hsv[1] > .3f && hsv[2] > .25f) return tile or Color.BLACK }
        val many = FloatArray(36); val sum = Array(36) { FloatArray(3) }; var grey = 0f; var greys = 0f
        for (i in px.indices step 3) {
            val a = Color.alpha(px[i]) / 255f * (part?.get(i) ?: 1f); if (a < .5f) continue; Color.colorToHSV(px[i], hsv)
            if (hsv[1] < .25f || hsv[2] < .2f) { grey += hsv[2]; greys++; continue }
            val k = (hsv[0] / 10).toInt().coerceIn(0, 35); val v = hsv[1] * hsv[2]; many[k] += v; sum[k][0] += Color.red(px[i]) * v; sum[k][1] += Color.green(px[i]) * v; sum[k][2] += Color.blue(px[i]) * v
        }
        val k = many.indices.maxBy { many[it] }
        if (many[k] * 25 > greys && many[k] > 0) return Color.rgb((sum[k][0] / many[k]).toInt(), (sum[k][1] / many[k]).toInt(), (sum[k][2] / many[k]).toInt())
        return if (greys == 0f) tile?.or(Color.BLACK) ?: Color.GRAY else (grey / greys * 255).toInt().let { Color.rgb(it, it, it) }
    }
    /** The same colour as dark or as light as this. */
    private fun tone(c: Int, light: Float, strong: Float): Int { val l = FloatArray(3); ColorUtils.colorToHSL(c or Color.BLACK, l); l[2] = light; l[1] = (l[1] * strong).coerceIn(0f, 1f); return ColorUtils.HSLToColor(l) }
    /** Not so dark that it would be lost on a dark wallpaper. */
    private fun lifted(c: Int): Int { val l = FloatArray(3); ColorUtils.colorToHSL(c or Color.BLACK, l); return if (l[2] < .5f) { l[2] = .5f + l[2] * .2f; ColorUtils.HSLToColor(l) } else c }
    /** The same hue, as light or as dark as it takes to be seen on [tile]. */
    private fun standing(c: Int, tile: Int): Int {
        val on = tile or Color.BLACK; val l = FloatArray(3); ColorUtils.colorToHSL(c or Color.BLACK, l); val up = ColorUtils.calculateLuminance(on) < .3
        var k = c or Color.BLACK; var n = 0
        while (ColorUtils.calculateContrast(k, on) < 3.5 && n++ < 40) { l[2] = (l[2] + if (up) .025f else -.025f).coerceIn(0f, 1f); k = ColorUtils.HSLToColor(l) }
        return k
    }
    /** What is too close to [tile], such as a black smile on a dark one, is as light or as dark as it takes. */
    private fun apart(c: Int, tile: Int, known: HashMap<Int, Int>): Int = known.getOrPut(c and 0xF8F8F8) { if (ColorUtils.calculateContrast(c or Color.BLACK, tile or Color.BLACK) < 1.5) standing(c, tile) else 0 }.let { if (it == 0) c else it }
    /** Whether enough of the symbol can be told from the tile in the colours that it has. */
    private fun stands(s: Symbol, tile: Int): Boolean {
        var seen = 0f; var all = 0f; val on = tile or Color.BLACK
        for (i in s.px.indices step 7) if (s.amount[i] > .5f) { all++; val c = s.px[i] or Color.BLACK; if (ColorUtils.calculateContrast(c, on) > 1.5 || abs(Color.red(c) - Color.red(on)) + abs(Color.green(c) - Color.green(on)) + abs(Color.blue(c) - Color.blue(on)) > 130) seen++ }
        return seen > .4f * all
    }

    /** Five colours each, that all others are drawn towards: every one to those that are nearest to it, by as much as it is a colour itself. How light it is stays. */
    private val palettes = mapOf(
        "VINTAGE" to intArrayOf(0xFFC8553D.toInt(), 0xFFE09F3E.toInt(), 0xFF7A9E7E.toInt(), 0xFF3E7C8C.toInt(), 0xFF8C5E6B.toInt()), "SUNSET" to intArrayOf(0xFFFF5E5B.toInt(), 0xFFFF9F45.toInt(), 0xFFFFC857.toInt(), 0xFFB5488F.toInt(), 0xFF6A3E9A.toInt()),
        "FOREST" to intArrayOf(0xFF9C6B3F.toInt(), 0xFFC9A14A.toInt(), 0xFF7FA650.toInt(), 0xFF3F7D58.toInt(), 0xFF2F6B6B.toInt()), "ICE" to intArrayOf(0xFF8FA8E8.toInt(), 0xFF5FC6D9.toInt(), 0xFF6FB7E8.toInt(), 0xFF4D7BD1.toInt(), 0xFFA9B9F0.toInt()),
        "CANDY" to intArrayOf(0xFFFF6FA3.toInt(), 0xFFFFA36C.toInt(), 0xFF6CDDB8.toInt(), 0xFF69B7FF.toInt(), 0xFFB98CFF.toInt()),
    ).mapValues { (_, l) -> l.map { c -> FloatArray(3).also { ColorUtils.colorToHSL(c, it) } } }

    internal fun filtered(c: Int, filter: String, much: Float): Int {
        if (filter == "NONE" || much <= 0) return c
        val a = Color.alpha(c); val o = c or Color.BLACK; val l = FloatArray(3)
        val to = when (filter) {
            "MONO" -> (.299f * Color.red(o) + .587f * Color.green(o) + .114f * Color.blue(o)).toInt().let { Color.rgb(it, it, it) }
            // Light becomes dark, while blue stays blue.
            "INVERT" -> { ColorUtils.colorToHSL(o, l); l[2] = 1 - l[2]; ColorUtils.HSLToColor(l) }
            "PASTEL" -> { ColorUtils.colorToHSL(o, l); val s = l[1] * (1 - abs(2 * l[2] - 1)); l[2] = l[2] + (.82f - l[2]) * s.coerceAtMost(1f) * .85f; l[1] = (l[1] * .72f); ColorUtils.HSLToColor(l) }
            "VIVID" -> { ColorUtils.colorToHSL(o, l); l[1] = 1 - (1 - l[1]) * (1 - l[1]); l[2] = l[2] + (.52f - l[2]) * .25f * l[1]; ColorUtils.HSLToColor(l) }
            else -> {
                val p = palettes[filter] ?: return c; ColorUtils.colorToHSL(o, l); val chroma = l[1] * (1 - abs(2 * l[2] - 1))
                var x = 0.0; var y = 0.0; var s = 0f; var t = 0f; var sum = 0f
                for (q in p) { val by = abs(((q[0] - l[0] + 540) % 360) - 180) / 26f; val v = exp(-by * by) + 1e-6f / (1 + by); x += cos(Math.toRadians(q[0].toDouble())) * v; y += sin(Math.toRadians(q[0].toDouble())) * v; s += q[1] * v; t += q[2] * v; sum += v }
                l[0] = ((Math.toDegrees(kotlin.math.atan2(y, x)) + 360) % 360).toFloat(); l[1] = s / sum * (chroma * 2.2f).coerceAtMost(1f); l[2] = l[2] + (t / sum - l[2]) * .4f * (chroma * 2).coerceAtMost(1f)
                // White is a little like old paper there, and black a little like ink.
                val k = ColorUtils.HSLToColor(l); if (filter == "VINTAGE") ColorUtils.blendARGB(k, 0xFFF1E3C6.toInt(), .14f) else k
            }
        }
        return ColorUtils.setAlphaComponent(ColorUtils.blendARGB(o, to, much.coerceAtMost(1f)), a)
    }

    // ---- Shapes -------------------------------------------------------------------------------------------------------

    /** Only the line around each part, [wide] on the inside of it. What is thinner than that stays whole. */
    internal fun outline(a: FloatArray, w: Int, wide: Float): FloatArray {
        val most = a.max(); if (most <= 0) return a
        val far = distance(BooleanArray(a.size) { a[it] < most * .62f }, w)
        return FloatArray(a.size) { i -> if (a[i] <= 0f) 0f else (a[i] / most).coerceAtMost(1f).let { v -> if (v < .62f) (v / .62f).let { x -> if (x < .5f && far[i] == 0f && !beside(a, i, w, most)) 0f else v } else v } * (wide - far[i] + 1f).coerceIn(0f, 1f) }
    }
    /** Whether a point is where something ends, and not in the middle of what is only faint. */
    private fun beside(a: FloatArray, i: Int, w: Int, most: Float): Boolean { val x = i % w; for (k in intArrayOf(if (x > 0) i - 1 else i, if (x < w - 1) i + 1 else i, i - w, i + w)) if (k in a.indices && a[k] >= most * .62f) return true; return false }
    /** How far each point is from the nearest of [to]. */
    private fun distance(to: BooleanArray, w: Int): FloatArray {
        val h = to.size / w; val far = 1e9f; val f = FloatArray(to.size) { if (to[it]) 0f else far }; val n = max(w, h); val line = FloatArray(n); val v = IntArray(n); val z = FloatArray(n + 1)
        fun go(count: Int, first: Int, step: Int) { // the lowest of many parabolas, one from each point
            for (i in 0 until count) line[i] = f[first + i * step]
            var k = 0; v[0] = 0; z[0] = -far; z[1] = far
            for (q in 1 until count) {
                var s: Float; while (true) { val r = v[k]; s = ((line[q] + q * q) - (line[r] + r * r)) / (2 * q - 2 * r); if (s <= z[k] && k > 0) k-- else break }
                if (s <= z[k]) { v[k] = q; z[k + 1] = far } else { k++; v[k] = q; z[k] = s; z[k + 1] = far }
            }
            k = 0; for (q in 0 until count) { while (z[k + 1] < q) k++; f[first + q * step] = (q - v[k]) * (q - v[k]) + line[v[k]] }
        }
        for (x in 0 until w) go(h, x, w); for (y in 0 until h) go(w, y * w, 1)
        for (i in f.indices) f[i] = sqrt(f[i]); return f
    }

    /** Whether the edge of the icon cuts through what is on it, rather than that having room around it. Lines that end there, such as those of a grid, are too thin to count. */
    private fun cut(px: IntArray, a: FloatArray, w: Int, h: Int): Boolean {
        val most = a.max(); if (most <= 0) return false; val deep = max(1, w / 40)
        /** The longest piece of an edge that the symbol is at. [at]: the point so many steps in from it. */
        fun along(n: Int, steps: Int, at: (Int, Int) -> Int): Int { var run = 0; var longest = 0
            for (i in 0 until n) { val first = (0 until steps).firstOrNull { Color.alpha(px[at(i, it)]) > 128 }; val k = if (first == null || first + deep >= steps) -1 else at(i, first + deep)
                if (k >= 0 && a[k] > .3f * most) longest = max(longest, ++run) else run = 0 }
            return longest }
        return max(max(along(w, h) { x, y -> y * w + x }, along(w, h) { x, y -> (h - 1 - y) * w + x }), max(along(h, w) { y, x -> y * w + x }, along(h, w) { y, x -> y * w + w - 1 - x })) > .12f * w
    }
    /** All symbols as large as each other, whatever room they had on their own tile. What is [whole], such as a photo, fills the shape as before. */
    private fun placed(front: IntArray, a: FloatArray, w: Int, h: Int, whole: Boolean, bare: Boolean, size: Float, shape: Path): IntArray {
        val m = IconStyle.same("place") { place(a, w, h, whole, bare, size) } ?: return front
        return pixels(createBitmap(w, h).also { o -> Canvas(o).run { if (whole && !bare) clipPath(shape); drawBitmap(bitmap(front, w, h), m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)) } })
    }
    /** How a symbol comes to the middle in the size that it is to have, or null if there is none. */
    private fun place(a: FloatArray, w: Int, h: Int, whole: Boolean, bare: Boolean, size: Float): Matrix? {
        val most = a.max(); var l = w; var r = -1; var t = h; var b = -1; for (i in a.indices) if (a[i] > .3f * most) { val x = i % w; val y = i / w; if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y }
        if (r < 0) return null
        if (whole && !bare) return Matrix().apply { postScale(size, size, w / 2f, h / 2f) }
        val room = w * (1 - 2 * Icons.MARGIN); var bw = r - l + 1f; var bh = b - t + 1f; var x = (l + r + 1) / 2f; var y = (t + b + 1) / 2f; var full = -1f
        // The hands of a clock point elsewhere every minute. So what counts is how far it reaches from the middle, which it turns around, in whatever direction.
        if (IconStyle.turning) { var far = 0f; for (i in a.indices) if (a[i] > .3f * most) far = max(far, kotlin.math.hypot(i % w + .5f - w / 2f, i / w + .5f - h / 2f)); bw = 2 * far; bh = bw; x = w / 2f; y = h / 2f; full = .5f }
        val s = if (whole) size.coerceAtMost(1.05f) else {
            // What is square looks larger than what is round or thin.
            if (full < 0) full = a.count { it > .5f * most } / (bw * bh); val fit = (if (bare) .9f else .6f) * (1.06f - .16f * full); (room * fit * size / max(bw, bh)).coerceAtMost(2.6f)
        }
        return Matrix().apply { postTranslate(-x, -y); postScale(s, s); postTranslate(w / 2f, h / 2f) }
    }

    // ---- Light --------------------------------------------------------------------------------------------------------

    /** A light that shines from behind [front]. */
    private fun light(c: Canvas, front: Bitmap, color: Int, r: Float, within: Path?) {
        c.save(); if (within != null) c.clipPath(within); val at = IntArray(2)
        for ((by, much) in listOf(1f to .55f, .45f to .75f)) { val soft = front.extractAlpha(Paint().apply { maskFilter = BlurMaskFilter(r * by, BlurMaskFilter.Blur.NORMAL) }, at); c.drawBitmap(soft, at[0].toFloat(), at[1].toFloat(), Paint().apply { this.color = ColorUtils.setAlphaComponent(color, (255 * much).toInt()) }) }
        c.restore()
    }

    /** Light from the top left on something that stands out of the tile, or is cut into it. */
    private fun relief(b: Bitmap, a: FloatArray, ground: IntArray, bare: Boolean, raised: Boolean, depth: Float) {
        val w = b.width; val h = b.height; val r = max(1, (w * (.006f + .018f * depth)).toInt()); val soft = a.copyOf(); repeat(2) { IconStyle.smooth(soft, w, r) }
        val px = pixels(b); val by = r * (1.1f + 1.5f * depth) * if (raised) 1f else -1f
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x; val inside = a[i]; if (Color.alpha(px[i]) == 0) continue
            val gx = soft[y * w + minOf(w - 1, x + 1)] - soft[y * w + max(0, x - 1)]; val gy = soft[minOf(h - 1, y + 1) * w + x] - soft[max(0, y - 1) * w + x]
            var l = (gx * .8f + gy) * by * (inside + (1 - inside) * if (bare) 0f else if (raised) .15f else .55f)
            if (!raised) l -= .16f * depth * inside // less light gets in there
            if (!bare && Color.alpha(ground[i]) == 0) continue
            px[i] = shaded(px[i], l.coerceIn(-.6f, .6f))
        }
        b.setPixels(px, 0, w, 0, 0, w, h)
    }
    /** Lighter or darker, from -1 to 1. */
    internal fun shaded(c: Int, by: Float): Int = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(c or Color.BLACK, if (by > 0) Color.WHITE else Color.BLACK, abs(by).coerceAtMost(1f)), Color.alpha(c))

    private fun edge(b: Bitmap, shape: Path, d: Design, filter: (Int) -> Int, color: Int) {
        if (d.edge == "NONE") return
        val c = Canvas(b); val w = b.width; val wide = w * d.edgeWidth / 200f; val ink = filter(color); val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; this.color = ink; strokeJoin = Paint.Join.ROUND }
        if (d.edge == "LINE") { // twice as wide, and then only what is within the shape
            val layer = createBitmap(w, b.height); val inner = createBitmap(w, b.height).also { Canvas(it).drawPath(shape, Paint(Paint.ANTI_ALIAS_FLAG)) }
            Canvas(layer).run { p.strokeWidth = 2 * wide; drawPath(shape, p); drawBitmap(inner, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }) }
            c.drawBitmap(layer, 0f, 0f, null); return }
        for ((by, much) in listOf(4.2f to .45f, 1.9f to .7f)) { p.strokeWidth = wide * 1.5f; p.color = ColorUtils.setAlphaComponent(ink, (255 * much).toInt()); p.maskFilter = BlurMaskFilter(max(.5f, wide * by).coerceAtMost(w * Icons.MARGIN * .5f), BlurMaskFilter.Blur.NORMAL); c.drawPath(shape, p) }
        // The tube itself is nearly white.
        p.maskFilter = null; p.color = ink; p.strokeWidth = wide; c.drawPath(shape, p); p.color = ColorUtils.blendARGB(ink, Color.WHITE, .65f); p.strokeWidth = wide * .45f; c.drawPath(shape, p)
    }
}

/** What icons can be made of. All of it is worked out here: there are no pictures of leather or wood in Mira. */
internal object Textures {
    /** One of them, for an icon of this many points. Either it only makes lighter and darker, or it has [colors] of its own. */
    class Texture(private val light: FloatArray?, private val colors: IntArray?) {
        fun on(c: Int, i: Int, much: Float): Int = if (colors != null) ColorUtils.setAlphaComponent(ColorUtils.blendARGB(c or Color.BLACK, colors[i], much), Color.alpha(c)) else Studio.shaded(c, light!![i] * much)
    }
    private val made = android.util.LruCache<String, Texture>(4)

    fun of(name: String, w: Int, grain: Int, paper: Bitmap?): Texture? {
        if (name == "WALLPAPER") return paper?.let { p -> "$w $grain ${p.generationId}".let { k -> made[k] ?: Texture(null, piece(p, w, grain)).also { made.put(k, it) } } }
        return "$name $w $grain".let { k -> made[k] ?: Texture(light(name, w, grain), null).also { made.put(k, it) } }
    }
    /** What an icon sees of the wallpaper: a part of it, in the middle. */
    private fun piece(p: Bitmap, w: Int, grain: Int): IntArray {
        val side = (minOf(p.width, p.height) * (.25f + .75f * (100 - grain) / 100f)).toInt().coerceAtLeast(1); val x = (p.width - side) / 2; val y = (p.height - side) / 2
        val b = createBitmap(w, w); Canvas(b).drawBitmap(p, android.graphics.Rect(x, y, x + side, y + side), android.graphics.Rect(0, 0, w, w), Paint(Paint.FILTER_BITMAP_FLAG)); return IntArray(w * w).also { b.getPixels(it, 0, w, 0, 0, w, w); for (i in it.indices) it[i] = it[i] or Color.BLACK }
    }

    private fun hash(x: Int, y: Int, seed: Int): Float { var n = x * 374761393 + y * 668265263 + seed * 1274126177; n = (n xor (n ushr 13)) * 1274126177; return ((n xor (n ushr 16)) and 0xFFFFFF) / 16777215f }
    private fun noise(x: Float, y: Float, seed: Int): Float {
        val i = floor(x).toInt(); val j = floor(y).toInt(); val u = (x - i).let { it * it * (3 - 2 * it) }; val v = (y - j).let { it * it * (3 - 2 * it) }
        val a = hash(i, j, seed) + (hash(i + 1, j, seed) - hash(i, j, seed)) * u; val b = hash(i, j + 1, seed) + (hash(i + 1, j + 1, seed) - hash(i, j + 1, seed)) * u; return (a + (b - a) * v) * 2 - 1
    }
    private fun cloud(x: Float, y: Float, seed: Int, n: Int): Float { var s = 0f; var a = .5f; var f = 1f; repeat(n) { s += a * noise(x * f, y * f, seed + it); a /= 2; f *= 2.03f }; return s }

    /** How much light each point gets, from -1 to 1. [grain]: how coarse it is, from 0 to 100. */
    private fun light(name: String, w: Int, grain: Int): FloatArray {
        val k = 1.9f - 1.5f * grain / 100f; val o = FloatArray(w * w) // a finer one has more of it in the same place
        fun each(f: (Float, Float) -> Float) { for (y in 0 until w) for (x in 0 until w) o[y * w + x] = f(x / w.toFloat() * k, y / w.toFloat() * k) }
        /** The same as if it were a height, with light from the top left. */
        fun lit(by: Float) { val h = o.copyOf(); for (y in 0 until w) for (x in 0 until w) o[y * w + x] = ((h[y * w + minOf(w - 1, x + 1)] - h[y * w + max(0, x - 1)]) + (h[minOf(w - 1, y + 1) * w + x] - h[max(0, y - 1) * w + x])) * by * w / 252f }
        when (name) {
            "PAPER" -> { each { x, y -> cloud(x * 38, y * 38, 3, 3) + .5f * noise(x * 16 + y * 5, y * 60, 9) }; lit(1.1f) }
            "LEATHER" -> { each { x, y -> val a = x * 20 + .5f * noise(x * 9, y * 9, 5); val b = y * 20 + .5f * noise(x * 9, y * 9, 6); val i = floor(a).toInt(); val j = floor(b).toInt(); var one = 9f; var two = 9f
                    for (n in j - 1..j + 1) for (m in i - 1..i + 1) { val q = hypot(m + hash(m, n, 1) - a, n + hash(m, n, 2) - b); if (q < one) { two = one; one = q } else if (q < two) two = q }
                    // Between the bumps there are creases.
                    ((two - one) * 2.6f).coerceAtMost(1f).let { it * (2 - it) } + .25f * cloud(x * 5, y * 5, 8, 2) }; val deep = o.copyOf(); lit(1.5f); for (i in o.indices) o[i] = o[i] * .8f + (deep[i] - .85f) * .35f }
            "FABRIC" -> each { x, y -> val a = x * 26; val b = y * 26; val over = (floor(a).toInt() + floor(b).toInt()) % 2 == 0; val u = a - floor(a); val v = b - floor(b); val across = if (over) v else u; val along = if (over) u else v
                sin(across * Math.PI).toFloat() * .75f - .55f + .3f * sin(along * Math.PI).toFloat() + .22f * noise((if (over) a * 1.2f else a * 5), (if (over) b * 5 else b * 1.2f), 4) }
            "WOOD" -> each { x, y -> val bend = .55f * cloud(x * 1.6f, y * .7f, 2, 2); val rings = sin((x * 7 + bend * 6) * 2 * Math.PI).toFloat(); .42f * rings * (.6f + .4f * noise(x * 3, y * 2, 7)) + .4f * noise(x * 90, y * 5, 5) - .06f }
            "METAL" -> each { x, y -> .42f * noise(x * 3, y * 120, 1) + .3f * noise(x * 7, y * 210, 2) + .38f * sin((x / k + y / k) * Math.PI * 1.6f + .4f).toFloat() }
            "STONE" -> each { x, y -> val t = cloud(x * 3.2f, y * 3.2f, 11, 5); val vein = 1 - abs(sin((x * 1.6f + y * 2.3f + t * 1.9f) * Math.PI)).toFloat(); .5f * t - .85f * vein.let { it * it * it * it } + .1f }
        }
        for (i in o.indices) o[i] = (o[i] * .55f).coerceIn(-.75f, .75f)
        return o
    }
}
