package com.rideassist.app

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Rect
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.ContextCompat
import com.rideassist.core.Decision
import com.rideassist.core.EvalContext
import com.rideassist.core.GeoPoint
import com.rideassist.core.ParsedOffer
import com.rideassist.core.RideProfile
import com.rideassist.core.RuleEngine
import com.rideassist.core.UiNode
import com.rideassist.core.adapters.AdapterRegistry
import com.rideassist.core.adapters.FoundOffer
import com.rideassist.core.adapters.OfferStage
import com.rideassist.core.adapters.RideAppAdapter
import java.time.LocalDateTime
import kotlin.random.Random

/**
 * Reads the screens of the enabled ride apps and decides, per offer, with [RuleEngine].
 *
 * inDrive is a two-step flow: on the feed an offer is only OPENED (stage LIST_OPEN); the Accept
 * button is on the details screen (stage DETAIL_ACCEPT), where the offer is read and checked again
 * before the tap.
 *
 * Safety rules enforced here (not just in the UI):
 *  - nothing happens unless the master switch AND that app's "enabled" flag are on;
 *  - a tap is only made when the profile has live tapping on AND the adapter is `verified`;
 *    otherwise the offer is only logged as WOULD_ACCEPT;
 *  - the screen is re-read after the random delay and the tap is skipped if the offer changed;
 *  - the master switch is switched off after one successful Accept.
 */
class OfferAccessibilityService : AccessibilityService() {

    private val engine = RuleEngine()
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var store: Store
    private lateinit var log: LogStore
    private var registry: AdapterRegistry = AdapterRegistry(emptyList())

