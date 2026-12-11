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
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.io.IOException
import java.util.UUID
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

internal fun Context.hasPreciseGameLocation(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

internal object GameNotifications {
    const val sharingChannel = "game_location"
    private const val roundChannel = "game_round"
    private const val revealChannel = "manhunt_reveal_vibration"
    private const val huntChannel = "manhunt_hunt_start"
    private val revealVibration = longArrayOf(0, 420, 160, 420)
    private val huntVibration = longArrayOf(0, 350)

    fun channels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(
            sharingChannel, context.getString(R.string.location_channel), NotificationManager.IMPORTANCE_LOW
        ))
        manager.createNotificationChannel(NotificationChannel(
            roundChannel, context.getString(R.string.round_channel), NotificationManager.IMPORTANCE_DEFAULT
        ))
        manager.createNotificationChannel(NotificationChannel(
            revealChannel, context.getString(R.string.reveal_channel), NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            vibrationPattern = revealVibration
        })
        manager.createNotificationChannel(NotificationChannel(
            huntChannel, context.getString(R.string.hunt_start_channel), NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            vibrationPattern = huntVibration
        })
    }

    fun canShowSharing(context: Context): Boolean {
        channels(context)
        return NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 26 || context.getSystemService(NotificationManager::class.java)
                .getNotificationChannel(sharingChannel)?.importance != NotificationManager.IMPORTANCE_NONE)
    }

    fun outsideElimination(context: Context, roomCode: String, round: Int) {
        event(context, R.string.outside_notification, R.string.eliminated_outside, "outside:$roomCode:$round")
    }

    fun finished(context: Context, roomCode: String, round: Int) {
        event(context, R.string.round_finished, R.string.round_finished_message, "finished:$roomCode:$round")
    }

    fun huntStarted(context: Context, roomCode: String, round: Int) {
        event(context, R.string.hunt_started_title, R.string.hunt_started_message,
            "hunt:$roomCode:$round", huntChannel, 15_000, huntVibration)
    }

    fun captureRequested(context: Context, request: CaptureRequest) {
        event(context, R.string.capture_notification_title, R.string.capture_notification_message,
            "capture:${request.id}", timeout = request.remainingMillis)
    }

    fun reveal(context: Context, roomCode: String, reveal: String, remainingMillis: Long) {
        event(
            context, R.string.reveal_notification, R.string.reveal_notification_message,
            "reveal:$roomCode:$reveal", revealChannel, remainingMillis, revealVibration
        )
    }

    fun openGame(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 13,
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    @SuppressLint("MissingPermission")
    private fun event(
        context: Context, title: Int, message: Int, eventKey: String,
        channel: String = roundChannel, timeout: Long? = null, vibration: LongArray? = null
    ) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        channels(context)
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(context.getString(title))
            .setContentText(context.getString(message))
            .setContentIntent(openGame(context))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
        timeout?.let(notification::setTimeoutAfter)
        if (Build.VERSION.SDK_INT < 26 && vibration != null) notification.setVibrate(vibration)
        manager.notify(eventKey.hashCode(), notification.build())
    }
}

class GameLocationService : Service(), LocationListener {
    private val job = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var manager: LocationManager
    private var session: RoomSession? = null
    private var shareId: String? = null
    private var roundNumber = 1
    private var lastFix: Location? = null
    private var lastReveal: String? = null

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

        if (!hasPreciseGameLocation() || !GameNotifications.canShowSharing(this)) {
            status.value = SharingStatus(code, R.string.location_unavailable)
            stopSelf()
            return START_NOT_STICKY
        }

        val id = UUID.randomUUID().toString()
        val room = RoomSession(code, token)
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(23, sharingNotification(false), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(23, sharingNotification(false))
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
        roundNumber = intent.getIntExtra("round", 1)
        status.value = SharingStatus(code, running = true)
        job.launch { runTracking(room, id, roundNumber) }
        return START_NOT_STICKY
    }

