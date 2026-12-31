package app.miralauncher.alive

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.hardware.HardwareBuffer
import android.media.Image
import android.media.ImageReader
import android.media.ImageWriter
import android.view.Surface
import androidx.annotation.RequiresApi
import kotlin.math.max

/**
 * What Mira's own live wallpaper shows at this very moment, for the glass that lies on it. Both are part of the same app, so nobody has to look at the
 * screen for that. Each frame is drawn a second time, half as large, and then put out of focus. The graphics chip does all of it and keeps the
 * pictures, so they never pass through the processor. Glass only bends since Android 13, and this is only there for that.
 */
@RequiresApi(33)
internal class Mirror(private val w: Int, private val h: Int, /** How far out of focus the other two are, in points of the screen. */ private val soft: Float, private val far: Float) {
    /** One frame: as it is, and twice out of focus. */
    class Shot(val sharp: Bitmap, val soft: Bitmap, val far: Bitmap)

    /** Something the graphics chip draws on, and later reads from. */
    private class Pane(val w: Int, val h: Int) {
        private val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, KEPT + 1, HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)
        private val node = RenderNode("mirror").apply { setPosition(0, 0, w, h) }; private val chip = HardwareRenderer().apply { setSurface(reader.surface); setContentRoot(node); isOpaque = true }
        /** Pictures that glass may still be drawn with. The oldest is given back for the next one. */
        private val held = ArrayDeque<Image>()

        /** Null if the chip has skipped this one. */
        fun draw(effect: RenderEffect? = null, how: (Canvas) -> Unit): Bitmap? {
            val c = node.beginRecording(w, h); try { how(c) } finally { node.endRecording() }; node.setRenderEffect(effect)
            chip.createRenderRequest().setWaitForPresent(true).syncAndDraw()
            val i = reader.acquireLatestImage() ?: return null; held += i; if (held.size >= KEPT) held.removeFirst().close()
            return i.hardwareBuffer?.use { Bitmap.wrapHardwareBuffer(it, ColorSpace.get(ColorSpace.Named.SRGB)) }
        }
        fun end() { chip.destroy(); held.forEach(Image::close); held.clear(); reader.close() }
    }
    private val sharps = Pane(max(1, w / 2), max(1, h / 2)); private val softs = Pane(max(1, w / 4), max(1, h / 4)); private val fars = Pane(max(1, w / 8), max(1, h / 8))
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    /** Takes what [draw] draws on something as large as the screen. */
    fun take(draw: (Canvas) -> Unit): Shot? {
        val a = sharps.draw { c -> c.scale(sharps.w / w.toFloat(), sharps.h / h.toFloat()); draw(c) } ?: return null
        val b = softs.of(a, soft) ?: return null
        return Shot(a, b, fars.of(b, far) ?: return null)
    }
    private fun Pane.of(b: Bitmap, blur: Float) = (blur * w / this@Mirror.w).let { r -> draw(RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP)) { c -> c.drawBitmap(b, null, Rect(0, 0, w, h), paint) } }

    fun end() { sharps.end(); softs.end(); fars.end() }

    companion object { private const val KEPT = 4 }
}

/**
 * Shows frames on [to] without ever keeping Android's drawing thread waiting. The home screen is drawn by the same thread. When both begin anew at once, as
 * they do when the colors of the phone follow a new wallpaper, Android 15 keeps the wallpaper's frames until the home screen is done. A frame that waits
 * there for its turn would then stop the home screen that it waits for, for good. So each is drawn beside the screen, and handed over by whoever calls this.
 */
@RequiresApi(33)
internal class Stand(to: Surface, private val w: Int, private val h: Int) {
    private val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2, HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or HardwareBuffer.USAGE_COMPOSER_OVERLAY)
    private val node = RenderNode("wallpaper").apply { setPosition(0, 0, w, h) }; private val chip = HardwareRenderer().apply { setSurface(reader.surface); setContentRoot(node); isOpaque = true }
    private val writer = try { ImageWriter.newInstance(to, 2, PixelFormat.RGBA_8888) } catch (e: RuntimeException) { chip.destroy(); reader.close(); throw e }

    /** May take until Android has room for it. */
    fun show(how: (Canvas) -> Unit) {
        val c = node.beginRecording(w, h); try { how(c) } finally { node.endRecording() }
        chip.createRenderRequest().setWaitForPresent(true).syncAndDraw()
        val i = reader.acquireLatestImage() ?: return
        try { i.fence.use { it.awaitForever() }; i.timestamp = System.nanoTime(); writer.queueInputImage(i) } catch (e: RuntimeException) { i.close(); throw e }
    }
    fun end() { chip.destroy(); reader.close(); writer.close() }
}
