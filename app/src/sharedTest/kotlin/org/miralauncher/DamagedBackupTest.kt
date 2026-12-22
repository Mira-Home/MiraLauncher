package org.miralauncher

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.miralauncher.backup.BackupException
import org.miralauncher.backup.MiraBackup
import java.io.ByteArrayInputStream
import java.util.Random

/** A damaged backup must end in a message, never in a crash. */
@RunWith(AndroidJUnit4::class)
class DamagedBackupTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    private fun survives(what: String, data: ByteArray) = try {
        MiraBackup.readAny(ctx, ByteArrayInputStream(data)); Unit
    } catch (_: BackupException) { // the message shown to the user
    } catch (e: Exception) { fail("$what: $e at ${e.stackTrace.firstOrNull { "mira" in it.className }}") }

    private fun damage(name: String, good: ByteArray) {
        val r = Random(7)
        for (n in listOf(0, 1, 16, 100, good.size / 4, good.size / 2, good.size - 1)) survives("$name cut to $n bytes", good.copyOf(n))
        repeat(60) { i -> survives("$name with changed bytes, round $i", good.copyOf().also { b -> repeat(1 + i / 4) { b[r.nextInt(b.size)] = r.nextInt().toByte() } }) }
    }

    private val samples = BackupTest()

    @Test fun zip() = damage("zip", samples.sampleZip())
    @Test fun database() = damage("database", samples.sampleDatabase())
    @Test fun settings() = damage("settings", samples.sampleSettings())
    @Test fun noise() { val r = Random(3); repeat(20) { survives("noise $it", ByteArray(r.nextInt(5000)).also(r::nextBytes)) } }
}