    private val acceptsThisSession = mutableMapOf<String, Int>()
    private val lastAcceptMs = mutableMapOf<String, Long>()
    private val recentlyLogged = mutableMapOf<String, Long>() // fingerprint -> time
    private val openedAt = mutableMapOf<String, Long>() // fingerprint -> time a feed card was opened
    private var lastScanMs = 0L
    private var tapPending = false

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        registry = store.registry()
        applyPackageFilter()
        refreshNotification()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        store = Store(this)
        log = LogStore(this)
        registry = store.registry()
        applyPackageFilter()
        store.prefs.registerOnSharedPreferenceChangeListener(prefListener)
        refreshNotification()
    }

    override fun onDestroy() {
        if (::store.isInitialized) store.prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIF_ID)
        super.onDestroy()
    }

    override fun onInterrupt() = Unit

    /** Only events from the registered ride-app packages are delivered to this service at all. */
    private fun applyPackageFilter() {
        val info = serviceInfo ?: return
        info.packageNames = registry.packages.toTypedArray().ifEmpty { arrayOf("none.registered.package") }
        serviceInfo = info
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || tapPending || !::store.isInitialized) return
        if (!store.master) return
        val adapter = registry.forPackage(event.packageName?.toString()) ?: return
        val profile = store.profile(adapter.appId)
        if (!profile.enabled) return

        val now = System.currentTimeMillis()
        if (now - lastScanMs < SCAN_INTERVAL_MS) return
        lastScanMs = now

        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != adapter.packageName) return // another window is on top

        val offers = adapter.findOffers(toUiNode(root, intArrayOf(MAX_NODES), 0))
        for (found in offers) handle(adapter, profile, found, now)
    }

    private fun handle(adapter: RideAppAdapter, profile: RideProfile, found: FoundOffer, now: Long) {
        val offer = found.offer
        val decision = engine.evaluate(
            offer, profile,
            EvalContext(
                now = LocalDateTime.now(),
                driverLocation = currentLocation(),
                acceptsThisSession = acceptsThisSession[adapter.appId] ?: 0,
                lastAcceptEpochMs = lastAcceptMs[adapter.appId],
                nowEpochMs = now,
            ),
        )

        // Don't log the same card on every accessibility event (they fire several times a second).
        val seenAt = recentlyLogged[offer.fingerprint]
        val duplicate = seenAt != null && now - seenAt < DEDUPE_MS
        recentlyLogged.entries.removeAll { now - it.value > DEDUPE_MS * 3 }

        when (decision) {
            is Decision.Skip -> if (!duplicate) {
                recentlyLogged[offer.fingerprint] = now
                record(adapter, offer, "SKIPPED", decision.rule, decision.detail)
            }
            Decision.Accept -> {
                val live = profile.liveTapping && adapter.verified
                val recentlyOpened = openedAt[offer.fingerprint]?.let { now - it < REOPEN_BLOCK_MS } == true
                when {
                    !live -> if (!duplicate) {
                        recentlyLogged[offer.fingerprint] = now
                        val what = if (found.stage == OfferStage.LIST_OPEN) "would open this offer, then accept it" else "would tap Accept"
                        val why = if (!profile.liveTapping) "dry-run, live tapping is off" else "adapter not verified yet"
                        record(adapter, offer, "WOULD_ACCEPT", "matches_rules", "$what ($why)")
                    }
                    // Already opened this card a moment ago: wait for the details screen, don't re-open it.
                    found.stage == OfferStage.LIST_OPEN && recentlyOpened -> Unit
                    else -> scheduleTap(adapter, offer.fingerprint, found.stage)
                }
            }
        }
    }

    /** Waits a random 300-900 ms, re-reads the screen, and acts only if the same offer is still there. */
    private fun scheduleTap(adapter: RideAppAdapter, fingerprint: String, stage: OfferStage) {
        tapPending = true
        handler.postDelayed({
            try {
                val root = rootInActiveWindow
                val again: FoundOffer? =
                    if (root != null && root.packageName?.toString() == adapter.packageName) {
                        adapter.findOffers(toUiNode(root, intArrayOf(MAX_NODES), 0))
                            .firstOrNull { it.offer.fingerprint == fingerprint && it.stage == stage }
                    } else {
                        null
                    }

                if (again == null) {
                    record(adapter, null, "SKIPPED", "offer_gone", "offer changed or disappeared before the tap")
                } else if (!again.perform()) {
                    record(adapter, again.offer, "TAP_FAILED", "click", "click action was not performed")
                } else if (stage == OfferStage.LIST_OPEN) {
                    openedAt[fingerprint] = System.currentTimeMillis()
                    record(adapter, again.offer, "OPENED", "matches_rules", "opened the offer; Accept is decided on the details screen")
                } else {
                    val now = System.currentTimeMillis()
                    acceptsThisSession[adapter.appId] = (acceptsThisSession[adapter.appId] ?: 0) + 1
                    lastAcceptMs[adapter.appId] = now
                    record(adapter, again.offer, "ACCEPTED", "matches_rules", "tapped Accept")
                    store.master = false // stop after one ride; switch it back on yourself
                }
            } finally {
                tapPending = false
            }
        }, Random.nextLong(300, 901))
    }

    private fun record(adapter: RideAppAdapter, offer: ParsedOffer?, result: String, rule: String, detail: String) {
        log.append(
            LogEntry(
                System.currentTimeMillis(), adapter.appId, offer?.fare, offer?.pickupDistanceKm,
                offer?.tripDistanceKm, offer?.rating, result, rule, detail,
            ),
        )
    }

    /** Last known position, ignored when older than 10 minutes so a stale fix can't satisfy a zone rule. */
    private fun currentLocation(): GeoPoint? {
        val granted = ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return null
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val best = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time } ?: return null
        if (System.currentTimeMillis() - best.time > 10 * 60_000L) return null
        return GeoPoint(best.latitude, best.longitude)
    }

    private fun toUiNode(info: AccessibilityNodeInfo, budget: IntArray, depth: Int): UiNode {
        val rect = Rect().also { info.getBoundsInScreen(it) }
        val node = UiNode(
            text = info.text?.toString(),
            contentDescription = info.contentDescription?.toString(),
            viewId = info.viewIdResourceName,
            className = info.className?.toString(),
            isClickable = info.isClickable,
            bounds = rect.flattenToString(),
            onClick = { info.performAction(AccessibilityNodeInfo.ACTION_CLICK) },
        )
        budget[0]--
        for (i in 0 until info.childCount) {
            if (budget[0] <= 0 || depth >= MAX_DEPTH) break
            val child = info.getChild(i) ?: continue
            node.add(toUiNode(child, budget, depth + 1))
        }
        return node
    }

    private fun refreshNotification() {
        if (!::store.isInitialized) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!store.master) {
            nm.cancel(NOTIF_ID)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Ride Assist status", NotificationManager.IMPORTANCE_LOW))
        }
        val active = registry.all.filter { store.flag(it.appId, "enabled") }.joinToString { it.displayName }
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL) else Notification.Builder(this)
        val n = builder
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle("Ride Assist is ON")
            .setContentText(if (active.isEmpty()) "No app enabled" else "Watching: $active")
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
        nm.notify(NOTIF_ID, n)
    }

    companion object {
        private const val CHANNEL = "status"
        private const val NOTIF_ID = 1
        private const val SCAN_INTERVAL_MS = 250L
        private const val DEDUPE_MS = 10 * 60_000L // identical offers are logged once per 10 minutes
        private const val REOPEN_BLOCK_MS = 20_000L
        private const val MAX_NODES = 700
        private const val MAX_DEPTH = 40
    }
}
