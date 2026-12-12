package com.example.slideremote

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppQosSettings
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executor

sealed interface UiState {
    data object Stopped : UiState
    data object PermissionMissing : UiState
    data object BluetoothOff : UiState
    data object Registering : UiState
    data object NoPc : UiState
    data object RegisterFailed : UiState
    data class Disconnected(val name: String?) : UiState
    data class Connecting(val name: String?) : UiState
    data class Connected(val name: String) : UiState
}

/** 切断の記録（アプリを終了すると消える） */
data class Drops(val count: Int = 0, val lastMillis: Long = 0)

data class BondedPc(val device: BluetoothDevice, val name: String, val isComputer: Boolean)

/**
 * Bluetooth HID（キーボード）の全てを持つ。メインスレッド専用。
 * 権限は start() で確認し、実行中に外されたら SecurityException を捕まえて PermissionMissing にする。
 */
@SuppressLint("MissingPermission")
class HidController(private val app: Context) {

    /** registerApp 1回分の世代。古いコールバックは session !== s で捨てる */
    private class Session {
        var hid: BluetoothHidDevice? = null
        var registered = false
        var closed = false
    }

    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executor { handler.post(it) }
    private val prefs = app.getSharedPreferences("slide_remote", Context.MODE_PRIVATE)
    private val sendToken = Any()

    private val _state = MutableStateFlow<UiState>(UiState.Stopped)
    val state: StateFlow<UiState> = _state

    /** 押下の送信に失敗したとき */
    private val _sendFailures = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val sendFailures: SharedFlow<Unit> = _sendFailures

    /** 意図しない切断の記録 */
    private val _drops = MutableStateFlow(Drops())
    val drops: StateFlow<Drops> = _drops

    /** 意図せず切れた瞬間（振動用） */
    private val _lost = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val lost: SharedFlow<Unit> = _lost

    /** つながってもすぐ切れるのが続いている */
    private val _unstable = MutableStateFlow(false)
    val unstable: StateFlow<Boolean> = _unstable
    private var stable = false
    private var shortCount = 0
    private val stableTask = Runnable {
        stable = true
        attempt = 0
        setShortCount(0)
        log("安定")
    }

    private fun setShortCount(n: Int) {
        shortCount = n
        _unstable.value = n >= 3
    }

    /** 接続の記録（機器の名前や番号は入れない） */
    private val logs = ArrayDeque<String>()

    private fun log(s: String) {
        logs.addLast(SimpleDateFormat("HH:mm:ss.SSS", Locale.JAPAN).format(Date()) + " " + s)
        while (logs.size > 120) logs.removeFirst()
    }

    fun note(s: String) = log(s)

    fun logText(): String =
        "版 ${BuildConfig.VERSION_NAME} / ${Build.MANUFACTURER} ${Build.MODEL} / Android ${Build.VERSION.RELEASE}\n" +
            logs.joinToString("\n")

    private fun tag(d: BluetoothDevice) = guard {
        (if (d == target) "相手" else "別の機器") + " 登録=${d.bondState} 種類=${d.bluetoothClass?.majorDeviceClass}"
    } ?: ""

    fun clearDrops() { _drops.value = Drops() }

    private fun recordDrop() {
        _drops.value = Drops(_drops.value.count + 1, System.currentTimeMillis())
        log(if (stable) "切断" else "すぐ切断")
        // 激しく切れている間は振動しない
        if (stable) _lost.tryEmit(Unit)
    }

    private var started = false
    private var session: Session? = null
    private var target: BluetoothDevice? = null
    private var connected: BluetoothDevice? = null
    private var connecting = false
    private var attempt = 0
    private var retryTask: Runnable? = null
    private var receiverRegistered = false

    private val gate = KeyGate()
    private val _debounce = MutableStateFlow(prefs.getBoolean(KEY_DEBOUNCE, true))
    /** 0.3秒以内の連続入力を無視するか */
    val debounce: StateFlow<Boolean> = _debounce

    fun setDebounce(on: Boolean) {
        _debounce.value = on
        prefs.edit().putBoolean(KEY_DEBOUNCE, on).apply()
    }

    private val keyQueue = ArrayDeque<Byte>()
    private var busy = false

