package com.example.slideremote

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Dim = Color(0xFF8A9099)

/** カンペ画面の本体（MainPanel の Column の中に置く） */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun androidx.compose.foundation.layout.ColumnScope.NotesBody(
    store: NotesStore,
    controller: HidController,
    connected: Boolean,
    onPickFile: () -> Unit,
) {
    val deck by store.deck.collectAsState()
    val pos by store.position.collectAsState()
    val font by store.fontSp.collectAsState()
    val importing by store.importing.collectAsState()
    val message by store.message.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    var confirmStart by remember { mutableStateOf(false) }
    // 接続中にピッカーを開くと切れるので先に確認する
    val pick = { if (connected) confirm = true else onPickFile() }
    val d = deck
    val logic = store.positionLogic()
    val si = if (d != null && logic != null) logic.slideAt(pos) else -1
    val slide = if (d != null && si >= 0) d.slides[si] else null
    val tight = PaddingValues(horizontal = 8.dp, vertical = 0.dp)

    if (d == null) {
        Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("PowerPoint のファイルを選ぶと、ノートがここに出ます", color = Color.White, fontSize = 16.sp)
            Button(onClick = pick, enabled = !importing) { Text("ファイルを選ぶ") }
            StatusTexts(importing, message)
        }
    } else {
        val title = if (slide != null) "${si + 1} / ${d.slides.size}  ${slide.title}" else "おわり"
        Text(title, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            Text("カンペだけ動かす", color = Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp, end = 4.dp))
            TextButton({ store.prevSlide() }, contentPadding = tight) { Text("◀", fontSize = 16.sp) }
            TextButton({ store.nextSlide() }, contentPadding = tight) { Text("▶", fontSize = 16.sp) }
            TextButton({ confirmStart = true }, contentPadding = tight) { Text("最初へ", fontSize = 12.sp) }
            TextButton({ store.setFont(font - 2) }, contentPadding = tight) { Text("A−", fontSize = 12.sp) }
            TextButton({ store.setFont(font + 2) }, contentPadding = tight) { Text("A＋", fontSize = 12.sp) }
            TextButton(pick, enabled = !importing, contentPadding = tight) { Text("別のファイル", fontSize = 12.sp) }
        }
        val scroll = rememberScrollState()
        LaunchedEffect(si) { scroll.scrollTo(0) }
        Column(
            Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF0A0C10))
                .verticalScroll(scroll).padding(12.dp),
        ) {
            val text = when {
                slide == null -> "おわり"
                slide.notes.isEmpty() -> "（ノートなし）"
                else -> slide.notes
            }
            Text(text, color = if (slide?.notes.isNullOrEmpty()) Dim else Color.White, fontSize = font.sp, lineHeight = (font * 1.45f).sp)
        }
        val nextTitle = when {
            si < 0 -> ""
            si + 1 < d.slides.size -> d.slides[si + 1].title
            else -> "おわり"
        }
        if (si >= 0) Text("次：$nextTitle", color = Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        StatusTexts(importing, message)
    }
    Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SlideKey("← 戻る", connected, Modifier.weight(0.35f).fillMaxSize(), Color(0xFF455A64), 26) { controller.send(HidKeyboard.KEY_LEFT) }
        SlideKey("次へ →", connected, Modifier.weight(0.65f).fillMaxSize(), Color(0xFF1565C0), 40) { controller.send(HidKeyboard.KEY_RIGHT) }
    }
    SlideKey("黒画面（B）", connected, Modifier.height(48.dp), Color(0xFF37474F), 18) { controller.send(HidKeyboard.KEY_B) }

    if (confirmStart) {
        AlertDialog(
            onDismissRequest = { confirmStart = false },
            text = { Text("カンペを最初のスライドに戻しますか？（PCは動きません）") },
            confirmButton = { TextButton({ confirmStart = false; store.toStart() }) { Text("戻す") } },
            dismissButton = { TextButton({ confirmStart = false }) { Text("やめる") } },
        )
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            text = { Text("ファイルを選ぶ間、PCとの接続が切れます") },
            confirmButton = { TextButton({ confirm = false; onPickFile() }) { Text("選ぶ") } },
            dismissButton = { TextButton({ confirm = false }) { Text("やめる") } },
        )
    }
}

@Composable
private fun StatusTexts(importing: Boolean, message: String?) {
    if (importing) Text("読み込んでいます…", color = Color(0xFFF9A825), fontSize = 13.sp)
    else if (message != null) Text(message, color = Dim, fontSize = 13.sp)
}
