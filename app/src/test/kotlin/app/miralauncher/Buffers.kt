package app.miralauncher

import android.graphics.Bitmap
import org.robolectric.nativeruntime.DefaultNativeRuntimeLoader
import org.robolectric.pluginapi.TestEnvironmentLifecyclePlugin
import java.nio.ByteBuffer

/**
 * Has the simulated Android get to know Java's buffers before any test starts. It does that on their first use, and keeps in one place for all threads
 * which of them is at it. If a second thread comes along in the middle of that, all tests end with "JniConstants: Class not found: java/nio/LongBuffer"
 * or one of the others. A phone has done this long before it starts an app.
 */
class Buffers : TestEnvironmentLifecyclePlugin {
    override fun onSetupApplicationState() {
        DefaultNativeRuntimeLoader.injectAndLoad() // what draws; a picture of Android 15 or later does not load that by itself
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(ByteBuffer.allocate(4))
    }
}
