package com.murajaah.sabaqwidget

import android.content.Context
import android.appwidget.AppWidgetManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.datastore.preferences.core.Preferences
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
            val revision = currentState<Preferences>()[revisionKey]
            val snapshot = remember(revision) { Settings.view(context) }
            val data = runCatching { JSONObject(snapshot["payload"] as? String ?: "{}").optJSONObject("sabaq") }.getOrNull()
            Content(data, snapshot["updated"] as? Long ?: 0L, snapshot["error"] as? String, snapshot["configured"] == true)
        }
    }

    @Composable private fun Content(data: JSONObject?, updated: Long, error: String?, configured:Boolean) {
        val title = if (data == null) "Sabaq" else "${data.optString("chapterName")} · ${data.optInt("beginning")}–${data.optInt("ending")}"
        val white = ColorProvider(Color(0xFFF5F2E9))
        Column(GlanceModifier.fillMaxSize().background(ColorProvider(Color(0xFF132923))).padding(10.dp)) {
            Text(title, style=TextStyle(color=white,fontWeight=FontWeight.Bold,fontSize=15.sp),maxLines=2)
            val verses=data?.optJSONArray("ayahs")
            if (verses == null || verses.length()==0) {
                Text(if (!configured) "Open setup and enter your widget token." else if (updated==0L) "Waiting for Sabaq…" else "No Sabaq saved.",style=TextStyle(color=white),modifier=GlanceModifier.defaultWeight())
            } else {
                LazyColumn(modifier=GlanceModifier.defaultWeight().fillMaxWidth()) {
                    items(verses.length()) { i ->
                        val ayah=verses.getJSONObject(i)
                        val arabic=ayah.optString("text")
                        Text("‏"+arabic+"  ۝"+ayah.optInt("number"),
                            modifier=GlanceModifier.fillMaxWidth().padding(vertical=5.dp),
                            style=TextStyle(color=white,fontSize=20.sp,textAlign=TextAlign.End))
                    }
                }
            }
            val stamp=if(updated>0) DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date(updated)) else "Not yet synced"
            Text(if(error!=null) "$error · cached: $stamp" else stamp, style=TextStyle(color=white,fontSize=10.sp),maxLines=2)
            Row {
                Button("Refresh",actionRunCallback<RefreshAction>())
                Spacer(GlanceModifier.width(6.dp))
                Button("Open",actionStartActivity<OpenTrackerActivity>())
            }
        }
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
suspend fun refreshWidgets(context:Context) {
    val widget = SabaqWidget()
    val revision = UUID.randomUUID().toString()
    GlanceAppWidgetManager(context).getGlanceIds(SabaqWidget::class.java).forEach { id ->
        updateAppWidgetState(context,id) { it[revisionKey] = revision }
        widget.update(context,id)
    }
}
