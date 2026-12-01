package com.rideassist.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.rideassist.core.adapters.IndriveAdapter
import com.rideassist.core.adapters.JeenyAdapter

/** One screen: onboarding checks, master switch, and the rules form for the selected app. */
class MainActivity : Activity() {

    private lateinit var store: Store
    private val apps = listOf(IndriveAdapter.APP_ID to "inDrive", JeenyAdapter.APP_ID to "Jeeny")
    private var currentApp = apps[0].first
    private val fields = linkedMapOf<String, EditText>()
    private lateinit var status: TextView
    private lateinit var enabled: CheckBox
    private lateinit var live: CheckBox
    private lateinit var liveNote: TextView
    private lateinit var master: Switch

    private val labels = mapOf(
        "packageName" to "App package name (adb shell pm list packages)",
        "minFare" to "Minimum fare (Rs)",
        "minFarePerKm" to "Minimum fare per trip km (Rs/km)",
        "maxPickupKm" to "Maximum pickup distance (km)",
        "minTripKm" to "Minimum trip distance (km)",
        "maxTripKm" to "Maximum trip distance (km)",
        "minRating" to "Minimum passenger rating",
        "allowPickup" to "Pickup address must contain one of (e.g. Johar Town, Township)",
        "blockPickup" to "Skip if pickup address contains any of",
        "allowDestination" to "Destination must contain one of (optional)",
        "blockDestination" to "Skip if destination contains any of (e.g. Airport)",
        "allow" to "Whole card must contain one of (any text, optional)",
        "block" to "Skip if whole card contains any of",
        "zoneLat" to "My allowed area: centre latitude",
        "zoneLon" to "My allowed area: centre longitude",
        "zoneKm" to "My allowed area: radius (km)",
        "days" to "Active days (e.g. Mon,Tue,Wed) - empty = always",
        "start" to "Active from (HH:mm, 24h)",
        "end" to "Active until (HH:mm, 24h)",
        "maxAccepts" to "Max accepts per session",
        "cooldown" to "Cooldown between accepts (seconds)",
    )

    private val decimalKeys = setOf("minFare", "minFarePerKm", "maxPickupKm", "minTripKm", "maxTripKm", "minRating", "zoneKm")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        setContentView(buildUi())
        loadForm()
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    override fun onResume() {
        super.onResume()
        master.isChecked = store.master
        refreshStatus()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildUi(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(32))
        }
        fun text(t: String, size: Float = 14f, bold: Boolean = false) = TextView(this).apply {
            this.text = t
            textSize = size
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, dp(8), 0, dp(2))
        }

        col.addView(text("Ride Assist", 22f, true))
        status = text("")
        col.addView(status)

        col.addView(Button(this).apply {
            text = "1. Enable the accessibility service"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })
        col.addView(Button(this).apply {
            text = "2. Allow location (needed for area rule)"
            setOnClickListener { requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 2) }
        })
        col.addView(Button(this).apply {
            text = "3. Ignore battery optimisation"
            setOnClickListener { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        })

        master = Switch(this).apply {
            text = "Master switch (stops itself after one accepted ride)"
            setPadding(0, dp(12), 0, dp(12))
            setOnCheckedChangeListener { _, on -> store.master = on }
        }
        col.addView(master)

        col.addView(text("Ride app", 16f, true))
        col.addView(Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, apps.map { it.second })
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    if (apps[pos].first != currentApp) {
                        saveForm()
                        currentApp = apps[pos].first
                        loadForm()
                    }
                }
                override fun onNothingSelected(p: AdapterView<*>?) = Unit
            }
        })

        enabled = CheckBox(this).apply { text = "Watch this app" }
        live = CheckBox(this).apply { text = "Live tapping (off = dry-run: only logs what it would accept)" }
        liveNote = text("", 12f)
        col.addView(enabled)
        col.addView(live)
        col.addView(liveNote)

        Store.FIELD_KEYS.forEach { key ->
            col.addView(text(labels[key] ?: key, 12f))
            val et = EditText(this).apply {
                inputType = when {
                    key in decimalKeys || key.startsWith("zone") ->
                        InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
                    key == "maxAccepts" || key == "cooldown" -> InputType.TYPE_CLASS_NUMBER
                    else -> InputType.TYPE_CLASS_TEXT
                }
                setSingleLine(true)
            }
            fields[key] = et
            col.addView(et)
        }

        col.addView(Button(this).apply {
            text = "Use my current location as area centre"
            setOnClickListener { fillCurrentLocation() }
        })
        col.addView(Button(this).apply {
            text = "Save settings"
            setOnClickListener {
                saveForm()
                Toast.makeText(this@MainActivity, "Saved", Toast.LENGTH_SHORT).show()
                refreshStatus()
            }
        })
        col.addView(Button(this).apply {
            text = "Offer log / export CSV"
            setOnClickListener { startActivity(Intent(this@MainActivity, LogActivity::class.java)) }
        })

        return ScrollView(this).apply { addView(col) }
    }

    private fun loadForm() {
        fields.forEach { (k, et) -> et.setText(store.raw(currentApp, k)) }
        enabled.isChecked = store.flag(currentApp, "enabled")
        live.isChecked = store.flag(currentApp, "live")
        val adapter = store.registry().forId(currentApp)
        val unverified = if (adapter?.verified == true) {
            ""
        } else {
            "This adapter is NOT verified against real screens yet, so live tapping stays blocked even if ticked " +
                "(see README: \"Making an adapter live\"). "
        }
        liveNote.text = (unverified + (adapter?.notes ?: "")).trim()
    }

    private fun saveForm() {
        store.save(currentApp, fields.mapValues { it.value.text.toString() })
        store.setFlag(currentApp, "enabled", enabled.isChecked)
        store.setFlag(currentApp, "live", live.isChecked)
    }

    private fun fillCurrentLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 2)
            return
        }
        val lm = getSystemService(LOCATION_SERVICE) as LocationManager
        val loc = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        if (loc == null) {
            Toast.makeText(this, "No location fix yet. Open a maps app for a moment and retry.", Toast.LENGTH_LONG).show()
            return
        }
        fields["zoneLat"]?.setText("%.5f".format(java.util.Locale.US, loc.latitude))
        fields["zoneLon"]?.setText("%.5f".format(java.util.Locale.US, loc.longitude))
        if (fields["zoneKm"]?.text.isNullOrBlank()) fields["zoneKm"]?.setText("5")
    }

    private fun refreshStatus() {
        val enabledList = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        val serviceOn = enabledList.contains(packageName)
        val loc = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        status.text = "Accessibility service: ${if (serviceOn) "ON" else "OFF"}\n" +
            "Location permission: ${if (loc) "granted" else "not granted"}"
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refreshStatus()
    }
}
