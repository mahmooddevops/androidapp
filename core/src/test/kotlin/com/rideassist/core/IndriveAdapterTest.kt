package com.rideassist.core

import com.rideassist.core.adapters.IndriveAdapter
import com.rideassist.core.adapters.OfferStage
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Runs against REAL uiautomator dumps from inDrive 5.186.0 (fixtures/indrive, passenger names and
 * house numbers replaced). If an inDrive update breaks the adapter, these are the tests that fail.
 */
class IndriveAdapterTest {
    private fun xml(name: String) = checkNotNull(javaClass.getResource("/indrive/$name")) { "missing fixture $name" }.readText()
    private val feed get() = xml("feed_v5_186_0.xml")
    private val details get() = xml("offer_details_v5_186_0.xml")
    private val adapter = IndriveAdapter()
    private val engine = RuleEngine()
    private val ctx = EvalContext(LocalDateTime.of(2026, 12, 1, 12, 0), null, 0, null, 1_000_000)

    private fun skipRule(d: Decision) = assertIs<Decision.Skip>(d).rule

    // ---- feed ---------------------------------------------------------------------------

    @Test fun feedYieldsFourCardsAndIgnoresTheBalanceBanner() {
        val offers = adapter.findOffers(UiAutomatorXml.parse(feed))
        assertEquals(4, offers.size)
        assertTrue(offers.all { it.stage == OfferStage.LIST_OPEN })
    }

    @Test fun feedCardValues() {
        val o = adapter.findOffers(UiAutomatorXml.parse(feed)).map { it.offer }

        assertEquals(387.0, o[0].fare)
        assertEquals(2.8, o[0].pickupDistanceKm)
        assertNull(o[0].tripDistanceKm)
        assertEquals(4.83, o[0].rating)
        assertEquals("Plot 1 (Green Town, Sector D 2 Block 5)", o[0].pickupText)
        assertEquals("KFC | Link Road (G, Model, Block G Town, Lahore)", o[0].destinationText)
        assertTrue("JazzCash" in o[0].textLines && "Mini" in o[0].textLines)

        assertEquals(listOf(322.0, 495.0, 503.0), o.drop(1).map { it.fare })
        assertEquals(listOf(4.2, 5.3, 5.9), o.drop(1).map { it.pickupDistanceKm })
        assertEquals(listOf(4.56, 4.87, 4.73), o.drop(1).map { it.rating })
    }

    @Test fun cardScrolledPartlyOutOfViewHasNoDestination() {
        val last = adapter.findOffers(UiAutomatorXml.parse(feed)).last().offer
        assertEquals(503.0, last.fare)
        assertTrue(last.pickupText!!.startsWith("Innovative Saudia"))
        assertNull(last.destinationText)
    }

    @Test fun passengerNamesAndTimeAgoAreNotInTheCardText() {
        adapter.findOffers(UiAutomatorXml.parse(feed)).forEach { f ->
            assertFalse(f.offer.textLines.any { it.startsWith("Passenger") || it.endsWith("min.") })
        }
    }

    @Test fun tappingAFeedOfferOpensThatCardOnly() {
        val clicked = mutableListOf<String?>()
        val offers = adapter.findOffers(UiAutomatorXml.parse(feed) { n -> clicked += n.bounds; true })
        assertTrue(offers[1].perform())
        assertEquals(listOf<String?>("[0,924][1080,1462]"), clicked)
    }

    // ---- details ------------------------------------------------------------------------

    @Test fun detailsScreenParsedAsAcceptStage() {
        val found = adapter.findOffers(UiAutomatorXml.parse(details))
        assertEquals(1, found.size)
        val f = found.single()
        assertEquals(OfferStage.DETAIL_ACCEPT, f.stage)
        assertEquals(420.0, f.offer.fare)
        assertEquals(1.2, f.offer.pickupDistanceKm)
        assertEquals(4.67, f.offer.rating)
        assertTrue(f.offer.pickupText!!.startsWith("PSO Petrol Pump"))
        assertTrue(f.offer.destinationText!!.startsWith("Daewoo Express"))
        assertNull(f.offer.warning)
    }

    @Test fun acceptTapsOnlyTheAcceptButtonNeverABidOrClose() {
        val clicked = mutableListOf<String?>()
        val f = adapter.findOffers(UiAutomatorXml.parse(details) { n -> clicked += n.bounds; true }).single()
        assertTrue(f.perform())
        assertEquals(listOf<String?>("[44,1569][1036,1723]"), clicked) // "Accept for Rs420"
        val forbidden = listOf("[44,1892][329,2046]", "[351,1892][638,2046]", "[660,1892][945,2046]", "[44,2090][1036,2244]")
        assertTrue(clicked.none { it in forbidden })
    }

