package com.murajaah.sabaqwidget

import android.content.Context
import androidx.work.*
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
            refreshWidgets(c)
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
                                // Malay source is public; never forward the private tracker token.
                                MalayTranslation.copyCached(sabaq, Settings.view(c)["payload"] as? String)
                                if (!MalayTranslation.complete(sabaq)) {
                                    try { MalayTranslation.applyPage(sabaq, MalayTranslation.fetchPage(sabaq.getInt("page"))) }
                                    catch (_: Exception) { /* Arabic is still useful if the translation provider is unavailable. */ }
                                }
                                val missing = !MalayTranslation.complete(sabaq)
                                Settings.result(c, generation, json.toString(), if (missing) "Terjemahan belum tersedia" else null)
                                if (missing) Result.retry() else Result.success()
                            } else {
                                Settings.result(c, generation, json.toString(), null)
                                Result.success()
                            }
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
        refreshWidgets(c)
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
