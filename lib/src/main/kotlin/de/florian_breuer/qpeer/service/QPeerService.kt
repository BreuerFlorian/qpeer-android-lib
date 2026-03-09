package de.florian_breuer.qpeer.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import de.florian_breuer.qpeer.QPeer
import de.florian_breuer.qpeer.QPeerConfig
import de.florian_breuer.qpeer.api.*
import de.florian_breuer.qpeer.util.Logger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/**
 * Abstract foreground service that keeps the QPeer node alive and ensures
 * all messages are received, even when the app is in the background.
 *
 * ## Usage
 *
 * 1. Subclass `QPeerService` in your app:
 *
 * ```kotlin
 * class MyP2PService : QPeerService() {
 *
 *     override fun createConfig(): QPeerConfig = QPeerConfig(
 *         bootstrapNodes = listOf("/ip4/1.2.3.4/tcp/4001/p2p/12D3KooW..."),
 *     )
 *
 *     override fun createNotification(): Notification {
 *         return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
 *             .setContentTitle("QPeer Connected")
 *             .setContentText("P2P connection active")
 *             .setSmallIcon(R.drawable.ic_notification)
 *             .build()
 *     }
 *
 *     override fun onMessageReceived(message: IncomingMessage) {
 *         // Handle incoming messages here — guaranteed delivery
 *     }
 * }
 * ```
 *
 * 2. Declare it in your AndroidManifest.xml:
 *
 * ```xml
 * <service
 *     android:name=".MyP2PService"
 *     android:stopWithTask="false"
 *     android:foregroundServiceType="connectedDevice" />
 * ```
 *
 * 3. Start/bind from your Activity:
 *
 * ```kotlin
 * // Start as foreground service
 * val intent = Intent(this, MyP2PService::class.java)
 * ContextCompat.startForegroundService(this, intent)
 *
 * // Or bind to access QPeer directly
 * bindService(intent, connection, Context.BIND_AUTO_CREATE)
 * ```
 */
abstract class QPeerService : Service(), QPeerListener {

    companion object {
        const val NOTIFICATION_CHANNEL_ID = "qpeer_service"
        const val NOTIFICATION_ID = 29384

        const val ACTION_START = "de.florian_breuer.qpeer.service.START"
        const val ACTION_STOP = "de.florian_breuer.qpeer.service.STOP"
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var _qpeer: QPeer? = null
    private var networkMonitor: NetworkMonitor? = null

    /** Access the QPeer instance managed by this service. */
    val qpeer: QPeer
        get() = _qpeer ?: error("Service not started yet")

    /** Whether the QPeer node is initialized and running. */
    val isRunning: Boolean
        get() = _qpeer?.state?.value?.isRunning == true

    private val binder = LocalBinder()

    inner class LocalBinder : Binder() {
        val service: QPeerService get() = this@QPeerService
    }

    // ─── Lifecycle ───────────────────────────────────────────────

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }

        startForegroundWithNotification()
        startNode()

        // Restart if killed by the system
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // Re-deliver start command so the service survives task removal on
        // OEM builds that aggressively kill background processes.
        val restartIntent = Intent(applicationContext, this::class.java)
        applicationContext.startForegroundService(restartIntent)
    }

    override fun onDestroy() {
        stopNode()
        serviceScope.cancel()
        super.onDestroy()
    }

    // ─── Abstract / overridable ──────────────────────────────────

    /**
     * Provide the QPeerConfig for this service.
     * Called once when the service starts.
     */
    abstract fun createConfig(): QPeerConfig

    /**
     * Build the foreground notification displayed while the service runs.
     * Use [NOTIFICATION_CHANNEL_ID] as the channel.
     *
     * You can call [updateNotification] later to change it.
     */
    abstract fun createNotification(): Notification

    /**
     * Called when the notification channel is being created.
     * Override to customize the channel name/description.
     */
    open fun onCreateNotificationChannel(channel: NotificationChannel) {
        channel.description = "Keeps the P2P connection alive"
    }

    /**
     * Called when the QPeer node has started successfully.
     */
    open fun onNodeStarted(qpeer: QPeer) {}

    /**
     * Called when the QPeer node failed to start.
     */
    open fun onNodeStartFailed(error: Throwable) {}

    /**
     * Called when network connectivity changes.
     * Default behavior: triggers reconnection when network becomes available.
     */
    open fun onNetworkAvailable() {
        val q = _qpeer ?: return
        if (!q.state.value.isRunning) return
        if (!q.isConnected) {
            serviceScope.launch {
                try {
                    val desktopPeerId = q.allowedPeers.firstOrNull()?.peerId ?: return@launch
                    q.reconnect(desktopPeerId)
                } catch (e: Exception) {
                    Logger.w("Reconnect on network change failed", e)
                }
            }
        }
    }

    /**
     * Called when network connectivity is lost.
     */
    open fun onNetworkLost() {}

    // ─── QPeerListener callbacks (override in subclass) ──────────

    override fun onStateChanged(state: QPeerState) {}
    override fun onPeerConnected(peer: PeerInfo) {}
    override fun onPeerDisconnected(peer: PeerInfo) {}
    override fun onMessageReceived(message: IncomingMessage) {}
    override fun onPairingCodeAvailable(pin: String) {}
    override fun onError(error: QPeerException) {}

    // ─── Notification helpers ────────────────────────────────────

    /**
     * Update the foreground notification (e.g. to show connection status).
     */
    fun updateNotification(notification: Notification) {
        val nm = getSystemService(NotificationManager::class.java)
        nm?.notify(NOTIFICATION_ID, notification)
    }

    // ─── Internal ────────────────────────────────────────────────

    private fun startForegroundWithNotification() {
        val notification = createNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startNode() {
        if (_qpeer != null) return

        val config = createConfig()
        val peer = QPeer.create(this, config)
        peer.addListener(this)
        _qpeer = peer

        // Start network monitoring
        networkMonitor = NetworkMonitor(this) { available ->
            if (available) onNetworkAvailable() else onNetworkLost()
        }.also { it.register() }

        serviceScope.launch {
            try {
                peer.start()

                // Keep collecting messages in the service scope so they're never lost
                peer.messages
                    .onEach { msg -> onMessageReceived(msg) }
                    .launchIn(serviceScope)

                onNodeStarted(peer)
            } catch (e: Exception) {
                Logger.e("Failed to start QPeer node in service", e)
                onNodeStartFailed(e)
            }
        }
    }

    private fun stopNode() {
        networkMonitor?.unregister()
        networkMonitor = null

        _qpeer?.let { q ->
            q.removeListener(this)
            q.stop()
        }
        _qpeer = null
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(NOTIFICATION_CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            "QPeer Connection",
            NotificationManager.IMPORTANCE_LOW,
        )
        onCreateNotificationChannel(channel)
        nm.createNotificationChannel(channel)
    }
}
