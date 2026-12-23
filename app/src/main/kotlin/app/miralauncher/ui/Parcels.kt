package app.miralauncher.ui

/** Recognises parcel tracking numbers. Only kinds with a check digit, so that ordinary numbers are left alone. */
object Parcels {
    /** Carrier and the address of its tracking page, or null. */
    fun find(text: String): Pair<String, String>? {
        val n = text.filterNot { it == ' ' || it == '-' }.uppercase()
        return when {
            Regex("1Z[0-9A-Z]{16}").matches(n) && ups(n) -> "UPS" to "https://www.ups.com/track?tracknum=$n"
            Regex("[A-Z]{2}\\d{9}[A-Z]{2}").matches(n) && post(n) -> "17TRACK" to "https://t.17track.net/en#nums=$n"
            Regex("9[1-5]\\d{20}").matches(n) && mod10(n) -> "USPS" to "https://tools.usps.com/go/TrackConfirmAction?tLabels=$n"
            Regex("\\d{12}").matches(n) && fedex(n) -> "FedEx" to "https://www.fedex.com/fedextrack/?trknbr=$n"
            Regex("J?JD\\d{16,18}").matches(n) -> "DHL" to "https://www.dhl.com/global-en/home/tracking.html?tracking-id=$n"
            else -> null
        }
    }

    private fun ups(n: String): Boolean {
        val v = n.substring(2, 17).mapIndexed { i, c -> (if (c.isDigit()) c - '0' else (c - 'A' + 2) % 10) * if (i % 2 == 1) 2 else 1 }.sum()
        return n.last() == '0' + (10 - v % 10) % 10
    }

    /** International post, such as RA123456785GB. */
    private fun post(n: String): Boolean {
        val v = 11 - listOf(8, 6, 4, 2, 3, 5, 9, 7).mapIndexed { i, w -> w * (n[i + 2] - '0') }.sum() % 11
        return n[10] - '0' == when (v) { 10 -> 0; 11 -> 5; else -> v }
    }

    private fun mod10(n: String): Boolean = n.dropLast(1).reversed().mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 3 else 1 }.sum().let { (10 - it % 10) % 10 == n.last() - '0' }
    private fun fedex(n: String): Boolean = n.take(11).mapIndexed { i, c -> (c - '0') * listOf(3, 1, 7)[i % 3] }.sum() % 11 % 10 == n.last() - '0'
}
