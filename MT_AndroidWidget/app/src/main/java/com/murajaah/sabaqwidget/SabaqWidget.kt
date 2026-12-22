package com.murajaah.sabaqwidget

import android.content.Context
import android.appwidget.AppWidgetManager
import androidx.compose.runtime.Composable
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
        val p = Settings.prefs(context)
        val payload = p.getString("payload", null)
        val data = runCatching { JSONObject(payload ?: "{}").optJSONObject("sabaq") }.getOrNull()
        val updated = p.getLong("updated",0)
        val error = p.getString("error",null)
        val configured = p.contains("token")
        provideContent { Content(data, updated, error, configured) }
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
