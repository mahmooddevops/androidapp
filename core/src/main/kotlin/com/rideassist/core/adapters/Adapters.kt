package com.rideassist.core.adapters

/**
 * Jeeny. The driver app's package name is NOT hard-coded because it is not known here:
 *   adb shell pm list packages | grep -i jeeny
 * Enter it in the app's Jeeny settings (stored per profile), or put it in [PACKAGE].
 *
 * verified = false: no real Jeeny dumps have been checked yet, so the app only logs
 * "would accept" for Jeeny. It uses the generic text-pattern adapter until real dumps exist.
 */
class JeenyAdapter(packageName: String = PACKAGE) : HeuristicAdapter(
    appId = APP_ID,
    displayName = "Jeeny",
    packageName = packageName,
    verified = VERIFIED,
) {
    companion object {
        const val APP_ID = "jeeny"
        const val PACKAGE = "" // TODO: fill in from `pm list packages`
        const val VERIFIED = false
    }
}
