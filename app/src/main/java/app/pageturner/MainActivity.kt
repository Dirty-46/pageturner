package app.pageturner

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import app.pageturner.ui.DeviceDialog
import app.pageturner.ui.MainScreen
import app.pageturner.ui.PageTurnerTheme
import app.pageturner.ui.SettingsScreen
import app.pageturner.ui.TestScreen

/**
 * Die einzige Activity der App. Sie
 * - fragt die Berechtigungen ab und startet dann den Hintergrund-Dienst,
 * - zeigt die Oberfläche (Hauptscreen, Einstellungen, Testmodus),
 * - fängt die Lautstärketasten ab, solange die App im Vordergrund ist.
 */
class MainActivity : ComponentActivity() {

    private enum class Screen { MAIN, SETTINGS, TEST }

    /** true, sobald alle nötigen Bluetooth-Berechtigungen erteilt sind. */
    private val permissionsGranted = mutableStateOf(false)

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            checkPermissionsAndStart()
        }

    /** Für "Handy sichtbar machen" und "Bluetooth einschalten" – Ergebnis egal. */
    private val bluetoothRequestLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            PageTurnerTheme {
                val hidState by HidKeyboard.state.collectAsState()
                val keepScreenOn by AppSettings.keepScreenOn.collectAsState()
                val showOnLock by AppSettings.showOnLockScreen.collectAsState()
                val hasPermissions by permissionsGranted
                val useBle by AppSettings.useBle.collectAsState()

                var screen by rememberSaveable { mutableStateOf(Screen.MAIN) }
                var showDevices by rememberSaveable { mutableStateOf(false) }

                // Fenster-Optionen anwenden, wenn sich die Einstellungen ändern.
                LaunchedEffect(keepScreenOn) {
                    if (keepScreenOn) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }
                LaunchedEffect(showOnLock) { setShowWhenLocked(showOnLock) }

                // Zurück-Geste: von Einstellungen/Test zurück zum Hauptscreen.
                BackHandler(enabled = screen != Screen.MAIN) {
                    screen = if (screen == Screen.TEST) Screen.SETTINGS else Screen.MAIN
                }

                when (screen) {
                    Screen.MAIN -> MainScreen(
                        state = hidState,
                        hasPermissions = hasPermissions,
                        onPrevious = { Remote.previous(this) },
                        onNext = { Remote.next(this) },
                        onOpenDevices = { showDevices = true },
                        onOpenSettings = { screen = Screen.SETTINGS },
                        onRequestPermissions = { requestPermissionsOrOpenSettings() },
                    )
                    Screen.SETTINGS -> SettingsScreen(
                        onBack = { screen = Screen.MAIN },
                        onOpenTest = { screen = Screen.TEST },
                    )
                    Screen.TEST -> TestScreen(
                        state = hidState,
                        onSend = { key -> Remote.send(this, key) },
                        onBack = { screen = Screen.SETTINGS },
                    )
                }

                if (showDevices) {
                    DeviceDialog(
                        state = hidState,
                        loadDevices = { HidKeyboard.bondedDevices() },
                        onConnect = { device: BluetoothDevice -> HidKeyboard.connect(device) },
                        onDisconnect = { HidKeyboard.disconnect() },
                        ble = useBle,
                        onMakeDiscoverable = {
                            if (useBle) HidKeyboard.makeVisible() else makeDiscoverable()
                        },
                        onEnableBluetooth = { enableBluetooth() },
                        onDismiss = { showDevices = false },
                    )
                }
            }
        }

        checkPermissionsAndStart(askIfMissing = true)
    }

    override fun onResume() {
        super.onResume()
        // Bei jedem Öffnen: Dienst sicherstellen (verbindet ggf. automatisch neu).
        if (permissionsGranted.value) PageTurnerService.start(this)
    }

    // ------------------------------------------------------------------ Lautstärketasten (App sichtbar)

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (isVolumeKey(keyCode) && AppSettings.volumeKeys.value) {
            // repeatCount > 0 = Taste wird gehalten → nur einmal blättern
            if (event.repeatCount == 0) {
                if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) Remote.next(this) else Remote.previous(this)
            }
            return true // Ereignis verbraucht: Lautstärke ändert sich nicht
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (isVolumeKey(keyCode) && AppSettings.volumeKeys.value) return true
        return super.onKeyUp(keyCode, event)
    }

    private fun isVolumeKey(keyCode: Int) =
        keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN

    // ------------------------------------------------------------------ Berechtigungen

    private fun requiredPermissions(): List<String> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Manifest.permission.BLUETOOTH_CONNECT)
            add(Manifest.permission.BLUETOOTH_SCAN)
            add(Manifest.permission.BLUETOOTH_ADVERTISE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun isGranted(permission: String) =
        checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    /**
     * Prüft die Berechtigungen. Pflicht ist nur BLUETOOTH_CONNECT (ohne geht nichts);
     * die anderen sind für "sichtbar machen" bzw. die Benachrichtigung.
     */
    private fun checkPermissionsAndStart(askIfMissing: Boolean = false) {
        val missing = requiredPermissions().filterNot(::isGranted)
        if (missing.isNotEmpty() && askIfMissing) {
            permissionLauncher.launch(missing.toTypedArray())
            return
        }
        permissionsGranted.value = HidKeyboard.hasConnectPermission(this)
        if (permissionsGranted.value) PageTurnerService.start(this)
    }

    /**
     * Erneut fragen. Hat man zweimal abgelehnt, zeigt Android keinen Dialog mehr –
     * dann öffnen wir die App-Einstellungen, wo man es von Hand erlauben kann.
     */
    private fun requestPermissionsOrOpenSettings() {
        val missing = requiredPermissions().filterNot(::isGranted)
        val canAsk = missing.any { shouldShowRequestPermissionRationale(it) }
        if (canAsk || missing.isEmpty()) {
            checkPermissionsAndStart(askIfMissing = true)
        } else {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
            )
        }
    }

    // ------------------------------------------------------------------ Bluetooth-Dialoge

    /** Macht das Handy 2 Minuten lang für andere Geräte (den Reader) sichtbar. */
    private fun makeDiscoverable() {
        val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
            .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)
        try {
            bluetoothRequestLauncher.launch(intent)
        } catch (e: SecurityException) {
            requestPermissionsOrOpenSettings()
        }
    }

    private fun enableBluetooth() {
        try {
            bluetoothRequestLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        } catch (e: SecurityException) {
            requestPermissionsOrOpenSettings()
        }
    }
}
