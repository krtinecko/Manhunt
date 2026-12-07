package com.example.manhunt

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.round
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

internal fun Context.hasGameLocationPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

internal object GameNotifications {
    const val sharingChannel = "game_location"
    private const val roundChannel = "game_round"

    fun channels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(
            sharingChannel, context.getString(R.string.location_channel), NotificationManager.IMPORTANCE_LOW
        ))
        manager.createNotificationChannel(NotificationChannel(
            roundChannel, context.getString(R.string.round_channel), NotificationManager.IMPORTANCE_DEFAULT
        ))
    }

    fun canShowSharing(context: Context): Boolean {
        channels(context)
        return NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 26 || context.getSystemService(NotificationManager::class.java)
                .getNotificationChannel(sharingChannel)?.importance != NotificationManager.IMPORTANCE_NONE)
    }

    fun openGame(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 13,
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    @SuppressLint("MissingPermission")
    fun event(context: Context, title: Int, message: Int) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        channels(context)
        manager.notify(title, NotificationCompat.Builder(context, roundChannel)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(context.getString(title))
            .setContentText(context.getString(message))
            .setContentIntent(openGame(context))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build())
    }
}

class GameLocationService : Service(), LocationListener {
    private val job = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var manager: LocationManager
    private var session: RoomSession? = null
    private var shareId: String? = null
    private var lastFix: Location? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        manager = getSystemService(LocationManager::class.java)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val code = intent?.getStringExtra("code")
        val token = intent?.getStringExtra("token")
        if (intent?.action == stopAction || code == null || token == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (session != null) return START_NOT_STICKY

        if (!hasGameLocationPermission() || !GameNotifications.canShowSharing(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        val id = UUID.randomUUID().toString()
        val room = RoomSession(code, token)
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(23, sharingNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(23, sharingNotification())
            }
            if (!listenForLocation()) {
                status.value = SharingStatus(code, R.string.location_unavailable)
                stopSelf()
                return START_NOT_STICKY
            }
        } catch (_: SecurityException) {
            status.value = SharingStatus(code, R.string.location_unavailable)
            stopSelf()
            return START_NOT_STICKY
        }

        session = room
        shareId = id
        status.value = SharingStatus(code)
        job.launch {
            val consent = JSONObject().put("id", id)
            try {
                room.action("share", consent)
                uploadLocations(room, id, room.state().zone)
            } catch (_: RoomNotFoundException) {
                stopSelf()
            } catch (_: RoundActionException) {
                try {
                    if (!room.state().playing) notifyRoundFinished()
                } catch (_: IOException) {
                    // The game room is no longer reachable.
                }
                stopSelf()
            } catch (_: IOException) {
                status.value = SharingStatus(code, R.string.room_network_error)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun uploadLocations(room: RoomSession, id: String, zone: GameZone?) {
        var outsideZone = false
        while (hasGameLocationPermission() && GameNotifications.canShowSharing(this)) {
            val fix = lastFix
            if (fix != null && SystemClock.elapsedRealtimeNanos() - fix.elapsedRealtimeNanos <=
                TimeUnit.SECONDS.toNanos(18)) {
                val approximate = MapPoint(
                    round(fix.latitude * 1_000) / 1_000,
                    round(fix.longitude * 1_000) / 1_000
                )
                room.action("position", approximate.toJson().put("id", id))
                if (zone != null) {
                    val distance = FloatArray(1)
                    Location.distanceBetween(
                        fix.latitude, fix.longitude, zone.center.latitude, zone.center.longitude, distance
                    )
                    val nowOutside = distance[0] - fix.accuracy > zone.radius
                    if (nowOutside && !outsideZone) {
                        GameNotifications.event(this, R.string.outside_zone, R.string.outside_zone_message)
                    }
                    outsideZone = nowOutside
                }
            } else {
                val state = room.state()
                if (!state.playing) {
                    notifyRoundFinished()
                    break
                }
                if (state.players.any { it.isMe && it.caught }) break
            }
            delay(7_000)
        }
        stopSelf()
    }

    private fun notifyRoundFinished() {
        GameNotifications.event(this, R.string.round_finished, R.string.round_finished_message)
    }

    @SuppressLint("MissingPermission")
    private fun listenForLocation(): Boolean {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val providers = manager.getProviders(true).filter {
            it == LocationManager.NETWORK_PROVIDER || (fine && it == LocationManager.GPS_PROVIDER)
        }
        providers.forEach {
            manager.requestLocationUpdates(it, 5_000L, 0f, this, Looper.getMainLooper())
        }
        return providers.isNotEmpty()
    }

    override fun onLocationChanged(location: Location) {
        val previous = lastFix
        if (previous == null || location.accuracy <= previous.accuracy ||
            location.elapsedRealtimeNanos - previous.elapsedRealtimeNanos > TimeUnit.SECONDS.toNanos(10)) {
            lastFix = location
        }
    }

    @Deprecated("Required for older Android versions")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    override fun onProviderEnabled(provider: String) = Unit
    override fun onProviderDisabled(provider: String) {
        if (manager.getProviders(true).none { it == LocationManager.GPS_PROVIDER || it == LocationManager.NETWORK_PROVIDER }) {
            stopSelf()
        }
    }

    private fun sharingNotification(): Notification {
        val stop = PendingIntent.getService(
            this, 12, Intent(this, GameLocationService::class.java).setAction(stopAction),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, GameNotifications.sharingChannel)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle(getString(R.string.location_notification_title))
            .setContentText(getString(R.string.location_explanation_short))
            .setContentIntent(GameNotifications.openGame(this))
            .setOngoing(true)
            .addAction(0, getString(R.string.stop_location), stop)
            .build()
    }

    override fun onDestroy() {
        job.cancel()
        manager.removeUpdates(this)
        val room = session
        val id = shareId
        if (room != null && id != null) {
            cleanup.launch {
                try {
                    room.action("stop_share", JSONObject().put("id", id))
                } catch (_: IOException) {
                    // The server stops returning stale positions even if the device lost its connection.
                }
            }
        }
        if (status.value.error == null) status.value = SharingStatus()
        super.onDestroy()
    }

    internal data class SharingStatus(val code: String? = null, val error: Int? = null)

    companion object {
        private const val stopAction = "com.example.manhunt.STOP_SHARING"
        private val cleanup = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val status = MutableStateFlow(SharingStatus())
        internal val sharing = status.asStateFlow()

        internal fun start(context: Context, session: RoomSession) {
            status.value = SharingStatus()
            ContextCompat.startForegroundService(context, Intent(context, GameLocationService::class.java)
                .putExtra("code", session.code)
                .putExtra("token", session.playerToken))
        }

        internal fun stop(context: Context, code: String) {
            if (status.value.code == code) {
                status.value = SharingStatus()
                context.stopService(Intent(context, GameLocationService::class.java))
            }
        }
    }
}
