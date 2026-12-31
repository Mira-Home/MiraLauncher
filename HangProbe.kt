package app.miralauncher

import android.app.WallpaperManager
import android.content.ComponentName
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.miralauncher.alive.MovingPaper
import app.miralauncher.model.P
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Mira's own wallpaper goes and comes back again and again, with the home screen in front. */
class HangProbe {
    @Test fun again() {
        val i = InstrumentationRegistry.getInstrumentation(); val app = i.targetContext.applicationContext as App; val device = UiDevice.getInstance(i); val m = WallpaperManager.getInstance(app); val r = java.util.Random(); val main = Handler(Looper.getMainLooper())
        val args = InstrumentationRegistry.getArguments(); val end = System.currentTimeMillis() + args.getString("minutes", "10").toInt() * 60_000L
        i.runOnMainSync { app.prefs.sp.edit().clear().commit(); app.prefs[P.onboarded] = true; app.prefs[P.glass] = args.getString("glass") == "true" }
        device.executeShellCommand("settings put global animator_duration_scale 1"); device.executeShellCommand("cmd package set-home-activity ${app.packageName}/.ui.LauncherActivity"); device.pressHome(); Thread.sleep(3000)
        i.uiAutomation.adoptShellPermissionIdentity("android.permission.SET_WALLPAPER_COMPONENT", "android.permission.SET_WALLPAPER")
        val set = WallpaperManager::class.java.getMethod("setWallpaperComponent", ComponentName::class.java); var n = 0
        while (System.currentTimeMillis() < end) {
            n++; set.invoke(m, ComponentName(app, MovingPaper::class.java)); Thread.sleep(r.nextInt(400).toLong()); device.pressHome(); Thread.sleep(700L + r.nextInt(900))
            val done = CountDownLatch(1); main.post { done.countDown() }
            if (!done.await(9, TimeUnit.SECONDS)) { Log.e("MiraHang", "HUNG after $n"); Thread.sleep(60_000); return }
            m.clear(); Thread.sleep(300L + r.nextInt(500)); if (n % 20 == 0) Log.i("MiraHang", "round $n")
        }
        Log.i("MiraHang", "END after $n")
    }
}
