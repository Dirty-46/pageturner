package app.pageturner

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * Hintergrund-Dienst ("Foreground Service"), der dafür sorgt, dass die Bluetooth-
 * Verbindung bestehen bleibt – auch bei ausgeschaltetem Bildschirm oder zugeklapptem Handy.
 *
 * Android verlangt dafür eine dauerhafte Benachrichtigung. Die nutzen wir gleich mit:
 * Sie zeigt den Verbindungsstatus und hat Knöpfe für Zurück / Weiter / Beenden.
 *
 * Außerdem kümmert sich der Dienst um die Lautstärketasten bei ausgeschaltetem
 * Bildschirm (siehe [enableVolumeKeys]).
 */
class PageTurnerService : Service() {

    companion object {
        private const val TAG = "PageTurnerService"
        private const val CHANNEL_ID = "connection"
        private const val NOTIFICATION_ID = 1

        const val ACTION_NEXT = "app.pageturner.NEXT"
        const val ACTION_PREVIOUS = "app.pageturner.PREVIOUS"
        const val ACTION_STOP = "app.pageturner.STOP"

        /** Startet den Dienst (mehrfaches Aufrufen schadet nicht). */
        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, PageTurnerService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PageTurnerService::class.java))
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var mediaSession: MediaSession? = null
    private var lastVolumeKeyTime = 0L

    /** Reagiert auf Bluetooth an/aus. */
    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                BluetoothAdapter.STATE_ON -> HidKeyboard.restart(this@PageTurnerService)
                BluetoothAdapter.STATE_TURNING_OFF -> {
                    HidKeyboard.stop()
                    HidKeyboard.start(this@PageTurnerService) // meldet dann "Bluetooth aus"
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        try {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(HidKeyboard.state.value), type)
        } catch (e: Exception) {
            // Passiert z. B., wenn die Bluetooth-Berechtigung fehlt.
            Log.e(TAG, "Foreground-Service konnte nicht starten", e)
            stopSelf()
            return
        }

        ContextCompat.registerReceiver(
            this,
            bluetoothReceiver,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        HidKeyboard.start(this)

        // Benachrichtigung aktualisieren, sobald sich der Verbindungsstatus ändert.
        scope.launch {
            HidKeyboard.state.collect { state ->
                getSystemService(NotificationManager::class.java)
                    .notify(NOTIFICATION_ID, buildNotification(state))
            }
        }
        // Verbindungsart (BLE/klassisch) geändert → Bluetooth-Teil neu starten.
        scope.launch {
            AppSettings.useBle.drop(1).collect { HidKeyboard.restart(this@PageTurnerService) }
        }
        // Lautstärketasten an- oder abschalten, je nach Einstellung.
        scope.launch {
            AppSettings.volumeKeys.collect { enabled ->
                if (enabled) enableVolumeKeys() else disableVolumeKeys()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_NEXT -> Remote.next(this)
            ACTION_PREVIOUS -> Remote.previous(this)
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            // Normaler Start (App geöffnet): ggf. mit dem letzten Reader neu verbinden.
            else -> HidKeyboard.reconnectLastDevice()
        }
        // START_STICKY: Beendet Android den Dienst, startet es ihn später neu.
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        disableVolumeKeys()
        try {
            unregisterReceiver(bluetoothReceiver)
        } catch (_: IllegalArgumentException) {
            // war nicht registriert
        }
        HidKeyboard.stop()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ Lautstärketasten

    /**
     * Lautstärketasten bei ausgeschaltetem Bildschirm abfangen.
     *
     * Trick: Wir melden eine "MediaSession" an, die so tut, als würde sie gerade auf
     * einem externen Gerät abspielen ("Remote Playback"). Android schickt die
     * Lautstärketasten dann an uns statt an den Handy-Lautsprecher – auch bei
     * ausgeschaltetem Bildschirm. Wir machen daraus Weiter / Zurück.
     *
     * Nebenwirkung: Solange das aktiv ist, lässt sich die normale Medienlautstärke
     * nicht mit den Tasten ändern, und Samsung zeigt evtl. eine Medien-Karte an.
     */
    private fun enableVolumeKeys() {
        if (mediaSession != null) return
        val session = MediaSession(this, "PageTurner")
        session.setPlaybackToRemote(object : VolumeProvider(VOLUME_CONTROL_RELATIVE, 100, 50) {
            override fun onAdjustVolume(direction: Int) {
                // Gedrückt halten erzeugt viele Ereignisse schnell hintereinander – dämpfen.
                val now = SystemClock.elapsedRealtime()
                if (now - lastVolumeKeyTime < 250) return
                lastVolumeKeyTime = now
                when {
                    direction > 0 -> Remote.next(this@PageTurnerService)
                    direction < 0 -> Remote.previous(this@PageTurnerService)
                }
            }
        })
        // "Wir spielen gerade ab" – nur dann bekommt die Session die Tasten.
        session.setPlaybackState(
            PlaybackState.Builder()
                .setState(PlaybackState.STATE_PLAYING, 0, 1f)
                .build(),
        )
        session.isActive = true
        mediaSession = session
    }

    private fun disableVolumeKeys() {
        mediaSession?.let {
            it.isActive = false
            it.release()
        }
        mediaSession = null
    }

    // ------------------------------------------------------------------ Benachrichtigung

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Verbindung",
            NotificationManager.IMPORTANCE_LOW, // kein Ton
        ).apply { description = "Zeigt an, ob PageTurner mit dem Reader verbunden ist" }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(state: HidKeyboard.State): android.app.Notification {
        val text = when (state.status) {
            HidKeyboard.Status.CONNECTED -> "Verbunden mit ${state.deviceName ?: "Reader"}"
            HidKeyboard.Status.CONNECTING -> "Verbinde …"
            HidKeyboard.Status.BLUETOOTH_OFF -> "Bluetooth ist aus"
            HidKeyboard.Status.ERROR -> state.message ?: "Fehler"
            else -> "Nicht verbunden"
        }

        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("PageTurner")
            .setContentText(text)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, "Zurück", serviceIntent(ACTION_PREVIOUS, 1))
            .addAction(0, "Weiter", serviceIntent(ACTION_NEXT, 2))
            .addAction(0, "Beenden", serviceIntent(ACTION_STOP, 3))
            .build()
    }

    private fun serviceIntent(action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            this, requestCode,
            Intent(this, PageTurnerService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
