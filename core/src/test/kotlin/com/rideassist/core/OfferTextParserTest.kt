package com.rideassist.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OfferTextParserTest {
    @Test fun moneyFormats() {
        assertEquals(listOf(1250.0), OfferTextParser.moneyAmounts("Rs 1,250"))
        assertEquals(listOf(350.0), OfferTextParser.moneyAmounts("PKR 350"))
        assertEquals(listOf(99.5), OfferTextParser.moneyAmounts("Rs. 99.50"))
        assertEquals(listOf(350.0), OfferTextParser.moneyAmounts("350 Rs"))
        assertEquals(listOf(500.0), OfferTextParser.moneyAmounts("₨500"))
        assertEquals(listOf(1200000.0), OfferTextParser.moneyAmounts("PKR 1,200,000"))
    }

    @Test fun moneyIgnoresWordsEndingInRs() {
        assertEquals(emptyList(), OfferTextParser.moneyAmounts("Cars 5"))
        assertEquals(listOf(200.0, 50.0), OfferTextParser.moneyAmounts("Rs 200 + Rs 50 tip"))
    }

    @Test fun distances() {
        assertEquals(listOf(1.2), OfferTextParser.distancesKm("1.2 km"))
        assertEquals(listOf(0.3), OfferTextParser.distancesKm("300 m away"))
        assertEquals(listOf(1.5), OfferTextParser.distancesKm("1,5 km"))
        assertEquals(listOf(0.8, 6.4), OfferTextParser.distancesKm("800 m • 6.4 km"))
    }

    @Test fun minutesAreNotDistances() {
        assertEquals(emptyList(), OfferTextParser.distancesKm("5 min"))
        assertEquals(emptyList(), OfferTextParser.distancesKm("12 mins"))
    }

    @Test fun ratings() {
        assertEquals(4.9, OfferTextParser.rating("4.9 ★"))
        assertEquals(4.8, OfferTextParser.rating("★ 4.8"))
        assertEquals(4.7, OfferTextParser.rating("Rating: 4.7"))
        assertNull(OfferTextParser.rating("Rs 350"))
        assertNull(OfferTextParser.rating("9.5 ★"))
    }
}
