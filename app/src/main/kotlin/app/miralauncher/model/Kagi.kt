package app.miralauncher.model

import android.content.Context
import android.net.Uri

/**
 * What Kagi needs on top of an address. Its users can have a session link, with which any browser is signed in to their account. Whoever has that link
 * can use the account, so it is no setting: it is in no backup, in no report, and Mira itself sends it to nobody. It is only put into the
 * address that is opened for a search.
 */
object Kagi {
    private const val FILE = "kagi"
    private const val TOKEN = "token"
    /** Where Kagi shows the link. */
    const val ACCOUNT = "https://kagi.com/settings/user_details"
    private fun file(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Empty if there is none. */
    fun token(c: Context): String = file(c).getString(TOKEN, "").orEmpty()
    fun keep(c: Context, token: String) = file(c).edit().apply { if (token.isEmpty()) clear() else putString(TOKEN, token) }.apply()
    fun link(token: String) = if (token.isEmpty()) "" else "https://kagi.com/search?token=" + Uri.encode(token)

    /** The token of a link like `https://kagi.com/search?token=…&q=%s`, or one on its own. Null: it is neither. */
    fun read(typed: String): String? {
        val s = typed.trim(); if (s.isEmpty()) return ""
        return Uri.decode(LINK.matchEntire(s)?.groupValues?.get(1) ?: s).takeIf(TOKENS::matches)
    }
    private val LINK = Regex("(?:https?://)?(?:www\\.)?kagi\\.com/[^?#\\s]*\\?(?:[^#\\s]*&)?token=([^&#\\s]+)\\S*", RegexOption.IGNORE_CASE)
    private val TOKENS = Regex("[A-Za-z0-9._~+/=-]{16,}")

    /** What to open for a search. With Privacy Pass, Kagi is not to know who searches, and the link would tell. */
    fun address(c: Context, p: Prefs, url: String): String { val t = token(c); return if (t.isEmpty() || p[P.searchKagiPass]) url else url.replace("?", "?token=" + Uri.encode(t) + "&") }
}
