package com.thsvkd.commute

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 모바일 데이터로만 보낸다. 폰이 회사 Wi-Fi에 붙어 있어도 사내망을 거치지 않게 하려는 것이다.
 * 모바일 데이터가 꺼져 있으면 보내지 않고 실패를 돌려준다.
 */
suspend fun sendOverCellular(context: Context, token: String, chatId: String, text: String): Result<Unit> {
    val cm = context.getSystemService(ConnectivityManager::class.java)
    val request = NetworkRequest.Builder()
        .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        .build()
    val available = CompletableDeferred<Network>()
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            available.complete(network)
        }
    }
    cm.requestNetwork(request, callback)
    try {
        val network = withTimeoutOrNull(20_000) { available.await() }
            ?: return Result.failure(IllegalStateException("모바일 데이터 연결을 얻지 못했습니다"))
        return withContext(Dispatchers.IO) { sendTelegram(network, token, chatId, text) }
    } finally {
        cm.unregisterNetworkCallback(callback)
    }
}

private fun sendTelegram(network: Network, token: String, chatId: String, text: String): Result<Unit> = runCatching {
    val conn = network.openConnection(URL("https://api.telegram.org/bot$token/sendMessage")) as HttpURLConnection
    try {
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.connectTimeout = 15_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        val body = "chat_id=${URLEncoder.encode(chatId, "UTF-8")}&text=${URLEncoder.encode(text, "UTF-8")}"
        conn.outputStream.use { it.write(body.toByteArray()) }
        if (conn.responseCode != 200) {
            val detail = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            error("텔레그램 응답 ${conn.responseCode} $detail")
        }
    } finally {
        conn.disconnect()
    }
}

/** 지오펜스 수신기가 건 메시지를 보낸다. 실패하면 WorkManager의 지수 백오프로 몇 번 더 시도한다. */
class ReportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val config = Prefs(applicationContext).config() ?: return Result.failure()
        val text = inputData.getString(KEY_TEXT) ?: return Result.failure()
        return sendOverCellular(applicationContext, config.token, config.chatId, text).fold(
            onSuccess = { Result.success() },
            // 30초부터 두 배씩, 8번이면 두 시간 남짓이다. 그 뒤에는 단체방에 직접 알린다.
            onFailure = { if (runAttemptCount < 8) Result.retry() else Result.failure() },
        )
    }

    companion object {
        const val KEY_TEXT = "text"
    }
}
