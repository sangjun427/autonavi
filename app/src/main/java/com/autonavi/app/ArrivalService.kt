package com.autonavi.app

import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/**
 * 길안내 중 GPS로 목적지까지 거리를 재다가, 가까워지면 배달앱으로 복귀.
 * (위치 권한 '항상 허용' 필요)
 */
class ArrivalService : Service(), LocationListener {

    private var lm: LocationManager? = null
    private val handler = Handler(Looper.getMainLooper())

    companion object {
        private const val CH = "arrival"
        const val RADIUS_M = 80f
        private const val TIMEOUT_MS = 2 * 60 * 60_000L

        fun start(ctx: Context, lat: Double, lng: Double) {
            val p = Prefs(ctx)
            p.destLat = lat.toString(); p.destLng = lng.toString()
            if (!p.returnOnArrive) return
            if (ctx.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
            try {
                ctx.startForegroundService(Intent(ctx, ArrivalService::class.java))
            } catch (e: Exception) {
                // 백그라운드 시작이 막히면 내비 화면 문구 감지로 대체
            }
        }

        fun stop(ctx: Context) = try { ctx.stopService(Intent(ctx, ArrivalService::class.java)) } catch (e: Exception) { false }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "도착 감지", NotificationManager.IMPORTANCE_LOW))
        val notif = Notification.Builder(this, CH)
            .setContentTitle("배달내비 · 도착 감지 중")
            .setContentText("목적지 근처에 오면 배달앱으로 돌아갑니다")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(1, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            else startForeground(1, notif)
        } catch (e: Exception) {
            stopSelf(); return START_NOT_STICKY
        }

        lm?.removeUpdates(this)
        lm = getSystemService(LocationManager::class.java)
        try {
            lm?.requestLocationUpdates(LocationManager.GPS_PROVIDER, 3000L, 5f, this)
            lm?.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 10f, this)
        } catch (e: Exception) {
            stopSelf()
        }
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ stopSelf() }, TIMEOUT_MS)
        return START_NOT_STICKY
    }

    override fun onLocationChanged(loc: Location) {
        val p = Prefs(this)
        val lat = p.destLat.toDoubleOrNull() ?: return
        val lng = p.destLng.toDoubleOrNull() ?: return
        val d = FloatArray(1)
        Location.distanceBetween(loc.latitude, loc.longitude, lat, lng, d)
        if (d[0] <= RADIUS_M) {
            AutoNaviService.instance?.returnToDelivery("목적지 도착")
            stopSelf()
        }
    }

    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}

    override fun onDestroy() {
        lm?.removeUpdates(this)
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
