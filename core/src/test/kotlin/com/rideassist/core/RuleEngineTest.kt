package com.rideassist.core

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class RuleEngineTest {
    private val engine = RuleEngine()
    // Monday 2026-11-30 12:00
    private val noon = LocalDateTime.of(2026, 11, 30, 12, 0)

    private fun offer(
        fare: Double? = 500.0, pickup: Double? = 1.0, trip: Double? = 5.0,
        rating: Double? = 4.8, lines: List<String> = listOf("Rs 500", "Gulberg", "DHA"),
    ) = ParsedOffer("t", fare, pickup, trip, rating, lines)

    private fun ctx(
        now: LocalDateTime = noon, loc: GeoPoint? = null, accepts: Int = 0,
        last: Long? = null, nowMs: Long = 1_000_000,
    ) = EvalContext(now, loc, accepts, last, nowMs)

    private fun profile(block: RideProfile.() -> RideProfile = { this }) = RideProfile("t").block()

    private fun skipRule(d: Decision): String = assertIs<Decision.Skip>(d).rule

    @Test fun acceptsWhenNoRules() = assertEquals(Decision.Accept, engine.evaluate(offer(), profile(), ctx()))

    @Test fun minFare() {
        val p = profile { copy(minFare = 400.0) }
        assertEquals(Decision.Accept, engine.evaluate(offer(fare = 400.0), p, ctx()))
        assertEquals("min_fare", skipRule(engine.evaluate(offer(fare = 399.0), p, ctx())))
    }

    @Test fun minFarePerKm() {
        val p = profile { copy(minFarePerKm = 80.0) }
        assertEquals(Decision.Accept, engine.evaluate(offer(fare = 500.0, trip = 5.0), p, ctx())) // 100/km
        assertEquals("min_fare_per_km", skipRule(engine.evaluate(offer(fare = 300.0, trip = 5.0), p, ctx())))
    }

    @Test fun distanceBounds() {
        val p = profile { copy(maxPickupKm = 2.0, minTripKm = 2.0, maxTripKm = 10.0) }
        assertEquals("max_pickup", skipRule(engine.evaluate(offer(pickup = 2.5), p, ctx())))
        assertEquals("min_trip", skipRule(engine.evaluate(offer(trip = 1.0), p, ctx())))
        assertEquals("max_trip", skipRule(engine.evaluate(offer(trip = 12.0), p, ctx())))
        assertEquals(Decision.Accept, engine.evaluate(offer(), p, ctx()))
    }

    @Test fun minRating() {
        val p = profile { copy(minRating = 4.5) }
        assertEquals("min_rating", skipRule(engine.evaluate(offer(rating = 4.2), p, ctx())))
    }

    /** The key safety property: a configured rule + an unreadable value must never accept. */
    @Test fun unreadableValuesAreSkippedNotAccepted() {
        assertEquals("unreadable", skipRule(engine.evaluate(offer(fare = null), profile { copy(minFare = 1.0) }, ctx())))
        assertEquals("unreadable", skipRule(engine.evaluate(offer(pickup = null), profile { copy(maxPickupKm = 5.0) }, ctx())))
        assertEquals("unreadable", skipRule(engine.evaluate(offer(trip = null), profile { copy(minFarePerKm = 1.0) }, ctx())))
        assertEquals("unreadable", skipRule(engine.evaluate(offer(rating = null), profile { copy(minRating = 4.0) }, ctx())))
    }

    @Test fun unconfiguredRulesIgnoreUnreadableValues() {
        assertEquals(Decision.Accept, engine.evaluate(offer(rating = null, pickup = null), profile(), ctx()))
    }

    @Test fun keywords() {
        val block = profile { copy(blockKeywords = listOf("airport")) }
        assertEquals("block_keyword", skipRule(engine.evaluate(offer(lines = listOf("Rs 900", "Airport road")), block, ctx())))
        val allow = profile { copy(allowKeywords = listOf("gulberg", "dha")) }
        assertEquals(Decision.Accept, engine.evaluate(offer(lines = listOf("Rs 500", "to DHA Phase 5")), allow, ctx()))
        assertEquals("allow_keyword", skipRule(engine.evaluate(offer(lines = listOf("Rs 500", "Saddar")), allow, ctx())))
    }

    @Test fun sessionCapAndCooldown() {
        val p = profile { copy(maxAcceptsPerSession = 2, cooldownSeconds = 60) }
        assertEquals("session_cap", skipRule(engine.evaluate(offer(), p, ctx(accepts = 2))))
        // accepted 30 s ago -> 30 s left
        assertEquals("cooldown", skipRule(engine.evaluate(offer(), p, ctx(last = 970_000, nowMs = 1_000_000))))
        assertEquals(Decision.Accept, engine.evaluate(offer(), p, ctx(last = 900_000, nowMs = 1_000_000)))
    }

    @Test fun scheduleWindows() {
        val weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY)
        val day = profile { copy(schedule = listOf(TimeWindow(weekdays, LocalTime.of(9, 0), LocalTime.of(17, 0)))) }
        assertEquals(Decision.Accept, engine.evaluate(offer(), day, ctx()))
        assertEquals("schedule", skipRule(engine.evaluate(offer(), day, ctx(now = noon.withHour(18)))))
        assertEquals("schedule", skipRule(engine.evaluate(offer(), day, ctx(now = noon.plusDays(2)))))
    }

    @Test fun overnightScheduleBelongsToStartDay() {
        val w = listOf(TimeWindow(setOf(DayOfWeek.FRIDAY), LocalTime.of(22, 0), LocalTime.of(3, 0)))
        val friNight = LocalDateTime.of(2026, 12, 4, 23, 0)
        val satEarly = LocalDateTime.of(2026, 12, 5, 2, 0)
        val satNight = LocalDateTime.of(2026, 12, 5, 23, 0)
        assertTrue(Schedule.isActive(w, friNight))
        assertTrue(Schedule.isActive(w, satEarly))
        assertTrue(!Schedule.isActive(w, satNight))
    }

    @Test fun driverZone() {
        val lahore = GeoPoint(31.5204, 74.3587)
        val p = profile { copy(driverZones = listOf(Zone.Circle(lahore, 5.0))) }
        assertEquals("zone", skipRule(engine.evaluate(offer(), p, ctx(loc = null))))
        assertEquals(Decision.Accept, engine.evaluate(offer(), p, ctx(loc = GeoPoint(31.53, 74.36))))
        assertEquals("zone", skipRule(engine.evaluate(offer(), p, ctx(loc = GeoPoint(33.68, 73.05))))) // Islamabad
    }
}
