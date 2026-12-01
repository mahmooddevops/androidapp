package com.rideassist.core

import java.time.DayOfWeek
import java.time.LocalTime

data class GeoPoint(val lat: Double, val lon: Double)

/** A region used to restrict where the DRIVER must be for auto-accept to be active. */
sealed interface Zone {
    data class Circle(val center: GeoPoint, val radiusKm: Double) : Zone
    data class Polygon(val points: List<GeoPoint>) : Zone
}

/**
 * Active window. If [end] is before [start] the window runs overnight, and the
 * day set refers to the day the window STARTS on.
 */
data class TimeWindow(val days: Set<DayOfWeek>, val start: LocalTime, val end: LocalTime)

/** What the adapter managed to read from one offer card on screen. Null = could not be read. */
data class ParsedOffer(
    val appId: String,
    val fare: Double?,
    val pickupDistanceKm: Double?,
    val tripDistanceKm: Double?,
    val rating: Double?,
    /** Every text line found on the card (excluding the accept button), in screen order. */
    val textLines: List<String>,
    /** Pickup / destination address text when the app shows them as separate fields. */
    val pickupText: String? = null,
    val destinationText: String? = null,
    /** Set by an adapter when something on screen looked inconsistent; the rule engine then skips the offer. */
    val warning: String? = null,
) {
    val rawText: String get() = textLines.joinToString(" | ")

    val farePerKm: Double?
        get() = if (fare != null && tripDistanceKm != null && tripDistanceKm > 0.0) fare / tripDistanceKm else null

    /** True when the three core numbers were all read (needed before live tapping is trusted). */
    val isFullyParsed: Boolean
        get() = fare != null && pickupDistanceKm != null && tripDistanceKm != null

    /** Stable id used to avoid re-logging the same card on every accessibility event. */
    val fingerprint: String
        get() = listOf(appId, fare, pickupDistanceKm, tripDistanceKm, rating, pickupText, destinationText, textLines.take(8))
            .joinToString("|")
}

/** User rules for one ride app. Every numeric rule is optional (null = not enforced). */
data class RideProfile(
    val appId: String,
    val packageName: String = "",
    val enabled: Boolean = false,
    /** Must be explicitly switched on; with false the app only logs "would accept". */
    val liveTapping: Boolean = false,
    val minFare: Double? = null,
    val minFarePerKm: Double? = null,
    val maxPickupKm: Double? = null,
    val minTripKm: Double? = null,
    val maxTripKm: Double? = null,
    val minRating: Double? = null,
    /** If non-empty, the card text must contain at least one of these (case-insensitive). */
    val allowKeywords: List<String> = emptyList(),
    /** If the card text contains any of these, the offer is skipped. */
    val blockKeywords: List<String> = emptyList(),
    /** Same idea, but matched only against the pickup address / the destination address. */
    val allowPickupKeywords: List<String> = emptyList(),
    val blockPickupKeywords: List<String> = emptyList(),
    val allowDestinationKeywords: List<String> = emptyList(),
    val blockDestinationKeywords: List<String> = emptyList(),
    /** If non-empty, the driver's GPS position must be inside at least one zone. */
    val driverZones: List<Zone> = emptyList(),
    /** If non-empty, auto-accept only runs inside one of these windows. */
    val schedule: List<TimeWindow> = emptyList(),
    val maxAcceptsPerSession: Int = 5,
    val cooldownSeconds: Int = 60,
)
