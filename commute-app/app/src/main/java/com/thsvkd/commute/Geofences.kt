package com.thsvkd.commute

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

fun hasPermission(context: Context, permission: String) =
    context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

fun canWatch(context: Context) =
    hasPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) &&
        hasPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)

/**
 * 집 지오펜스를 건다. 벗어나는 순간(EXIT)만 본다.
 * 처음 걸 때의 판정(initial trigger)은 끈다. 회사에서 앱을 열거나 재부팅해서 다시 걸 때
 * "이미 밖에 있음"을 출발로 오인하지 않게 하려는 것이다.
 * 같은 ID로 다시 걸면 덮어쓰므로 여러 번 불러도 된다. 같은 ID로 다시 걸면 덮어쓰므로 여러 번 불러도 된다. 재부팅이나 위치 끄기로
 * 지오펜스가 지워지므로 부팅 때와 앱을 열 때마다 다시 건다. 설정이나 권한이 없으면 false.
 */
@SuppressLint("MissingPermission")
fun registerGeofence(context: Context): Boolean {
    val config = Prefs(context).config() ?: return false
    if (!canWatch(context)) return false
    val fence = Geofence.Builder()
        .setRequestId("home")
        .setCircularRegion(config.lat, config.lng, config.radiusM.toFloat())
        .setExpirationDuration(Geofence.NEVER_EXPIRE)
        .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_EXIT)
        .build()
    val request = GeofencingRequest.Builder()
        .setInitialTrigger(0)
        .addGeofence(fence)
        .build()
    // 지오펜스 이벤트는 시스템이 인텐트에 채워 넣으므로 MUTABLE이어야 한다.
    val pending = PendingIntent.getBroadcast(
        context, 0, Intent(context, GeofenceReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )
    // 위치나 Google 위치 정확도가 꺼져 있으면 여기서 거절된다. 화면에 띄우려고 남겨 둔다.
    LocationServices.getGeofencingClient(context).addGeofences(request, pending)
        .addOnSuccessListener { Prefs(context).geofenceError = "" }
        .addOnFailureListener { Prefs(context).geofenceError = it.message.orEmpty().ifBlank { "알 수 없는 오류" } }
    return true
}

class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError() || event.geofenceTransition != Geofence.GEOFENCE_TRANSITION_EXIT) return
        val prefs = Prefs(context)
        val config = prefs.config() ?: return
        // 이벤트가 늦게 배달될 수 있으므로 받은 시각보다 위치를 잡은 시각을 쓴다.
        val atMs = event.triggeringLocation?.time ?: System.currentTimeMillis()
        val left = LocalDateTime.ofInstant(Instant.ofEpochMilli(atMs), ZoneId.systemDefault())
        if (!isCommute(left)) return
        val today = left.toLocalDate().toString()
        if (prefs.lastQueuedDate == today) return
        prefs.lastQueuedDate = today
        queueReport(context, "report-$today", commuteText(left, config.deadlineMinutes))
    }
}

/** 지오펜스 이탈과 화면의 출발 테스트가 같은 길로 보낸다. 같은 이름의 작업이 이미 있으면 그대로 둔다. */
fun queueReport(context: Context, name: String, text: String) {
    WorkManager.getInstance(context).enqueueUniqueWork(
        name,
        ExistingWorkPolicy.KEEP,
        OneTimeWorkRequestBuilder<ReportWorker>()
            .setInputData(workDataOf(ReportWorker.KEY_TEXT to text))
            .build(),
    )
}

/** 재부팅과 앱 업데이트 뒤에는 지오펜스가 사라지므로 다시 건다. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            registerGeofence(context)
        }
    }
}
