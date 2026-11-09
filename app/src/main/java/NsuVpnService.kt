package com.example.nsu_vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.nsu_vpn.vpn.AmneziaManager
import java.util.concurrent.Executors

/**
 * NsuVpnService - держит туннель живым.
 *
 * Сам tun-интерфейс поднимает системный VpnService из библиотеки AmneziaWG,
 * а этот сервис нужен только для постоянного уведомления, чтобы Android
 * не убил процесс с запущенным туннелем.
 */
class NsuVpnService : Service() {

    companion object {
        private const val TAG = "NsuVpnService"
        private const val NOTIFICATION_ID = 1
        private const val CHANNEL_ID = "nsu_vpn_channel"
    }

    private var manager: AmneziaManager? = null

    // Все операции с туннелем идут в одном потоке и по очереди:
    // движок AmneziaWG не рассчитан на одновременные вызовы.
    private val worker = Executors.newSingleThreadExecutor()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        manager = AmneziaManager(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundNotification()

        val registration = VpnNetworksState.registration
        val privateKey = VpnNetworksState.devicePrivateKey

        if (registration == null || privateKey.isEmpty()) {
            Log.w(TAG, "Нет данных для туннеля — соединение не поднято")
            stopSelf()
            return START_NOT_STICKY
        }

        // Подъём туннеля блокирует поток (ждёт создания системного VpnService),
        // поэтому уводим его с главного потока — иначе будет взаимная блокировка.
        worker.execute {
            try {
                val config = AmneziaManager.buildConfig(registration, privateKey)
                manager?.up(config)
                onMain { VpnConnectionState.update(true) }
            } catch (e: Exception) {
                Log.e(TAG, "Не удалось поднять туннель", e)
                onMain { VpnConnectionState.update(false) }
                stopSelf()
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        // shutdown() даст уже поставленной задаче завершиться, но новые не примет.
        worker.execute { manager?.down() }
        worker.shutdown()

        VpnConnectionState.update(false)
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
                description = "Уведомление о статусе VPN-соединения"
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
            .setContentTitle("NSU VPN подключён")
            .setContentText("Соединение защищено")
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
