package com.example.slideremote

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationAttributes
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme

class MainActivity : ComponentActivity() {
    private lateinit var controller: HidController
    private var granted by mutableStateOf(false)
    private var lastBack = 0L

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasPermissions()
        if (granted) (application as SlideRemoteApp).enter()
    }
    private val pickLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) (application as SlideRemoteApp).notes.import(uri)
    }
    private val enableLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    private val discoverableLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {}

    private fun hasPermissions() = PERMISSIONS.all {
        checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = (application as SlideRemoteApp).controller
        val bar = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(bar, bar)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        granted = hasPermissions()
        if (!granted) permLauncher.launch(PERMISSIONS)

        // 離れると接続が切れるので、2秒以内に2回戻ると終了
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val now = SystemClock.elapsedRealtime()
                if (now - lastBack < 2000) {
                    finish()
                } else {
                    lastBack = now
                    Toast.makeText(this@MainActivity, "もう一度戻ると終了します", Toast.LENGTH_SHORT).show()
                }
            }
        })

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                SlideRemoteScreen(
                    controller = controller,
                    notes = (application as SlideRemoteApp).notes,
                    onPickFile = { pickLauncher.launch(arrayOf("*/*")) },
                    granted = granted,
                    onRequestPermission = { permLauncher.launch(PERMISSIONS) },
                    onOpenSettings = {
                        startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
                        )
                    },
                    onEnableBluetooth = { enableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
                    onDiscoverable = {
                        discoverableLauncher.launch(
                            Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                                .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300),
                        )
                    },
                    onConnectedVibrate = { vibrate() },
                    onLostVibrate = { vibrateLost() },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        granted = hasPermissions()
        if (granted) (application as SlideRemoteApp).enter()
    }

    override fun onStop() {
        val app = application as SlideRemoteApp
        if (isFinishing) app.shutdown() else app.leave()
        super.onStop()
    }

    private fun vibrate() {
        val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager ?: return
        vm.defaultVibrator.vibrate(VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    /** 切断の知らせ：強く3回。触覚の設定が弱くても気づけるよう、アラーム扱いにする */
    private fun vibrateLost() {
        val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager ?: return
        val effect = VibrationEffect.createWaveform(
            longArrayOf(0, 400, 150, 400, 150, 400), intArrayOf(0, 255, 0, 255, 0, 255), -1,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vm.defaultVibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            vm.defaultVibrator.vibrate(effect)
        }
    }

    // 音量キーでスライド操作。音量パネルを出さないよう常に消費する
    @SuppressLint("RestrictedApi") // super 呼び出しのみ（androidx の誤検出）
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val key = when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> HidKeyboard.KEY_LEFT
            KeyEvent.KEYCODE_VOLUME_DOWN -> HidKeyboard.KEY_RIGHT
            else -> return super.dispatchKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) controller.send(key)
        return true
    }

    private companion object {
        val PERMISSIONS = arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
    }
}
