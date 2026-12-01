package com.rideassist.core

import com.rideassist.core.adapters.AdapterRegistry
import com.rideassist.core.adapters.HeuristicAdapter
import com.rideassist.core.adapters.IndriveAdapter
import com.rideassist.core.adapters.JeenyAdapter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AdapterTest {
    private fun fixture(name: String) =
        checkNotNull(javaClass.getResource("/$name")) { "missing fixture $name" }.readText()

    @Test fun parsesTwoSyntheticCards() {
        val taps = mutableListOf<String>()
        val root = UiAutomatorXml.parse(fixture("synthetic/two_offers.xml")) { node -> taps += node.bounds.orEmpty(); true }
        val offers = HeuristicAdapter("t", "T", "x.y", verified = false).findOffers(root)

        assertEquals(2, offers.size)
        val a = offers[0].offer
        assertEquals(650.0, a.fare)
        assertEquals(0.8, a.pickupDistanceKm)
        assertEquals(6.4, a.tripDistanceKm)
        assertEquals(4.9, a.rating)
        assertEquals(650.0 / 6.4, a.farePerKm!!, 1e-9)
        assertTrue(a.isFullyParsed)

        val b = offers[1].offer
        assertEquals(180.0, b.fare)
        assertEquals(3.2, b.pickupDistanceKm)
        assertEquals(1.1, b.tripDistanceKm)
        assertNull(b.rating)
    }

    @Test fun acceptLabelIsNotPartOfCardText() {
        val root = UiAutomatorXml.parse(fixture("synthetic/two_offers.xml"))
        val o = HeuristicAdapter("t", "T", "x.y", false).findOffers(root)[0].offer
        assertFalse(o.textLines.any { it.equals("Accept", ignoreCase = true) })
    }

    @Test fun tapsTheRightButton() {
        val taps = mutableListOf<String>()
        val root = UiAutomatorXml.parse(fixture("synthetic/two_offers.xml")) { node -> taps += node.bounds.orEmpty(); true }
        val offers = HeuristicAdapter("t", "T", "x.y", false).findOffers(root)
        assertTrue(offers[1].perform())
        assertEquals(listOf("[0,1200][1080,1300]"), taps)
    }

    @Test fun noCardsOnUnrelatedScreen() {
        val xml = """<hierarchy><node class="a" text="Settings" clickable="false" bounds="[0,0][1,1]"/></hierarchy>"""
        assertTrue(HeuristicAdapter("t", "T", "x.y", false).findOffers(UiAutomatorXml.parse(xml)).isEmpty())
    }

    @Test fun acceptedTextIsNotAButton() {
        val xml = """<hierarchy><node class="g" text="" clickable="false" bounds="[0,0][1,1]">
            <node class="t" text="Rs 400" clickable="false" bounds="[0,0][1,1]"/>
            <node class="t" text="Accepted" clickable="true" bounds="[0,0][1,1]"/></node></hierarchy>"""
        assertTrue(HeuristicAdapter("t", "T", "x.y", false).findOffers(UiAutomatorXml.parse(xml)).isEmpty())
    }

    @Test fun onlyAdaptersTestedAgainstRealDumpsAreVerified() {
        assertTrue(IndriveAdapter().verified) // IndriveAdapterTest runs against real 5.186.0 dumps
        assertFalse(JeenyAdapter().verified) // no real Jeeny dumps yet
    }

    @Test fun registryRoutesByPackageAndIgnoresUnknown() {
        val indrive = IndriveAdapter()
        val jeeny = JeenyAdapter("com.example.jeeny")
        val reg = AdapterRegistry(listOf(indrive, jeeny))
        assertSame(indrive, reg.forPackage("sinet.startup.inDriver"))
        assertSame(jeeny, reg.forPackage("com.example.jeeny"))
        assertNull(reg.forPackage("com.whatsapp"))
        assertNull(reg.forPackage(null))
    }

    @Test fun adapterWithBlankPackageIsNotRegistered() {
        val reg = AdapterRegistry(listOf(JeenyAdapter()))
        assertTrue(reg.packages.isEmpty())
        assertNull(reg.forPackage(""))
    }

    @Test fun nearlyEmptyScreenIsDetected() {
        val root = UiAutomatorXml.parse("""<hierarchy><node class="v" text="" content-desc="" bounds="[0,0][1,1]"/></hierarchy>""")
        assertEquals(0, UiAutomatorXml.labelledNodeCount(root))
    }
}
