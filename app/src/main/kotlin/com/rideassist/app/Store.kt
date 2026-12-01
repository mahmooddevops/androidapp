package com.rideassist.app

import android.content.Context
import android.content.SharedPreferences
import com.rideassist.core.GeoPoint
import com.rideassist.core.RideProfile
import com.rideassist.core.TimeWindow
import com.rideassist.core.Zone
import com.rideassist.core.adapters.AdapterRegistry
import com.rideassist.core.adapters.IndriveAdapter
import com.rideassist.core.adapters.JeenyAdapter
import java.time.DayOfWeek
import java.time.LocalTime

/**
 * All settings live in SharedPreferences as plain strings (one key per field per app), which is
 * what the form edits. [profile] turns them into the typed [RideProfile] the rule engine uses.
 */
class Store(context: Context) {
    val prefs: SharedPreferences = context.getSharedPreferences("ride_assist", Context.MODE_PRIVATE)

    /** Master switch (also toggled by the quick-settings tile). Off = the service does nothing. */
    var master: Boolean
        get() = prefs.getBoolean("master", false)
        set(v) = prefs.edit().putBoolean("master", v).apply()

    fun raw(app: String, key: String): String = prefs.getString("$app.$key", defaultFor(app, key)) ?: ""

    fun save(app: String, values: Map<String, String>) {
        val e = prefs.edit()
        values.forEach { (k, v) -> e.putString("$app.$k", v.trim()) }
        e.apply()
    }

    fun flag(app: String, key: String): Boolean = prefs.getBoolean("$app.$key", false)
    fun setFlag(app: String, key: String, v: Boolean) = prefs.edit().putBoolean("$app.$key", v).apply()

    private fun defaultFor(app: String, key: String): String = when (key) {
        "packageName" -> when (app) {
            IndriveAdapter.APP_ID -> IndriveAdapter.PACKAGE
            JeenyAdapter.APP_ID -> JeenyAdapter.PACKAGE
            else -> ""
        }
        "maxAccepts" -> "5"
        "cooldown" -> "60"
        else -> ""
    }

    fun registry(): AdapterRegistry {
        fun pkg(app: String, fallback: String) = raw(app, "packageName").ifBlank { fallback }
        return AdapterRegistry(
            listOf(
                IndriveAdapter(pkg(IndriveAdapter.APP_ID, IndriveAdapter.PACKAGE)),
                JeenyAdapter(pkg(JeenyAdapter.APP_ID, JeenyAdapter.PACKAGE)),
            ),
        )
    }

    fun profile(app: String): RideProfile {
        fun d(k: String) = raw(app, k).toDoubleOrNull()
        fun list(k: String) = raw(app, k).split(',').map { it.trim() }.filter { it.isNotEmpty() }

        val lat = d("zoneLat")
        val lon = d("zoneLon")
        val km = d("zoneKm")
        val zones = if (lat != null && lon != null && km != null && km > 0) {
            listOf<Zone>(Zone.Circle(GeoPoint(lat, lon), km))
        } else {
            emptyList()
        }

        return RideProfile(
            appId = app,
            packageName = raw(app, "packageName"),
            enabled = flag(app, "enabled"),
            liveTapping = flag(app, "live"),
            minFare = d("minFare"),
            minFarePerKm = d("minFarePerKm"),
            maxPickupKm = d("maxPickupKm"),
            minTripKm = d("minTripKm"),
            maxTripKm = d("maxTripKm"),
            minRating = d("minRating"),
            allowKeywords = list("allow"),
            blockKeywords = list("block"),
            allowPickupKeywords = list("allowPickup"),
            blockPickupKeywords = list("blockPickup"),
            allowDestinationKeywords = list("allowDestination"),
            blockDestinationKeywords = list("blockDestination"),
            driverZones = zones,
            schedule = parseSchedule(raw(app, "days"), raw(app, "start"), raw(app, "end")),
            maxAcceptsPerSession = raw(app, "maxAccepts").toIntOrNull() ?: 5,
            cooldownSeconds = raw(app, "cooldown").toIntOrNull() ?: 60,
        )
    }

    private fun parseSchedule(days: String, start: String, end: String): List<TimeWindow> {
        val set = days.split(',').mapNotNull { token ->
            when (token.trim().take(3).uppercase()) {
                "MON" -> DayOfWeek.MONDAY
                "TUE" -> DayOfWeek.TUESDAY
                "WED" -> DayOfWeek.WEDNESDAY
                "THU" -> DayOfWeek.THURSDAY
                "FRI" -> DayOfWeek.FRIDAY
                "SAT" -> DayOfWeek.SATURDAY
                "SUN" -> DayOfWeek.SUNDAY
                else -> null
            }
        }.toSet()
        val s = runCatching { LocalTime.parse(start.trim()) }.getOrNull()
        val e = runCatching { LocalTime.parse(end.trim()) }.getOrNull()
        return if (set.isNotEmpty() && s != null && e != null) listOf(TimeWindow(set, s, e)) else emptyList()
    }

    companion object {
        /** Keys shown as text fields in the form, in order. */
        val FIELD_KEYS = listOf(
            "packageName", "minFare", "minFarePerKm", "maxPickupKm", "minTripKm", "maxTripKm", "minRating",
            "allowPickup", "blockPickup", "allowDestination", "blockDestination",
            "allow", "block", "zoneLat", "zoneLon", "zoneKm", "days", "start", "end", "maxAccepts", "cooldown",
        )
    }
}
