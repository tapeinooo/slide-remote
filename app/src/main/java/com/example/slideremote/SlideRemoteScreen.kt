package com.example.slideremote

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Green = Color(0xFF2E7D32)
private val Amber = Color(0xFFF9A825)
private val Red = Color(0xFFC62828)

@Composable
fun SlideRemoteScreen(
    controller: HidController,
    notes: NotesStore,
    onPickFile: () -> Unit,
    granted: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onDiscoverable: () -> Unit,
    onConnectedVibrate: () -> Unit,
    onLostVibrate: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val context = LocalContext.current
    val vibrate by rememberUpdatedState(onConnectedVibrate)

    LaunchedEffect(Unit) {
        controller.sendFailures.collect { Toast.makeText(context, "送信に失敗しました", Toast.LENGTH_SHORT).show() }
    }
    val vibrateLost by rememberUpdatedState(onLostVibrate)
    // 切れた瞬間に強く振動
    LaunchedEffect(Unit) { controller.lost.collect { vibrateLost() } }
    // 接続した瞬間に短く振動
    LaunchedEffect(state is UiState.Connected) { if (state is UiState.Connected) vibrate() }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF101319))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(12.dp),
    ) {
        if (!granted || state == UiState.PermissionMissing) {
            PermissionPanel(onRequestPermission, onOpenSettings)
        } else {
            MainPanel(controller, notes, onPickFile, state, onEnableBluetooth, onDiscoverable)
        }
    }
}

@Composable
private fun PermissionPanel(onRequest: () -> Unit, onSettings: () -> Unit) {
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "PCにキー操作を送るため、「付近のデバイス」の許可が必要です。許可しないと使えません。",
            fontSize = 18.sp, textAlign = TextAlign.Center, color = Color.White,
        )
        Button(onClick = onRequest, modifier = Modifier.padding(top = 24.dp)) { Text("もう一度許可を求める") }
        OutlinedButton(onClick = onSettings, modifier = Modifier.padding(top = 12.dp)) { Text("アプリの設定を開く") }
    }
}

@Composable
private fun MainPanel(
    controller: HidController,
    notes: NotesStore,
    onPickFile: () -> Unit,
    state: UiState,
    onEnableBluetooth: () -> Unit,
    onDiscoverable: () -> Unit,
) {
    var showPicker by remember { mutableStateOf(false) }
    var showPair by remember { mutableStateOf(false) }
    var showUpdate by remember { mutableStateOf(false) }
    val connected = state is UiState.Connected
    val notesMode by notes.notesMode.collectAsState()

    // 起動時に新しい版を確かめる
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { Updater.check() } }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // 発表中（接続中）は更新の知らせを出さない
        if (!connected) UpdateBanner()
        // 誤タップしにくいよう小さくして最上部に置く
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { showPicker = true }) { Text("PCを選ぶ", fontSize = 12.sp) }
            TextButton(onClick = { notes.setNotesMode(!notesMode) }) { Text(if (notesMode) "ボタンだけ" else "カンペ", fontSize = 12.sp) }
            TextButton(onClick = { showUpdate = true }) { Text("版 ${BuildConfig.VERSION_NAME}", fontSize = 12.sp) }
            TextButton(onClick = { showPair = true }) { Text("PCとペアリング", fontSize = 12.sp) }
        }
        StatusBar(state, onEnableBluetooth, compact = notesMode)
        val drops by controller.drops.collectAsState()
        if (drops.count > 0) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val time = SimpleDateFormat("H:mm:ss", Locale.JAPAN).format(Date(drops.lastMillis))
                Text("切断 ${drops.count}回・最後 $time", Modifier.weight(1f), color = Color.White, fontSize = 15.sp)
                TextButton(onClick = { controller.clearDrops() }) { Text("記録を消す", fontSize = 12.sp) }
            }
        }
        if (state is UiState.Disconnected || state is UiState.RegisterFailed) {
            Button(
                onClick = { controller.reconnectNow() },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("再接続", fontSize = 18.sp) }
        }
        if (notesMode) {
            NotesBody(notes, controller, connected, onPickFile)
        } else {
            SlideKey("次へ →", connected, Modifier.weight(0.60f), Color(0xFF1565C0), 56) { controller.send(HidKeyboard.KEY_RIGHT) }
            SlideKey("← 戻る", connected, Modifier.weight(0.25f), Color(0xFF455A64), 36) { controller.send(HidKeyboard.KEY_LEFT) }
            SlideKey("黒画面（B）", connected, Modifier.weight(0.15f), Color(0xFF37474F), 22) { controller.send(HidKeyboard.KEY_B) }
        }
    }

    if (showPicker) PickerDialog(controller) { showPicker = false }
    if (showUpdate) {
        AlertDialog(
            onDismissRequest = { showUpdate = false },
            text = { UpdateSection() },
            confirmButton = { TextButton(onClick = { showUpdate = false }) { Text("閉じる") } },
        )
    }
    if (showPair) {
        AlertDialog(
            onDismissRequest = { showPair = false },
            title = { Text("PCとペアリング") },
            text = {
                Text(
                    "1. このアプリを開いたままにする\n" +
                        "2. Windows：設定 → Bluetooth とデバイス → デバイスの追加 → Bluetooth\n" +
                        "3. このスマホの名前を選び、両方の画面で番号を確認して許可\n" +
                        "4. 前にペアリングしたことがある場合は、先に Windows とスマホの両方で登録を削除する",
                )
            },
            confirmButton = { TextButton(onClick = { showPair = false; onDiscoverable() }) { Text("検出を許可する（5分）") } },
            dismissButton = { TextButton(onClick = { showPair = false }) { Text("閉じる") } },
        )
    }
}

