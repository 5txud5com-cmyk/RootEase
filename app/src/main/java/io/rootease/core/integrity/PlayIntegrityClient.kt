package io.rootease.core.integrity

import android.content.Context
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.IntegrityTokenRequest
import io.rootease.BuildConfig
import io.rootease.core.model.PlayIntegrityVerdict
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * Запрашивает токен Google Play Integrity API и расшифровывает его через Cloudflare Worker.
 * Секреты сервисного аккаунта Google Cloud хранятся только на стороне воркера.
 */
class PlayIntegrityClient(
    private val context: Context
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun checkIntegrity(cloudProjectNumber: Long): Result<PlayIntegrityVerdict> =
        runCatching {
            val integrityManager = IntegrityManagerFactory.create(context.applicationContext)
            val tokenResponse = integrityManager.requestIntegrityToken(
                IntegrityTokenRequest.builder()
                    .setCloudProjectNumber(cloudProjectNumber)
                    .build()
            ).await()

            val token = tokenResponse.token()
                ?: error("Play Integrity returned an empty token")

            decodeViaWorker(token)
        }

    private suspend fun decodeViaWorker(token: String): PlayIntegrityVerdict =
        withContext(Dispatchers.IO) {
            val workerUrl = "${BuildConfig.INTEGRITY_WORKER_URL.trimEnd('/')}/v1/play-integrity/decode"
            val payload = buildJsonObject {
                put("token", token)
                put("packageName", context.packageName)
            }.toString()
            val request = Request.Builder()
                .url(workerUrl)
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("User-Agent", "RootEase/${BuildConfig.VERSION_NAME}")
                .build()

            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("Worker HTTP ${response.code}: ${body.take(200)}")
                }
                val root = json.parseToJsonElement(body).jsonObject
                val verdicts = root["verdicts"]?.jsonObject
                    ?: error("Missing verdicts field in worker response")

                PlayIntegrityVerdict(
                    basic = verdicts["basic"]?.jsonPrimitive?.booleanOrNull == true,
                    device = verdicts["device"]?.jsonPrimitive?.booleanOrNull == true,
                    strong = verdicts["strong"]?.jsonPrimitive?.booleanOrNull == true,
                    virtual = verdicts["virtual"]?.jsonPrimitive?.booleanOrNull == true,
                    appRecognition = root["appRecognition"]?.jsonPrimitive?.content ?: "UNKNOWN",
                    appLicensing = root["appLicensing"]?.jsonPrimitive?.content ?: "UNKNOWN",
                    checkedAtIso = root["checkedAt"]?.jsonPrimitive?.content.orEmpty()
                )
            }
        }
}
