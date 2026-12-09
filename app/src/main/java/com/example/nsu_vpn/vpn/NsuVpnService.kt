package com.example.nsu_vpn.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.nsu_vpn.AppContainer
import com.example.nsu_vpn.MainActivity
import com.example.nsu_vpn.data.remote.ApiException
import com.example.nsu_vpn.model.VpnConnection
import com.example.nsu_vpn.session.SessionState
import com.example.nsu_vpn.vpn.AmneziaManager
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/**
 * Owns the tunnel lifecycle, foreground notification, heartbeat and server disconnect.
 * AmneziaWG supplies the underlying system VpnService and tun interface.
 */
class NsuVpnService : Service() {

    companion object {
        private const val TAG = "NsuVpnService"
        private const val NOTIFICATION_ID = 1
        private const val CHANNEL_ID = "nsu_vpn_channel"
        private const val HEARTBEAT_INTERVAL_SECONDS = 10L

        // Общая очередь не допускает одновременные UP/DOWN у разных экземпляров сервиса.
        private val worker = Executors.newSingleThreadScheduledExecutor()
        private var activeService: NsuVpnService? = null
        private var generation = 0

        suspend fun stop(context: android.content.Context): Boolean {
            val completion = withContext(Dispatchers.Main) {
                val pending = activeService?.stopped
                context.stopService(Intent(context, NsuVpnService::class.java))
                pending
            }
            return completion?.await() ?: true
        }
    }

    private var manager: AmneziaManager? = null
    private var connection: VpnConnection? = null
    private var heartbeatJob: ScheduledFuture<*>? = null
    private val stopped = CompletableDeferred<Boolean>()
    private var serviceGeneration = 0
    @Volatile private var closing = false

    override fun onCreate() {
        super.onCreate()
        activeService = this
        serviceGeneration = ++generation
        VpnConnectionState.isStopping = false
        createNotificationChannel()
        manager = AmneziaManager(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundNotification()
        if (connection != null || closing) return START_NOT_STICKY
        val snapshot = VpnConnectionState.pendingConnection
        VpnConnectionState.pendingConnection = null
        if (snapshot == null || snapshot.token != SessionState.authToken) {
            stopSelf()
            return START_NOT_STICKY
        }
        connection = snapshot
        VpnConnectionState.isConnecting = true
        VpnConnectionState.error = null

        worker.execute {
            if (!closing) {
                try {
                    manager?.up(AmneziaManager.buildConfig(snapshot.registration, snapshot.privateKey))
                    var lastSuccess = SystemClock.elapsedRealtime()
                    if (!closing) heartbeatJob = worker.scheduleWithFixedDelay({
                        if (!closing) {
                            try {
                                runBlocking { AppContainer.vpnDevices.heartbeat(snapshot.networkId, snapshot.publicKey, snapshot.token) }
                                lastSuccess = SystemClock.elapsedRealtime()
                                onMain {
                                    if (!closing && SessionState.authToken == snapshot.token) {
                                        VpnConnectionState.isConnecting = false
                                        VpnConnectionState.update(snapshot)
                                    }
                                }
                            } catch (e: Exception) {
                                Log.w(TAG, "Heartbeat не подтверждён: ${e.javaClass.simpleName}")
                                val rejected = e is ApiException && e.statusCode in listOf(401, 403, 404)
                                if (rejected || SystemClock.elapsedRealtime() - lastSuccess >= 90_000) {
                                    onMain {
                                        if (!closing) {
                                            VpnConnectionState.error = "VPN connection could not be confirmed"
                                            stopSelf()
                                        }
                                    }
                                }
                            }
                        }
                    }, 0, HEARTBEAT_INTERVAL_SECONDS, TimeUnit.SECONDS)
                } catch (e: Exception) {
                    Log.e(TAG, "Не удалось поднять туннель", e)
                    onMain {
                        if (!closing) {
                            VpnConnectionState.error = "Could not start VPN"
                            stopSelf()
                        }
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        closing = true
        VpnConnectionState.isStopping = true
        VpnConnectionState.isConnecting = false
        VpnConnectionState.update(null)
        val snapshot = connection
        worker.execute {
            heartbeatJob?.cancel(false)
            var success = true
            try {
                manager?.down()
            } catch (e: Exception) {
                success = false
                Log.e(TAG, "Не удалось погасить туннель", e)
            }
            if (snapshot != null) {
                try {
                    runBlocking { AppContainer.vpnDevices.disconnect(snapshot.networkId, snapshot.publicKey, snapshot.token) }
                } catch (e: Exception) {
                    success = false
                    Log.w(TAG, "Сервер не подтвердил отключение: ${e.javaClass.simpleName}")
                }
            }
            onMain {
                if (activeService === this) activeService = null
                if (serviceGeneration == generation) VpnConnectionState.isStopping = false
                stopped.complete(success)
            }
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** Обновляет состояние UI в главном потоке. */
    private fun onMain(block: () -> Unit) {
        android.os.Handler(mainLooper).post(block)
    }

    /** Создаёт канал уведомлений. */
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "NSU VPN",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "VPN connection status"
            }

            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    /** Собирает уведомление «NSU VPN подключён» и поднимает foreground-сервис. */
    private fun startForegroundNotification() {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("NSU VPN")
            .setContentText("VPN service is running")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }
}
