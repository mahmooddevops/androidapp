package com.rideassist.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Every offer the service has seen: parsed values, outcome, and which rule decided it. */
class LogActivity : Activity() {
    private lateinit var log: LogStore
    private lateinit var list: ListView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        log = LogStore(this)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        bar.addView(Button(this).apply {
            text = "Export CSV"
            setOnClickListener { export() }
        })
        bar.addView(Button(this).apply {
            text = "Clear"
            setOnClickListener {
                log.clear()
                reload()
            }
        })
        list = ListView(this)
        root.addView(bar)
        root.addView(list, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    private fun reload() {
        val fmt = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US)
        val lines = log.readAll().asReversed().map { e ->
            "${fmt.format(Date(e.timeMs))}  ${e.app}  ${e.result}\n" +
                "fare=${e.fare ?: "?"}  pickup=${e.pickupKm ?: "?"} km  trip=${e.tripKm ?: "?"} km  rating=${e.rating ?: "?"}\n" +
                "${e.rule}: ${e.detail}"
        }
        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, lines.ifEmpty { listOf("No offers logged yet.") })
    }

    private fun export() {
        val entries = log.readAll()
        if (entries.isEmpty()) {
            Toast.makeText(this, "Nothing to export", Toast.LENGTH_SHORT).show()
            return
        }
        val file = File(cacheDir, "ride_assist_offers.csv").apply { writeText(log.toCsv(entries)) }
        val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, "Export offer log"))
    }
}
