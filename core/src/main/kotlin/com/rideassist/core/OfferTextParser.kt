package com.rideassist.core

/**
 * Pulls money, distances and ratings out of free text as shown on ride-offer cards.
 * Handles PKR formats ("Rs 1,250", "PKR 350", "Rs. 99.50", "350 Rs", "₨500") and
 * distances in km or m ("1.2 km", "300 m", "1,5 km"). "5 min" is deliberately NOT a distance.
 */
object OfferTextParser {
    private const val NUM = """\d{1,3}(?:,\d{3})+(?:\.\d+)?|\d+(?:\.\d+)?"""

    // The alphabetic currency forms must not be the tail of a longer word ("Cars 5").
    private const val CUR = """(?:(?<![A-Za-z])(?:PKR|Rs\.?)|₨)"""

    private val moneyAfter = Regex("""$CUR\s*($NUM)""", RegexOption.IGNORE_CASE)
    private val moneyBefore = Regex("""($NUM)\s*$CUR(?![A-Za-z])""", RegexOption.IGNORE_CASE)

    private val distance = Regex(
        """(?<![\d.,])(\d+(?:[.,]\d+)?)\s*(km|m)(?![A-Za-z])""",
        RegexOption.IGNORE_CASE,
    )

    private val ratingBefore = Regex("""(?<![\d.,])([1-5](?:[.,]\d{1,2})?)\s*[★⭐]""")
    private val ratingAfter = Regex("""[★⭐]\s*([1-5](?:[.,]\d{1,2})?)""")
    private val ratingWord = Regex("""rating\D{0,3}([1-5](?:[.,]\d{1,2})?)""", RegexOption.IGNORE_CASE)

    private val thousands = Regex("""\d{1,3}(,\d{3})+(\.\d+)?""")

    /** All money amounts in order of appearance. */
    fun moneyAmounts(text: String): List<Double> {
        val found = mutableListOf<Pair<IntRange, Double>>()
        for (m in moneyAfter.findAll(text)) toMoney(m.groupValues[1])?.let { found += m.range to it }
        for (m in moneyBefore.findAll(text)) toMoney(m.groupValues[1])?.let { found += m.range to it }
        found.sortBy { it.first.first }

        val out = mutableListOf<Double>()
        var lastEnd = -1
        for ((range, value) in found) {
            if (range.first > lastEnd) {
                out += value
                lastEnd = range.last
            }
        }
        return out
    }

    /** All distances, converted to kilometres, in order of appearance. */
    fun distancesKm(text: String): List<Double> =
        distance.findAll(text).mapNotNull { m ->
            val n = decimal(m.groupValues[1]) ?: return@mapNotNull null
            if (m.groupValues[2].equals("m", ignoreCase = true)) n / 1000.0 else n
        }.toList()

    /** First plausible 1.0–5.0 rating ("4.9 ★", "★ 4.8", "Rating: 4.7"). */
    fun rating(text: String): Double? {
        for (re in listOf(ratingBefore, ratingAfter, ratingWord)) {
            val m = re.find(text) ?: continue
            val v = decimal(m.groupValues[1]) ?: continue
            if (v in 1.0..5.0) return v
        }
        return null
    }

    private fun toMoney(s: String): Double? = s.replace(",", "").toDoubleOrNull()

    /** "1,250" is one thousand two hundred fifty; "1,5" is one and a half. */
    private fun decimal(s: String): Double? =
        if (thousands.matches(s)) s.replace(",", "").toDoubleOrNull()
        else s.replace(',', '.').toDoubleOrNull()
}
