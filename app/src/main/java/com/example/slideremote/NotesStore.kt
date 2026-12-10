package com.example.slideremote

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.IOException

/** カンペの状態を持つ。状態の変更はメインスレッドで行う */
class NotesStore(private val app: Context) {
    private val prefs = app.getSharedPreferences("notes", Context.MODE_PRIVATE)
    private val file = File(app.filesDir, "deck.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _deck = MutableStateFlow<Deck?>(null)
    val deck: StateFlow<Deck?> = _deck
    private val _position = MutableStateFlow(0)
    val position: StateFlow<Int> = _position
    private val _notesMode = MutableStateFlow(false)
    val notesMode: StateFlow<Boolean> = _notesMode
    private val _fontSp = MutableStateFlow(24)
    val fontSp: StateFlow<Int> = _fontSp
    private val _importing = MutableStateFlow(false)
    val importing: StateFlow<Boolean> = _importing
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private var logic: NotesPosition? = null

    init {
        _notesMode.value = prefs.getBoolean("mode", false)
        _fontSp.value = prefs.getInt("font", 24).coerceIn(FONT_MIN, FONT_MAX)
        val d = try { if (file.exists()) fromJson(file.readText()) else null } catch (e: Exception) { null }
        if (d != null) {
            setDeck(d)
            _position.value = logic!!.clamp(prefs.getInt("pos", 0))
        }
    }

    /** 位置計算（deck がなければ null） */
    fun positionLogic() = logic

    private fun setDeck(d: Deck) {
        logic = NotesPosition(d.slides.map { it.clicks })
        _deck.value = d
    }

    private fun move(f: (NotesPosition, Int) -> Int) {
        val l = logic ?: return
        _message.value = null
        val p = f(l, _position.value)
        if (p != _position.value) {
            _position.value = p
            prefs.edit().putInt("pos", p).apply()
        }
    }

    fun next() = move { l, p -> l.next(p) }
    fun prev() = move { l, p -> l.prev(p) }
    fun nextSlide() = move { l, p -> l.nextSlide(p) }
    fun prevSlide() = move { l, p -> l.prevSlide(p) }
    fun toLastSlide() = move { l, _ -> l.lastSlide }
    fun toStart() = move { _, _ -> 0 }

    fun setNotesMode(on: Boolean) {
        _notesMode.value = on
        prefs.edit().putBoolean("mode", on).apply()
    }

    fun setFont(sp: Int) {
        _fontSp.value = sp.coerceIn(FONT_MIN, FONT_MAX)
        prefs.edit().putInt("font", _fontSp.value).apply()
    }

    /** ファイルを読み込む。アプリ全体のスコープで動くので画面を作り直しても続く */
    fun import(uri: Uri) {
        if (_importing.value) return
        _importing.value = true
        _message.value = null
        scope.launch {
            try {
                val d = withContext(Dispatchers.IO) { load(uri) }
                withContext(Dispatchers.IO) { save(d) }
                setDeck(d)
                _position.value = 0
                prefs.edit().putInt("pos", 0).apply()
                val withNotes = d.slides.count { it.notes.isNotEmpty() }
                _message.value = "${d.slides.size}枚を読み込みました（ノートあり ${withNotes}枚）" +
                    if (d.hasAutoAdvance) "\n自動で切り替わるスライドがあるため、カンペがずれることがあります" else ""
            } catch (e: PptxException) {
                _message.value = e.message
            } catch (e: Throwable) {
                _message.value = "読み込めませんでした"
            } finally {
                _importing.value = false
            }
        }
    }

    private fun load(uri: Uri): Deck {
        val cr = app.contentResolver
        val name = try {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        } catch (e: Exception) { null } ?: "ファイル"
        try {
            cr.openFileDescriptor(uri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { fis ->
                    return PptxNotes.readSeekable(fis.channel, name)
                }
            }
        } catch (e: IOException) {
            // シークできない場合（大きさが 0 と出る提供元もある）は流れで読み直す
        } catch (e: Exception) {
            if (e is android.system.ErrnoException || e.cause is android.system.ErrnoException) Unit else throw e
        }
        val ins = cr.openInputStream(uri) ?: throw PptxException("ファイルを開けませんでした")
        ins.use { return PptxNotes.readStream(it, name) }
    }

    private fun save(d: Deck) {
        val tmp = File(app.filesDir, "deck.json.tmp")
        tmp.writeText(toJson(d))
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    companion object {
        const val FONT_MIN = 14
        const val FONT_MAX = 48

        fun toJson(d: Deck): String = JSONObject()
            .put("file", d.fileName).put("auto", d.hasAutoAdvance)
            .put("slides", JSONArray().also { a ->
                d.slides.forEach {
                    a.put(JSONObject().put("n", it.number).put("t", it.title).put("o", it.notes).put("c", it.clicks))
                }
            }).toString()

        fun fromJson(s: String): Deck? {
            val o = JSONObject(s)
            val a = o.getJSONArray("slides")
            val l = (0 until a.length()).map {
                val j = a.getJSONObject(it)
                NoteSlide(j.getInt("n"), j.getString("t"), j.getString("o"), j.getInt("c"))
            }
            return if (l.isEmpty()) null else Deck(o.getString("file"), l, o.getBoolean("auto"))
        }
    }
}
