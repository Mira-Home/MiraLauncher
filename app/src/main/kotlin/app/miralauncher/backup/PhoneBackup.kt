package app.miralauncher.backup

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.content.Context
import android.os.ParcelFileDescriptor
import app.miralauncher.model.Card
import app.miralauncher.model.P
import app.miralauncher.model.Prefs
import app.miralauncher.model.Store

/** Android copies Mira's files to a new phone by itself, if the user has that on. This runs there once it is done. */
class PhoneBackup : BackupAgent() {
    override fun onBackup(old: ParcelFileDescriptor?, data: BackupDataOutput?, new: ParcelFileDescriptor?) = Unit
    override fun onRestore(data: BackupDataInput?, version: Int, new: ParcelFileDescriptor?) = Unit
    override fun onRestoreFinished() { super.onRestoreFinished(); settleIn(this) }

    companion object {
        /** Forgets what was only true of the phone before: the numbers it gave to widgets, which can be those of quite different ones here. */
        fun settleIn(c: Context) {
            val s = Store(c)
            s.items.filter { it.widgetId >= 0 }.forEach { it.widgetId = -1; s.save(it) }
            s.close()
            // Android ends this process at once, so it has to be written by the time this returns.
            Prefs(c).run { restore(mapOf(P.cards.key to Card.unbound(this[P.cards]), P.clockHidden.key to null)) }
        }
    }
}