    private val adapter: BluetoothAdapter?
        get() = app.getSystemService(BluetoothManager::class.java)?.adapter

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!started) return
            if (intent.action != BluetoothAdapter.ACTION_STATE_CHANGED) {
                @Suppress("DEPRECATION")
                val d = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
                // 電波のつながり（ACL）ごと切れたのか、キーボードだけ切れたのかを見分ける
                when (intent.action) {
                    BluetoothDevice.ACTION_ACL_CONNECTED -> log("電波 接続 ${tag(d)}")
                    BluetoothDevice.ACTION_ACL_DISCONNECTED -> log("電波 切断 ${tag(d)}")
                    BluetoothDevice.ACTION_BOND_STATE_CHANGED -> log("登録の変化 ${tag(d)}")
                }
                return
            }
            log("Bluetooth状態=${intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)}")
            when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                BluetoothAdapter.STATE_OFF -> {
                    teardown()
                    _state.value = UiState.BluetoothOff
                }
                BluetoothAdapter.STATE_ON -> if (session == null) begin()
            }
        }
    }

    private inline fun <T> guard(block: () -> T): T? =
        try {
            block()
        } catch (e: SecurityException) {
            shutdown()
            _state.value = UiState.PermissionMissing
            null
        }

    private fun hasPermission() =
        app.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    // ---- 開始・停止 ----

    fun start() {
        if (started) {
            note("画面に戻った")
            // 離れている間に登録が消えていたら、すぐ登録し直す
            if (session?.registered != true) reconnectNow()
            return
        }
        if (!hasPermission()) {
            _state.value = UiState.PermissionMissing
            return
        }
        started = true
        log("開始")
        if (!receiverRegistered) {
            ContextCompat.registerReceiver(
                app, stateReceiver,
                IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED).apply {
                    addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                    addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
                    addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
                },
                ContextCompat.RECEIVER_EXPORTED, // Bluetooth プロセスからも届くように（保護された放送なので安全）
            )
            receiverRegistered = true
        }
        begin()
    }

    fun stop() {
        log("停止")
        setShortCount(0)
        shutdown()
        _state.value = UiState.Stopped
    }

    private fun shutdown() {
        started = false
        teardown()
        if (receiverRegistered) {
            receiverRegistered = false
            try { app.unregisterReceiver(stateReceiver) } catch (_: IllegalArgumentException) {}
        }
        target = null
    }

    /** 再試行・送信キューを止め、プロファイルを解放する（状態は呼び出し側が決める） */
    private fun teardown() {
        cancelRetry()
        val pressedOn = connected.takeIf { busy }
        clearSendState()
        // 使用中に Bluetooth のオフや登録解除で切れた場合。画面を離れたとき（started=false）は数えない
        if (started && connected != null) recordDrop()
        connected = null
        connecting = false
        stable = false
        handler.removeCallbacks(stableTask)
        val s = session ?: return
        session = null
        s.closed = true
        val hid = s.hid
        s.hid = null
        if (hid != null) {
            try {
                // 押したままで終わらないように
                if (pressedOn != null) hid.sendReport(pressedOn, HidKeyboard.REPORT_ID, HidKeyboard.releaseReport())
                hid.unregisterApp() // 登録の返事待ちでも必ず解除する
                adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid)
            } catch (_: SecurityException) {
            } catch (_: RuntimeException) {
            }
        }
    }

    private fun begin() {
        val ad = adapter
        if (ad == null || !ad.isEnabled) {
            _state.value = UiState.BluetoothOff
            return
        }
        _state.value = UiState.Registering
        val s = Session()
        session = s
        // HID 非対応の端末では返事が来ないことがある
        handler.postDelayed({ if (session === s && !s.registered) registrationFailed() }, REGISTER_TIMEOUT_MS)
        val ok = guard {
            ad.getProfileProxy(app, object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                    val hid = proxy as? BluetoothHidDevice ?: return
                    if (session !== s || s.closed) {
                        // 止めた後に遅れて届いたものは閉じる
                        try { ad.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid) } catch (_: RuntimeException) {}
                        return
                    }
                    s.hid = hid
                    registerApp(s, hid)
                }

                override fun onServiceDisconnected(profile: Int) {
                    if (session !== s) return
                    s.hid = null
                    s.registered = false
                    registrationFailed()
                }
            }, BluetoothProfile.HID_DEVICE)
        }
        if (ok == false) registrationFailed()
    }

    private fun registerApp(s: Session, hid: BluetoothHidDevice) {
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "Slide Remote", "PowerPoint remote", "SlideRemote",
            BluetoothHidDevice.SUBCLASS1_KEYBOARD, HidKeyboard.DESCRIPTOR,
        )
        // 既定値まかせだと不安定な端末があるため、一般的なキーボードの値を明示する
        val qos = BluetoothHidDeviceAppQosSettings(
            BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT, 800, 9, 0, 11250, BluetoothHidDeviceAppQosSettings.MAX,
        )
        val ok = guard { hid.registerApp(sdp, null, qos, executor, callback(s)) }
        if (ok == false) registrationFailed()
    }

    /** 登録の失敗：作り直しをバックオフで繰り返す */
    private fun registrationFailed() {
        if (!started) return
        log("キーボード登録の失敗・解除")
        teardown()
        _state.value = UiState.RegisterFailed
        scheduleRetry {
            if (started && session == null) begin()
        }
    }

    // ---- コールバック ----

    private fun callback(s: Session) = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            if (session !== s) return
            log("キーボード登録=$registered")
            if (!registered) {
                s.registered = false
                registrationFailed()
                return
            }
            s.registered = true
            if (shortCount == 0) attempt = 0
            val hid = s.hid ?: return
            val existing = guard { hid.connectedDevices.firstOrNull() }
            if (existing != null) {
                adopt(existing)
                return
            }
            val saved = prefs.getString(KEY_ADDRESS, null)
            val bonded = saved?.let { addr -> guard { adapter?.bondedDevices?.firstOrNull { it.address == addr } } }
            if (bonded == null) {
                _state.value = UiState.NoPc
            } else {
                target = bonded
                connectTarget()
            }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            if (session !== s) return
            log("状態=$state（0切断 1接続中 2接続 3切断中） ${tag(device)}")
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> adopt(device)
                BluetoothProfile.STATE_CONNECTING -> {
                    if (target != null && target != device) return
                    target = device
                    cancelRetry()
                    markConnecting()
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    var short = false
                    if (device == connected) {
                        recordDrop()
                        short = !stable
                        stable = false
                        handler.removeCallbacks(stableTask)
                        setShortCount(if (short) shortCount + 1 else 0)
                        connected = null
                        clearSendState()
                    }
                    if (device != target) return
                    connecting = false
                    handler.removeCallbacks(watchdog)
                    _state.value = UiState.Disconnected(nameOf(device))
                    if (short) scheduleRetry(ReconnectPolicy.unstableDelayMs(shortCount)) { connectTarget() }
                    else scheduleRetry { connectTarget() }
                }
            }
        }

        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            if (session !== s) return
            log("GetReport type=$type id=$id")
            guard {
                val hid = s.hid ?: return@guard
                when {
                    id.toInt() != HidKeyboard.REPORT_ID && id.toInt() != 0 ->
                        hid.reportError(device, BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID)
                    type == BluetoothHidDevice.REPORT_TYPE_INPUT -> hid.replyReport(device, type, id, HidKeyboard.releaseReport())
                    type == BluetoothHidDevice.REPORT_TYPE_OUTPUT -> hid.replyReport(device, type, id, ByteArray(1))
                    else -> hid.reportError(device, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ)
                }
            }
        }

        override fun onSetReport(device: BluetoothDevice, type: Byte, id: Byte, data: ByteArray?) {
            if (session !== s) return
            log("SetReport type=$type id=$id")
            guard { s.hid?.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS) }
        }

        override fun onSetProtocol(device: BluetoothDevice, protocol: Byte) {
            if (session === s) log("SetProtocol=$protocol")
        }

        override fun onInterruptData(device: BluetoothDevice, reportId: Byte, data: ByteArray?) {
            if (session === s) log("PCから受信 id=$reportId 長さ=${data?.size}")
        }

        override fun onVirtualCableUnplug(device: BluetoothDevice) {
            if (session !== s) return
            log("PC側で登録解除 ${tag(device)}")
            if (device != target && device != connected) return
            if (device == connected) recordDrop()
            prefs.edit().remove(KEY_ADDRESS).apply()
            cancelRetry()
            handler.removeCallbacks(watchdog)
            clearSendState()
            target = null
            connected = null
            connecting = false
            _state.value = UiState.NoPc
        }
    }

    // ---- 接続 ----

    /** 接続できた機器を相手として採用する */
    private fun adopt(device: BluetoothDevice) {
        target = device
        connected = device
        connecting = false
        // 再試行の間隔は、しばらく切れずに続いてから戻す（つながる→すぐ切れるの激しい繰り返しを防ぐ）
        stable = false
        handler.removeCallbacks(stableTask)
        handler.postDelayed(stableTask, ReconnectPolicy.STABLE_MS)
        cancelRetry()
        handler.removeCallbacks(watchdog)
        prefs.edit().putString(KEY_ADDRESS, device.address).apply()
        _state.value = UiState.Connected(nameOf(device))
    }

    private fun markConnecting() {
        connecting = true
        _state.value = UiState.Connecting(target?.let { nameOf(it) })
        handler.removeCallbacks(watchdog)
        handler.postDelayed(watchdog, WATCHDOG_MS)
    }

    private val watchdog = Runnable {
        val t = target
        if (!started || connected != null || t == null) return@Runnable
        connecting = false
        log("接続の時間切れ")
        guard { session?.hid?.disconnect(t) }
        _state.value = UiState.Disconnected(nameOf(t))
        scheduleRetry { connectTarget() }
    }

    private fun connectTarget() {
        val s = session ?: return
        val hid = s.hid ?: return
        val t = target
        if (!started || !s.registered) return
        if (t == null) {
            _state.value = UiState.NoPc
            return
        }
        if (connected == t || connecting) return
        val ok = guard { hid.connect(t) } ?: return
        log("スマホから接続=$ok")
        if (ok) {
            markConnecting()
        } else {
            _state.value = UiState.Disconnected(nameOf(t))
            scheduleRetry { connectTarget() }
        }
    }

    private fun scheduleRetry(delayMs: Long? = null, action: () -> Unit) {
        if (!started || retryTask != null) return
        val task = Runnable {
            retryTask = null
            action()
        }
        retryTask = task
        val wait = delayMs ?: ReconnectPolicy.delayMs(attempt++)
        log("${wait / 1000}秒後に再試行")
        handler.postDelayed(task, wait)
    }

    private fun cancelRetry() {
        retryTask?.let { handler.removeCallbacks(it) }
        retryTask = null
    }

    fun reconnectNow() {
        if (!started) return
        log("再接続ボタン")
        attempt = 0
        setShortCount(0)
        cancelRetry()
        if (session?.registered == true) connectTarget() else {
            teardown()
            begin()
        }
    }

    // ---- PC選択 ----

    fun bondedDevices(): List<BondedPc> {
        val list = guard { adapter?.bondedDevices?.toList() } ?: return emptyList()
        return list.map {
            BondedPc(
                it, nameOf(it),
                it.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.COMPUTER,
            )
        }.sortedByDescending { it.isComputer }
    }

    fun selectDevice(device: BluetoothDevice) {
        val hid = session?.hid ?: return
        if (session?.registered != true) return
        val old = target
        if (old != null && old != device) guard { hid.disconnect(old) }
        if (connected != null && connected != device) {
            connected = null
            clearSendState()
        }
        target = device
        prefs.edit().putString(KEY_ADDRESS, device.address).apply()
        log("PCを選択")
        attempt = 0
        setShortCount(0)
        cancelRetry()
        connecting = false
        handler.removeCallbacks(watchdog)
        if (connected == device) _state.value = UiState.Connected(nameOf(device)) else connectTarget()
    }

    private fun nameOf(d: BluetoothDevice): String = guard { d.name } ?: d.address

    // ---- 送信 ----

    /** 接続中のみ受け付ける。切断中のキーは捨てる（後でまとめて動かないように） */
    fun send(key: Byte): Boolean {
        if (connected == null || session?.hid == null) return false
        if (_debounce.value && !gate.accept(key, SystemClock.elapsedRealtime())) return false
        // BGM の音量は1回で2段ずつ（HTML の1段は細かいため）
        val times = if (key == HidKeyboard.KEY_MINUS || key == HidKeyboard.KEY_EQUAL) BgmLevel.KEYS_PER_TAP else 1
        repeat(times) { keyQueue.addLast(key) }
        if (!busy) pump()
        return true
    }

    /** キーを送れたときに呼ばれる（カンペの位置の追跡用） */
    var onKeySent: ((Byte) -> Unit)? = null

    private fun pump() {
        val d = connected
        val hid = session?.hid
        val key = keyQueue.removeFirstOrNull()
        if (d == null || hid == null || key == null) {
            busy = false
            return
        }
        busy = true
        val ok = guard { hid.sendReport(d, HidKeyboard.REPORT_ID, HidKeyboard.pressReport(key)) } ?: return
        if (!ok) {
            _sendFailures.tryEmit(Unit)
            handler.postDelayed({ pump() }, sendToken, GAP_MS)
        } else {
            onKeySent?.invoke(key)
            handler.postDelayed({ release(d, 0) }, sendToken, GAP_MS)
        }
    }

    private fun release(d: BluetoothDevice, tries: Int) {
        val hid = session?.hid
        if (connected != d || hid == null) return
        val ok = guard { hid.sendReport(d, HidKeyboard.REPORT_ID, HidKeyboard.releaseReport()) } ?: return
        if (!ok && tries < RELEASE_TRIES) {
            handler.postDelayed({ release(d, tries + 1) }, sendToken, GAP_MS)
        } else {
            handler.postDelayed({ pump() }, sendToken, GAP_MS)
        }
    }

    private fun clearSendState() {
        handler.removeCallbacksAndMessages(sendToken)
        keyQueue.clear()
        busy = false
    }

    private companion object {
        const val KEY_DEBOUNCE = "debounce"
        const val RELEASE_TRIES = 25
        const val KEY_ADDRESS = "last_address"
        const val REGISTER_TIMEOUT_MS = 8_000L
        const val WATCHDOG_MS = 12_000L
        const val GAP_MS = 20L
    }
}
