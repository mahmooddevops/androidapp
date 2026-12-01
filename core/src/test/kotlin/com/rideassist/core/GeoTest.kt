package com.rideassist.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GeoTest {
    @Test fun haversineLahoreToIslamabad() {
        val d = Geo.distanceKm(GeoPoint(31.5204, 74.3587), GeoPoint(33.6844, 73.0479))
        assertEquals(268.0, d, 8.0)
    }

    @Test fun polygon() {
        val square = listOf(GeoPoint(0.0, 0.0), GeoPoint(0.0, 1.0), GeoPoint(1.0, 1.0), GeoPoint(1.0, 0.0))
        assertTrue(Geo.pointInPolygon(square, GeoPoint(0.5, 0.5)))
        assertFalse(Geo.pointInPolygon(square, GeoPoint(1.5, 0.5)))
        assertFalse(Geo.pointInPolygon(listOf(GeoPoint(0.0, 0.0), GeoPoint(1.0, 1.0)), GeoPoint(0.5, 0.5)))
    }
}
