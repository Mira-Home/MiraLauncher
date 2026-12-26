package app.miralauncher

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern

/** Breezy Weather asks for the location. Nothing of Mira is on the screen. */
@RunWith(AndroidJUnit4::class)
class OtherAppAsks {
    @Test fun aQuestionOfAnotherApp() {
        val ins = InstrumentationRegistry.getInstrumentation(); val d = UiDevice.getInstance(ins); val c = ins.context
        c.startActivity(c.packageManager.getLaunchIntentForPackage("org.breezyweather")!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        fun tap(s: String) = d.wait(Until.findObject(By.text(Pattern.compile(Pattern.quote(s), Pattern.CASE_INSENSITIVE))), 8_000)?.click().also { android.util.Log.w("MiraTest", "$s: ${it != null}") }
        tap("Add current location"); tap("Save"); tap("Next"); tap("Allow"); Thread.sleep(3_000)
        android.util.Log.w("MiraTest", "message: ${d.findObject(By.res("android:id/aerr_close")) != null}, question: ${d.findObject(By.res(Pattern.compile(".*:id/permission_allow_button"))) != null}")
    }
}