    @Test fun priceMismatchBetweenButtonAndScreenIsFlaggedAndSkipped() {
        val tampered = details.replace("Accept for Rs420", "Accept for Rs999")
        val offer = adapter.findOffers(UiAutomatorXml.parse(tampered)).single().offer
        assertNotNull(offer.warning)
        assertEquals("parse_warning", skipRule(engine.evaluate(offer, RideProfile("indrive"), ctx)))
    }

    @Test fun unreadableAcceptLabelIsFlagged() {
        val odd = details.replace("Accept for Rs420", "Accept")
        assertNotNull(adapter.findOffers(UiAutomatorXml.parse(odd)).single().offer.warning)
    }

    @Test fun otherScreensYieldNothing() {
        val settings = """<hierarchy><node class="a" text="Settings" resource-id="x:id/title" bounds="[0,0][1,1]"/></hierarchy>"""
        assertTrue(adapter.findOffers(UiAutomatorXml.parse(settings)).isEmpty())
    }

    // ---- rules on the real data ---------------------------------------------------------

    @Test fun minFareAndPickupDistanceOnTheFeed() {
        val offers = adapter.findOffers(UiAutomatorXml.parse(feed)).map { it.offer }
        fun rules(p: RideProfile) = offers.map { (engine.evaluate(it, p, ctx) as? Decision.Skip)?.rule }

        assertEquals(listOf("min_fare", "min_fare", null, null), rules(RideProfile("indrive", minFare = 400.0, maxPickupKm = 6.0)))
        assertEquals(
            listOf("min_fare", "min_fare", "max_pickup", "max_pickup"),
            rules(RideProfile("indrive", minFare = 400.0, maxPickupKm = 5.0)),
        )
    }

    @Test fun ratingRule() {
        val offers = adapter.findOffers(UiAutomatorXml.parse(feed)).map { it.offer }
        val rules = offers.map { (engine.evaluate(it, RideProfile("indrive", minRating = 4.6), ctx) as? Decision.Skip)?.rule }
        // ratings are 4.83, 4.56, 4.87, 4.73 -> only the second is below 4.6
        assertEquals(listOf(null, "min_rating", null, null), rules)
    }

    @Test fun farePerKmAndTripDistanceCannotBeEvaluatedSoTheySkipEverything() {
        val offers = adapter.findOffers(UiAutomatorXml.parse(feed)).map { it.offer }
        assertTrue(offers.all { skipRule(engine.evaluate(it, RideProfile("indrive", minFarePerKm = 50.0), ctx)) == "unreadable" })
        assertTrue(offers.all { skipRule(engine.evaluate(it, RideProfile("indrive", maxTripKm = 20.0), ctx)) == "unreadable" })
    }

    @Test fun pickupAndDestinationAddressRules() {
        val d = adapter.findOffers(UiAutomatorXml.parse(details)).single().offer // pickup in Township, going to Thokar
        assertEquals(Decision.Accept, engine.evaluate(d, RideProfile("indrive", allowPickupKeywords = listOf("township")), ctx))
        assertEquals("allow_pickup", skipRule(engine.evaluate(d, RideProfile("indrive", allowPickupKeywords = listOf("johar town")), ctx)))
        assertEquals("block_destination", skipRule(engine.evaluate(d, RideProfile("indrive", blockDestinationKeywords = listOf("thokar")), ctx)))
        assertEquals("block_pickup", skipRule(engine.evaluate(d, RideProfile("indrive", blockPickupKeywords = listOf("petrol pump")), ctx)))
    }

    @Test fun destinationRuleOnACardWithNoVisibleDestinationSkips() {
        val last = adapter.findOffers(UiAutomatorXml.parse(feed)).last().offer
        assertEquals("unreadable", skipRule(engine.evaluate(last, RideProfile("indrive", blockDestinationKeywords = listOf("airport")), ctx)))
    }

    @Test fun endToEndDetailsOfferPassesAllRealisticRules() {
        val d = adapter.findOffers(UiAutomatorXml.parse(details)).single().offer
        val p = RideProfile("indrive", minFare = 400.0, maxPickupKm = 2.0, minRating = 4.5, allowPickupKeywords = listOf("township", "johar town"))
        assertEquals(Decision.Accept, engine.evaluate(d, p, ctx))
    }
}
