package com.murajaah.sabaqwidget

import android.content.Context
import androidx.work.*
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.util.concurrent.TimeUnit

class RefreshWorker(context: Context, params: WorkerParameters): CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext
        val credentials = try { Settings.credentials(c) } catch (_: Exception) { null }
        if (credentials == null) {
            SabaqWidget().updateAll(c)
            return Result.success()
        }
        val (generation, token) = credentials
        val result = withContext(Dispatchers.IO) {
            try {
                val conn = URL(Settings.ENDPOINT).openConnection() as HttpsURLConnection
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 15_000
                conn.readTimeout = 15_000
                conn.setRequestProperty("Authorization", "Bearer " + token)
                conn.setRequestProperty("Accept", "application/json")
                try {
                    when (conn.responseCode) {
                        200 -> {
                            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                            val json = JSONObject(body)
                            require(json.has("sabaq"))
                            if (!json.isNull("sabaq")) {
                                val sabaq = json.getJSONObject("sabaq")
                                sabaq.getString("chapterName")
                                val list = sabaq.getJSONArray("ayahs")
                                require(list.length() in 1..286)
                                for (i in 0 until list.length()) { require(list.getJSONObject(i).getString("text").isNotBlank()); list.getJSONObject(i).getInt("number") }
                            }
                            Settings.result(c, generation, body, null)
                            Result.success()
                        }
                        401 -> { Settings.result(c,generation,null,"Token not accepted; check setup"); Result.failure() }
                        else -> { Settings.result(c,generation,null,"Refresh unavailable"); Result.retry() }
                    }
                } finally { conn.disconnect() }
            } catch (_: Exception) {
                Settings.result(c,generation,null,"Refresh unavailable")
                Result.retry()
            }
        }
        SabaqWidget().updateAll(c)
        return result
    }
    companion object {
        private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        fun schedule(c:Context) {
            WorkManager.getInstance(c).enqueueUniquePeriodicWork("sabaq-periodic", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<RefreshWorker>(15,TimeUnit.MINUTES).setConstraints(network).build())
        }
        fun refresh(c:Context) {
            WorkManager.getInstance(c).enqueueUniqueWork("sabaq-manual", ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<RefreshWorker>().setConstraints(network).build())
        }
        fun cancel(c:Context) {
            WorkManager.getInstance(c).cancelUniqueWork("sabaq-periodic")
            WorkManager.getInstance(c).cancelUniqueWork("sabaq-manual")
        }
    }
}
