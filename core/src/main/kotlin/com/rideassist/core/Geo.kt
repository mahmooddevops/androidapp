package com.rideassist.core

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

object Geo {
    private const val EARTH_RADIUS_KM = 6371.0088

    fun distanceKm(a: GeoPoint, b: GeoPoint): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).pow(2)
        return 2 * EARTH_RADIUS_KM * asin(sqrt(h))
    }

    fun contains(zone: Zone, p: GeoPoint): Boolean = when (zone) {
        is Zone.Circle -> distanceKm(zone.center, p) <= zone.radiusKm
        is Zone.Polygon -> pointInPolygon(zone.points, p)
    }

    /** Ray casting; x = longitude, y = latitude. Fine for city-sized polygons. */
    fun pointInPolygon(poly: List<GeoPoint>, p: GeoPoint): Boolean {
        if (poly.size < 3) return false
        var inside = false
        var j = poly.size - 1
        for (i in poly.indices) {
            val a = poly[i]
            val b = poly[j]
            val crosses = (a.lat > p.lat) != (b.lat > p.lat) &&
                p.lon < (b.lon - a.lon) * (p.lat - a.lat) / (b.lat - a.lat) + a.lon
            if (crosses) inside = !inside
            j = i
        }
        return inside
    }
}
