package com.rideassist.core

import java.time.LocalDateTime
import java.util.Locale

sealed interface Decision {
    data object Accept : Decision

    /** [rule] is a short stable id (shown in the log / CSV), [detail] is human readable. */
    data class Skip(val rule: String, val detail: String) : Decision
}

data class EvalContext(
    /** Local wall-clock time of the driver. */
    val now: LocalDateTime,
    val driverLocation: GeoPoint?,
    val acceptsThisSession: Int,
    val lastAcceptEpochMs: Long?,
    val nowEpochMs: Long,
)

object Schedule {
    fun isActive(windows: List<TimeWindow>, now: LocalDateTime): Boolean {
        if (windows.isEmpty()) return true
        val day = now.dayOfWeek
        val t = now.toLocalTime()
        return windows.any { w ->
            when {
                w.start == w.end -> day in w.days // whole day
                w.start < w.end -> day in w.days && t >= w.start && t < w.end
                else -> (day in w.days && t >= w.start) || (day.minus(1) in w.days && t < w.end)
            }
        }
    }
}

/**
 * Pure decision logic, independent of Android. Safety first: if a rule is configured but the
 * value it needs could not be read from the screen, the offer is SKIPPED, never accepted.
 */
class RuleEngine {

    fun evaluate(offer: ParsedOffer, p: RideProfile, ctx: EvalContext): Decision {
        offer.warning?.let { return Decision.Skip("parse_warning", it) }
        if (ctx.acceptsThisSession >= p.maxAcceptsPerSession) {
            return Decision.Skip("session_cap", "reached ${p.maxAcceptsPerSession} accepts this session")
        }
        ctx.lastAcceptEpochMs?.let { last ->
            val leftMs = p.cooldownSeconds * 1000L - (ctx.nowEpochMs - last)
            if (leftMs > 0) return Decision.Skip("cooldown", "${(leftMs + 999) / 1000}s of cooldown left")
        }
        if (!Schedule.isActive(p.schedule, ctx.now)) {
            return Decision.Skip("schedule", "outside the active time windows")
        }
        if (p.driverZones.isNotEmpty()) {
            val loc = ctx.driverLocation ?: return Decision.Skip("zone", "driver location unknown")
            if (p.driverZones.none { Geo.contains(it, loc) }) {
                return Decision.Skip("zone", "driver is outside the allowed zones")
            }
        }

        val text = offer.rawText.lowercase(Locale.ROOT)
        p.blockKeywords.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.forEach { k ->
            if (text.contains(k)) return Decision.Skip("block_keyword", "card contains blocked word '$k'")
        }
        val allow = p.allowKeywords.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }
        if (allow.isNotEmpty() && allow.none { text.contains(it) }) {
            return Decision.Skip("allow_keyword", "card contains none of the allowed words")
        }
        addressRules("pickup", offer.pickupText, p.allowPickupKeywords, p.blockPickupKeywords)?.let { return it }
        addressRules("destination", offer.destinationText, p.allowDestinationKeywords, p.blockDestinationKeywords)?.let { return it }

        p.minFare?.let { min ->
            val fare = offer.fare ?: return unreadable("fare")
            if (fare < min) return Decision.Skip("min_fare", "fare ${n(fare)} < ${n(min)}")
        }
        p.minFarePerKm?.let { min ->
            val perKm = offer.farePerKm ?: return unreadable("fare or trip distance")
            if (perKm < min) return Decision.Skip("min_fare_per_km", "${n(perKm)}/km < ${n(min)}/km")
        }
        p.maxPickupKm?.let { max ->
            val d = offer.pickupDistanceKm ?: return unreadable("pickup distance")
            if (d > max) return Decision.Skip("max_pickup", "pickup ${n(d)} km > ${n(max)} km")
        }
        p.minTripKm?.let { min ->
            val d = offer.tripDistanceKm ?: return unreadable("trip distance")
            if (d < min) return Decision.Skip("min_trip", "trip ${n(d)} km < ${n(min)} km")
        }
        p.maxTripKm?.let { max ->
            val d = offer.tripDistanceKm ?: return unreadable("trip distance")
            if (d > max) return Decision.Skip("max_trip", "trip ${n(d)} km > ${n(max)} km")
        }
        p.minRating?.let { min ->
            val r = offer.rating ?: return unreadable("passenger rating")
            if (r < min) return Decision.Skip("min_rating", "rating ${n(r)} < ${n(min)}")
        }
        return Decision.Accept
    }

    /** Keyword rules for one address. A configured rule with an unreadable address skips the offer. */
    private fun addressRules(what: String, address: String?, allow: List<String>, block: List<String>): Decision.Skip? {
        val a = clean(allow)
        val b = clean(block)
        if (a.isEmpty() && b.isEmpty()) return null
        if (address == null) return Decision.Skip("unreadable", "could not read the $what address from the screen")
        val t = address.lowercase(Locale.ROOT)
        b.firstOrNull { t.contains(it) }?.let { return Decision.Skip("block_$what", "$what address contains blocked word '$it'") }
        if (a.isNotEmpty() && a.none { t.contains(it) }) {
            return Decision.Skip("allow_$what", "$what address contains none of the allowed words")
        }
        return null
    }

    private fun clean(words: List<String>) = words.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }

    private fun unreadable(what: String) = Decision.Skip("unreadable", "could not read $what from the screen")

    private fun n(x: Double): String =
        String.format(Locale.ROOT, "%.2f", x).trimEnd('0').trimEnd('.')
}
