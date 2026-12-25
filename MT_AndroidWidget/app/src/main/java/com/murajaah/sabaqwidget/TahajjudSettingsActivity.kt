package com.murajaah.sabaqwidget

import android.app.Activity
import android.os.Bundle
import android.widget.*
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class TahajjudSettingsActivity: Activity() {
    private val scope = MainScope()
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        val padding = (16 * resources.displayMetrics.density).toInt()
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(padding,padding,padding,padding) }
        fun label(value: String) = TextView(this).apply { text = value; textSize = 16f; setPadding(0,padding/2,0,padding/2) }
        panel.addView(label("Tahajjud Widget"))
        panel.addView(label("Choose the JAKIM prayer zone for the place where you sleep."))
        val zoneSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@TahajjudSettingsActivity,android.R.layout.simple_spinner_dropdown_item,
                TahajjudTimes.zones.zip(TahajjudTimes.zoneNames).map { "${it.first} · ${it.second}" })
            setSelection(TahajjudTimes.zones.indexOf(TahajjudStore.selectedZone(this@TahajjudSettingsActivity)))
        }
        panel.addView(zoneSpinner)
        panel.addView(label("Suggested wake-up time"))
        val leadSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@TahajjudSettingsActivity,android.R.layout.simple_spinner_dropdown_item,
                TahajjudTimes.leadOptions.map { "$it minutes before Subuh" })
            setSelection(TahajjudTimes.leadOptions.indexOf(TahajjudStore.lead(this@TahajjudSettingsActivity)))
        }
        panel.addView(leadSpinner)
        panel.addView(label("This is a suggested time, not an alarm. Set your phone alarm separately. The public timetable is from JAKIM e-Solat; if needed, Waktu Solat API provides JAKIM-sourced future calendar data. No tracker access or token is needed."))
        panel.addView(Button(this).apply {
            text = "Save & refresh"
            setOnClickListener {
                TahajjudStore.configure(this@TahajjudSettingsActivity,
                    TahajjudTimes.zones[zoneSpinner.selectedItemPosition],TahajjudTimes.leadOptions[leadSpinner.selectedItemPosition])
                scope.launch {
                    refreshTahajjudWidgets(this@TahajjudSettingsActivity)
                    TahajjudWorker.kick(this@TahajjudSettingsActivity, true)
                    finish()
                }
            }
        })
        val scroll = ScrollView(this).apply { addView(panel) }
        if(android.os.Build.VERSION.SDK_INT >= 30) {
            scroll.setOnApplyWindowInsetsListener { v, insets ->
                val safe = insets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
                v.setPadding(safe.left,safe.top,safe.right,safe.bottom)
                insets
            }
        }
        setContentView(scroll)
        scroll.requestApplyInsets()
    }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
