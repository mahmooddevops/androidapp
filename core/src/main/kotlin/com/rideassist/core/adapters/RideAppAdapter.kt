package com.rideassist.core.adapters

import com.rideassist.core.ParsedOffer
import com.rideassist.core.UiNode

/**
 * What tapping a [FoundOffer] does. Some apps accept straight from the list; inDrive does not:
 * the list only OPENS an offer, and the Accept button lives on the details screen.
 */
enum class OfferStage { LIST_OPEN, DETAIL_ACCEPT }

/** One offer found on screen: what was read from it, and the control to tap for [stage]. */
class FoundOffer(val offer: ParsedOffer, val stage: OfferStage, private val target: UiNode) {
    fun perform(): Boolean = target.click()
}

/**
 * Everything that is specific to one ride app lives behind this interface. The rule engine and
 * the Android service never know which app they are looking at.
 */
interface RideAppAdapter {
    /** Short stable id, e.g. "indrive". Used for profiles, logs and CSV. */
    val appId: String
    val displayName: String
    val packageName: String

    /**
     * Live tapping is refused while this is false. It is set to true only for an app whose parser
     * tests pass against real uiautomator dumps (see README, "Making an adapter live").
     */
    val verified: Boolean

    /** Shown under the app's settings: what this app can and cannot be filtered on. */
    val notes: String get() = ""

    fun findOffers(root: UiNode): List<FoundOffer>
}
