package com.rideassist.core

import com.rideassist.core.adapters.IndriveAdapter
import com.rideassist.core.adapters.JeenyAdapter
import com.rideassist.core.adapters.RideAppAdapter
import java.io.File
import kotlin.system.exitProcess

/**
 * Laptop-side checker. Shows exactly what the adapter reads from a real uiautomator dump, before
 * you ever install anything on the phone:
 *
 *   ./gradlew :core:run --args="indrive fixtures/indrive/offer1.xml"
 */
fun main(args: Array<String>) {
    if (args.size < 2) {
        System.err.println("usage: DumpCheck <indrive|jeeny> <dump.xml> [more dumps...]")
        exitProcess(2)
    }
    val adapter: RideAppAdapter = when (args[0].lowercase()) {
        "indrive" -> IndriveAdapter()
        "jeeny" -> JeenyAdapter("jeeny.placeholder")
        else -> {
            System.err.println("unknown app '${args[0]}'")
            exitProcess(2)
        }
    }
    for (path in args.drop(1)) {
        println("== $path")
        val root = UiAutomatorXml.parse(File(path).readText())
        val labelled = UiAutomatorXml.labelledNodeCount(root)
        println("labelled nodes: $labelled")
        if (labelled < 5) {
            println("WARNING: almost no text on this screen. The app may block screen reading here; stop and do not work around it.")
            continue
        }
        val offers = adapter.findOffers(root)
        if (offers.isEmpty()) println("no offer cards found")
        offers.forEachIndexed { i, f ->
            val o = f.offer
            println("offer #${i + 1} [${f.stage}]: fare=${o.fare} pickupKm=${o.pickupDistanceKm} tripKm=${o.tripDistanceKm} rating=${o.rating} fare/km=${o.farePerKm}")
            println("   pickup: ${o.pickupText}")
            println("   destination: ${o.destinationText}")
            println("   text: ${o.rawText}")
            o.warning?.let { println("   WARNING: $it") }
        }
    }
}