@Composable
private fun StatusBar(state: UiState, onEnableBluetooth: () -> Unit, compact: Boolean = false) {
    val (text, color) = when (state) {
        is UiState.Connected -> "接続中：${state.name}" to Green
        is UiState.Connecting -> "接続しています…" to Amber
        UiState.Registering, UiState.Stopped -> "準備しています…" to Amber
        is UiState.Disconnected -> "未接続（自動で再接続します）" to Red
        UiState.RegisterFailed -> "キーボード機能を準備できません\n（この端末は非対応かもしれません）" to Red
        UiState.NoPc -> "PCが未登録です" to Red
        UiState.BluetoothOff -> "Bluetoothがオフです" to Red
        UiState.PermissionMissing -> "許可がありません" to Red
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(color).padding(if (compact) 6.dp else 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text, fontSize = if (compact) 15.sp else 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            color = if (color == Amber) Color.Black else Color.White,
        )
        if (state == UiState.BluetoothOff) {
            Button(
                onClick = onEnableBluetooth,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
            ) { Text("Bluetoothをオンにする") }
        }
        if (state == UiState.NoPc) {
            Text("「PCとペアリング」か「PCを選ぶ」で登録してください", fontSize = 13.sp, color = Color.White, textAlign = TextAlign.Center)
        }
    }
}

/** 押した瞬間に反応する大ボタン。アクセシビリティ用の onClick は別経路なので二重に動かない */
@Composable
internal fun SlideKey(
    label: String,
    enabled: Boolean,
    modifier: Modifier,
    color: Color,
    sizeSp: Int,
    onPress: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val press by rememberUpdatedState(onPress)
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (!enabled) Color(0xFF2A2D33) else if (pressed) color.copy(alpha = 0.6f) else color)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                if (!enabled) disabled()
                onClick(label = label) { if (enabled) press(); enabled }
            }
            .pointerInput(enabled) {
                pressed = false
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown()
                    pressed = true
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    press()
                    waitForUpOrCancellation()
                    pressed = false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, fontSize = sizeSp.sp, fontWeight = FontWeight.Bold,
            color = if (enabled) Color.White else Color(0xFF6B7078),
        )
    }
}

@Composable
private fun PickerDialog(controller: HidController, onDismiss: () -> Unit) {
    val list = remember { controller.bondedDevices() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("PCを選ぶ") },
        text = {
            if (list.isEmpty()) {
                Text("ペアリング済みの機器がありません。先に「PCとペアリング」をしてください。")
            } else {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    list.forEach {
                        Text(
                            (if (it.isComputer) "【PC】" else "") + it.name,
                            fontSize = 18.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { controller.selectDevice(it.device); onDismiss() }
                                .padding(vertical = 12.dp),
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("閉じる") } },
    )
}
