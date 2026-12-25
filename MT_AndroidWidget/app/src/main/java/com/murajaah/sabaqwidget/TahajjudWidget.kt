package com.murajaah.sabaqwidget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.*
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.*
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.lazy.*
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.layout.*
import androidx.glance.text.*
import androidx.glance.unit.ColorProvider
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

private val revisionKey = stringPreferencesKey("tahajjud_revision")
private data class TahajjudView(
    val now: ZonedDateTime,
    val zone: String,
    val lead: Int,
    val plan: TahajjudTimes.Plan?,
    val quote: TahajjudTimes.Motivation
)
private fun snapshot(c: Context): TahajjudView {
    val now = ZonedDateTime.now(TahajjudTimes.zone)
    val zone = TahajjudStore.selectedZone(c)
    val lead = TahajjudStore.lead(c)
    val plan = TahajjudTimes.next(now, TahajjudStore.dates(c, zone), lead)
    return TahajjudView(now, zone, lead, plan, TahajjudTimes.motivation(now.toLocalDate()))
}

class TahajjudWidget: GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val revision = currentState<Preferences>()[revisionKey]
            val view = remember(revision) { snapshot(context) }
            Content(view)
        }
    }

    @Composable private fun Content(view: TahajjudView) {
        val ink = ColorProvider(Color(0xFF183B31))
        val secondary = ColorProvider(Color(0xFF53645B))
        val divider = ColorProvider(Color(0xFFE0DFD5))
        val clock = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
        val day = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)
        val plan = view.plan
        val compact = LocalSize.current.width < 260.dp
        Column(GlanceModifier.fillMaxSize().background(ColorProvider(Color(0xFFFFFCF4))).padding(10.dp)) {
            Text("Tahajjud  •  " + view.zone, style=TextStyle(color=ink,fontWeight=FontWeight.Bold,fontSize=15.sp), maxLines=1)
            Spacer(GlanceModifier.height(4.dp))
            Text(if(plan != null) "Next Subuh · " + plan.dawn.format(day) + " (MYT)" else "Next Subuh · time unavailable",
                style=TextStyle(color=secondary,fontSize=11.sp), maxLines=1)
            Row(GlanceModifier.fillMaxWidth().padding(vertical=5.dp)) {
                Column(GlanceModifier.defaultWeight()) {
                    Text("Wake up",style=TextStyle(color=secondary,fontSize=11.sp),maxLines=1)
                    val wake = if(plan == null) "—" else if(!view.now.isBefore(plan.wake)) "Now" else plan.wake.format(clock)
                    Text(wake,style=TextStyle(color=ink,fontWeight=FontWeight.Bold,fontSize=if(compact) 20.sp else 24.sp),maxLines=1)
                }
                Column(GlanceModifier.defaultWeight()) {
                    Text("Subuh",style=TextStyle(color=secondary,fontSize=11.sp),maxLines=1)
                    Text(plan?.dawn?.format(clock) ?: "—",style=TextStyle(color=ink,fontWeight=FontWeight.Bold,fontSize=if(compact) 20.sp else 24.sp),maxLines=1)
                }
            }
            Spacer(GlanceModifier.fillMaxWidth().height(1.dp).background(divider))
            LazyColumn(modifier=GlanceModifier.defaultWeight().fillMaxWidth()) {
                item {
                    Column(GlanceModifier.fillMaxWidth().padding(vertical=6.dp)) {
                        Text(view.quote.text, style=TextStyle(color=ink,fontSize=14.sp))
                        Spacer(GlanceModifier.height(3.dp))
                        Text(view.quote.source, style=TextStyle(color=secondary,fontSize=11.sp,fontWeight=FontWeight.Medium))
                    }
                }
            }
            Text(if(plan != null) "JAKIM · ${view.lead} min before Subuh" else "Tap Refresh for verified JAKIM times",
                style=TextStyle(color=secondary,fontSize=10.sp),maxLines=1)
            Row(GlanceModifier.fillMaxWidth()) {
                Button("Refresh",actionRunCallback<TahajjudRefreshAction>())
                Spacer(GlanceModifier.width(6.dp))
                Button("Settings",actionStartActivity<TahajjudSettingsActivity>())
            }
        }
    }
}

class TahajjudRefreshAction: ActionCallback {
    override suspend fun onAction(context:Context,glanceId:GlanceId,parameters:ActionParameters) {
        TahajjudWorker.kick(context, true)
    }
}
class TahajjudReceiver: GlanceAppWidgetReceiver() {
    override val glanceAppWidget = TahajjudWidget()
    override fun onEnabled(context:Context) {
        super.onEnabled(context)
        TahajjudWorker.schedule(context)
        TahajjudWorker.kick(context)
    }
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        super.onUpdate(context,manager,ids)
        TahajjudWorker.schedule(context)
        TahajjudWorker.kick(context)
    }
    override fun onDisabled(context:Context) {
        super.onDisabled(context)
        TahajjudWorker.cancel(context)
    }
}

internal suspend fun refreshTahajjudWidgets(context:Context) {
    val widget = TahajjudWidget()
    val revision = UUID.randomUUID().toString()
    GlanceAppWidgetManager(context).getGlanceIds(TahajjudWidget::class.java).forEach { id ->
        updateAppWidgetState(context,id) { it[revisionKey] = revision }
        widget.update(context,id)
    }
}

class TahajjudWorker(context: Context, params: WorkerParameters): CoroutineWorker(context,params) {
    override suspend fun doWork(): Result {
        // Redraw even while offline, so the date and motivation move on without network.
        refreshTahajjudWidgets(applicationContext)
        withContext(Dispatchers.IO) {
            TahajjudStore.refresh(applicationContext, inputData.getBoolean("force",false))
        }
        refreshTahajjudWidgets(applicationContext)
        return Result.success()
    }
    companion object {
        fun schedule(c: Context) {
            WorkManager.getInstance(c).enqueueUniquePeriodicWork("tahajjud-periodic", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<TahajjudWorker>(30,TimeUnit.MINUTES).build())
        }
        fun kick(c: Context, force: Boolean = false) {
            WorkManager.getInstance(c).enqueueUniqueWork("tahajjud-manual",
                if(force) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<TahajjudWorker>().setInputData(workDataOf("force" to force)).build())
        }
        fun cancel(c: Context) {
            WorkManager.getInstance(c).cancelUniqueWork("tahajjud-periodic")
            WorkManager.getInstance(c).cancelUniqueWork("tahajjud-manual")
        }
    }
}