    private suspend fun runTracking(room: RoomSession, id: String, round: Int) {
        var current: RoundState? = null
        var registered = false
        var notificationPlaying = false
        var notifiedHunt = false
        var lastCaptureRequest: String? = null
        while (hasPreciseGameLocation() && GameNotifications.canShowSharing(this)) {
            try {
                if (!registered) {
                    current = room.state("prepare", JSONObject().put("id", id).put("round", round))
                    registered = true
                }
                val fix = lastFix?.takeIf { it.isUsable(16_000, 120f) }
                    ?: requestLocation(2_000, 120f)?.takeIf { it.isUsable(16_000, 120f) }
                val data = JSONObject().put("id", id).put("round", round)
                if (fix != null) {
                    data.put("accuracy", fix.accuracy.toDouble())
                    data.put("age_ms", fix.ageMillis().coerceIn(0, 16_000))
                    if (current?.playing == true) {
                        data.put("lat", round(fix.latitude * 100_000) / 100_000)
                        data.put("lon", round(fix.longitude * 100_000) / 100_000)
                    }
                }
                val next = room.state("tick", data)
                if (next.number != round) break
                current = next
                if (next.playing != notificationPlaying) {
                    notificationPlaying = next.playing
                    getSystemService(NotificationManager::class.java).notify(23, sharingNotification(next.playing))
                }
                status.value = SharingStatus(room.code, running = true)
                val caught = next.players.firstOrNull { it.isMe }?.caught
                if (caught == "outside") GameNotifications.outsideElimination(this, room.code, round)
                if (next.ended) {
                    GameNotifications.finished(this, room.code, round)
                    break
                }
                if (caught != null) break
                if (next.huntJustStarted && !notifiedHunt) {
                    notifiedHunt = true
                    GameNotifications.huntStarted(this, room.code, round)
                }
                next.captureRequest?.takeIf { it.id != lastCaptureRequest }?.let {
                    lastCaptureRequest = it.id
                    GameNotifications.captureRequested(this, it)
                }
                val reveal = next.reveal
                if (next.isHunter && next.revealMillis > 0 && reveal != null && reveal != lastReveal) {
                    lastReveal = reveal
                    GameNotifications.reveal(this, room.code, reveal, next.revealMillis)
                }
            } catch (_: RoomNotFoundException) {
                break
            } catch (_: RoundActionException) {
                break
            } catch (_: IOException) {
                status.value = SharingStatus(room.code, R.string.room_network_error, running = true)
            }
            delay(5_000)
        }
        stopSelf()
    }

    @SuppressLint("MissingPermission")
    private fun listenForLocation(): Boolean {
        val listening = activeLocationProviders(manager).mapNotNull { provider ->
            try {
                manager.requestLocationUpdates(provider, 4_000L, 0f, this, Looper.getMainLooper())
                provider
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        lastFix = recentLocation(12_000, 120f)
        return listening.isNotEmpty()
    }

    override fun onLocationChanged(location: Location) {
        val previous = lastFix
        if (location.isUsable(16_000, 120f) &&
            (previous == null || location.elapsedRealtimeNanos > previous.elapsedRealtimeNanos)) {
            lastFix = location
        }
    }

    @Deprecated("Required for older Android versions")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    override fun onProviderEnabled(provider: String) = Unit
    override fun onProviderDisabled(provider: String) {
        if (activeLocationProviders(manager).isEmpty()) {
            stopSelf()
        }
    }

    private fun sharingNotification(playing: Boolean): Notification {
        val stop = PendingIntent.getService(
            this, 12, Intent(this, GameLocationService::class.java).setAction(stopAction),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, GameNotifications.sharingChannel)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle(getString(if (playing) R.string.location_notification_title else R.string.gps_preparing))
            .setContentText(getString(if (playing) R.string.location_explanation_short else R.string.gps_lobby_privacy))
            .setContentIntent(GameNotifications.openGame(this))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .addAction(0, getString(if (playing) R.string.leave_lobby else R.string.stop_location), stop)
            .build()
    }

    override fun onDestroy() {
        job.cancel()
        manager.removeUpdates(this)
        val room = session
        val id = shareId
        val round = roundNumber
        if (room != null && id != null) {
            cleanup.launch {
                try {
                    val final = room.state("withdraw", JSONObject().put("id", id).put("round", round))
                    if (final.ended) GameNotifications.finished(this@GameLocationService, room.code, round)
                } catch (_: IOException) {
                    // The server expires stale points if the phone loses its connection.
                }
            }
        }
        if (status.value.error == null) status.value = SharingStatus()
        else status.value = status.value.copy(running = false)
        super.onDestroy()
    }

    internal data class SharingStatus(val code: String? = null, val error: Int? = null, val running: Boolean = false)

    companion object {
        private const val stopAction = "com.example.manhunt.STOP_SHARING"
        private val cleanup = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val status = MutableStateFlow(SharingStatus())
        internal val sharing = status.asStateFlow()

        internal fun start(context: Context, session: RoomSession, round: Int) {
            status.value = SharingStatus()
            ContextCompat.startForegroundService(context, Intent(context, GameLocationService::class.java)
                .putExtra("code", session.code)
                .putExtra("token", session.playerToken)
                .putExtra("round", round))
        }

        internal fun stop(context: Context, code: String) {
            if (status.value.code == code) {
                status.value = SharingStatus()
                context.stopService(Intent(context, GameLocationService::class.java))
            }
        }
    }
}
