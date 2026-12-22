package com.murajaah.sabaqwidget

import android.content.Context
import android.appwidget.AppWidgetManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.appwidget.state.updateAppWidgetState
import java.util.UUID
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.*
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.*
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.lazy.*
import androidx.glance.layout.*
import androidx.glance.text.*
import androidx.glance.unit.ColorProvider
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date

class SabaqWidget: GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            // React to refreshes while a Glance composition is already running.
            val preferences = currentState<Preferences>()
            val revision = preferences[revisionKey]
            val showMalay = preferences[showMalayKey] ?: true
            val snapshot = remember(revision) { Settings.view(context) }
            val data = runCatching { JSONObject(snapshot["payload"] as? String ?: "{}").optJSONObject("sabaq") }.getOrNull()
            Content(data, snapshot["updated"] as? Long ?: 0L, snapshot["error"] as? String, snapshot["configured"] == true, showMalay)
        }
    }

    @Composable private fun Content(data: JSONObject?, updated: Long, error: String?, configured:Boolean, showMalay:Boolean) {
        val title = if (data == null) "Sabaq" else "${data.optString("chapterName")} · ${data.optInt("beginning")}–${data.optInt("ending")}"
        val ink = ColorProvider(Color(0xFF183B31))
        val secondary = ColorProvider(Color(0xFF53645B))
        val divider = ColorProvider(Color(0xFFE0DFD5))
        Column(GlanceModifier.fillMaxSize().background(ColorProvider(Color(0xFFFFFCF4))).padding(10.dp)) {
            Text(title, style=TextStyle(color=ink,fontWeight=FontWeight.Bold,fontSize=15.sp),maxLines=2)
            val verses=data?.optJSONArray("ayahs")
            if (verses == null || verses.length()==0) {
                Text(if (!configured) "Open setup and enter your widget token." else if (updated==0L) "Waiting for Sabaq…" else "No Sabaq saved.",style=TextStyle(color=ink),modifier=GlanceModifier.defaultWeight())
            } else {
                LazyColumn(modifier=GlanceModifier.defaultWeight().fillMaxWidth()) {
                    items(verses.length()) { i ->
                        val ayah=verses.getJSONObject(i)
                        val arabic=ayah.optString("text")
                        Column(GlanceModifier.fillMaxWidth().padding(vertical=7.dp)) {
                            Text("‏"+arabic+"  ۝"+ayah.optInt("number"),
                                modifier=GlanceModifier.fillMaxWidth(),
                                style=TextStyle(color=ink,fontSize=20.sp,textAlign=TextAlign.End))
                            if (showMalay) {
                                Spacer(GlanceModifier.height(5.dp))
                                val meaning=ayah.optString("translationMs").takeIf { it.isNotBlank() && it != "null" }
                                Text(meaning ?: "Terjemahan belum tersedia.",
                                    modifier=GlanceModifier.fillMaxWidth(),
                                    style=TextStyle(color=secondary,fontSize=14.sp,textAlign=TextAlign.Start))
                            }
                            Spacer(GlanceModifier.height(9.dp))
                            if(i<verses.length()-1) Spacer(GlanceModifier.fillMaxWidth().height(1.dp).background(divider))
                        }
                    }
                }
            }
            if (data != null && showMalay) Text("Terjemahan: Abdullah Muhammad Basmeih", style=TextStyle(color=secondary,fontSize=10.sp),maxLines=1)
            val stamp=if(updated>0) DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date(updated)) else "Not yet synced"
            val visibleError=error?.takeUnless { !showMalay && it == "Terjemahan belum tersedia" }
            Text(if(visibleError!=null) "$visibleError · cached: $stamp" else stamp, style=TextStyle(color=secondary,fontSize=10.sp),maxLines=2)
            // A separate row keeps buttons tappable on the narrow cover-screen widget.
            val compact = LocalSize.current.width < 360.dp
            val toggleLabel = if (showMalay) "Hide Translation" else "Show Translation"
            if (compact) {
                Button(toggleLabel, actionRunCallback<ToggleMalayAction>(), modifier=GlanceModifier.fillMaxWidth())
            }
            Row {
                Button("Refresh",actionRunCallback<RefreshAction>())
                Spacer(GlanceModifier.width(6.dp))
                Button("Open",actionStartActivity<OpenTrackerActivity>())
                if (!compact) {
                    Spacer(GlanceModifier.width(6.dp))
                    Button(toggleLabel,actionRunCallback<ToggleMalayAction>())
                }
            }
        }
    }
}

class ToggleMalayAction: ActionCallback {
    override suspend fun onAction(context:Context,glanceId:GlanceId,parameters:ActionParameters) {
        // Glance preferences belong to this widget instance; refreshing the verse cache does not reset them.
        updateAppWidgetState(context,glanceId) { preferences ->
            preferences[showMalayKey] = !(preferences[showMalayKey] ?: true)
        }
        SabaqWidget().update(context,glanceId)
    }
}

class RefreshAction: ActionCallback {
    override suspend fun onAction(context:Context,glanceId:GlanceId,parameters:ActionParameters) {
        RefreshWorker.refresh(context)
    }
}
class SabaqReceiver:GlanceAppWidgetReceiver() {
    override val glanceAppWidget = SabaqWidget()
    override fun onEnabled(context: Context) { super.onEnabled(context); RefreshWorker.schedule(context); RefreshWorker.refresh(context) }
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        super.onUpdate(context,manager,ids)
        RefreshWorker.schedule(context)
    }
    override fun onDisabled(context: Context) { super.onDisabled(context); RefreshWorker.cancel(context) }
}

// The revision is only a change marker; the secret and verse cache remain in private preferences.
private val revisionKey = stringPreferencesKey("cache_revision")
private val showMalayKey = booleanPreferencesKey("show_malay")
suspend fun refreshWidgets(context:Context) {
    val widget = SabaqWidget()
    val revision = UUID.randomUUID().toString()
    GlanceAppWidgetManager(context).getGlanceIds(SabaqWidget::class.java).forEach { id ->
        updateAppWidgetState(context,id) { it[revisionKey] = revision }
        widget.update(context,id)
    }
}
