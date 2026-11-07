package com.example.cpprunner

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("cpp", Context.MODE_PRIVATE)
        val store = FileStore(File(filesDir, "files"))
        // Migrate the single buffer from the previous version into main.cpp.
        prefs.getString("code", null)?.let { old ->
            if (store.list() == listOf("main.cpp") && store.read("main.cpp") == DEFAULT_CODE) store.write("main.cpp", old)
            prefs.edit().remove("code").apply()
        }
        val backend: CompilerBackend = Judge0Backend()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize()) { App(store, prefs, backend) }
            }
        }
    }
}

sealed interface Dlg {
    data object New : Dlg
    data class Rename(val name: String) : Dlg
    data class Delete(val name: String) : Dlg
}

private fun normalize(text: String): String {
    val t = text.trim()
    return if ('.' in t) t else "$t.cpp"
}

/** Cursor position at the end of the region that differs between two versions of the text. */
private fun cursorAfter(from: String, to: String): Int {
    val m = minOf(from.length, to.length)
    var p = 0
    while (p < m && from[p] == to[p]) p++
    var sfx = 0
    while (sfx < m - p && from[from.length - 1 - sfx] == to[to.length - 1 - sfx]) sfx++
    return to.length - sfx
}

@Composable
fun NameDialog(
    title: String,
    initial: String,
    existing: Set<String>,
    onDismiss: () -> Unit,
    onOk: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    val name = normalize(text)
    val error: String? = when {
        text.isBlank() -> ""
        !Regex("[A-Za-z0-9_][A-Za-z0-9_.-]*").matches(name) -> "Use letters, digits, _ - ."
        name in existing && name != initial -> "A file with that name exists"
        else -> null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, label = { Text("name (.cpp added if no extension)") })
                if (!error.isNullOrEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(enabled = error == null, onClick = { onOk(name) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun App(store: FileStore, prefs: SharedPreferences, backend: CompilerBackend) {
    var files by remember { mutableStateOf(store.list()) }
    var current by remember { mutableStateOf(prefs.getString("current", null)?.takeIf { it in files } ?: files.first()) }
    var tfv by remember { mutableStateOf(TextFieldValue(store.read(current))) }
    val undo = remember { mutableStateListOf<String>() }
    val redo = remember { mutableStateListOf<String>() }
    var lastPush by remember { mutableLongStateOf(0L) }
    var copied by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    var stdin by remember { mutableStateOf(prefs.getString("stdin", "5") ?: "") }
    var output by rememberSaveable { mutableStateOf("Press Run to compile and execute.") }
    var running by remember { mutableStateOf(false) }
    var dlg by remember { mutableStateOf<Dlg?>(null) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val highlighter = remember { CppHighlighter() }
    val mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = Color(0xFFE6E6E6))

    LaunchedEffect(copied) { if (copied) { delay(1200); copied = false } }

    fun open(name: String) {
        current = name
        tfv = TextFieldValue(store.read(name))
        undo.clear()
        redo.clear()
        lastPush = 0L
        prefs.edit().putString("current", name).apply()
    }

    fun edit(new: TextFieldValue) {
        if (new.text != tfv.text) {
            val now = System.currentTimeMillis()
            if (undo.isEmpty() || now - lastPush > 800) {
                undo.add(tfv.text)
                if (undo.size > 200) undo.removeAt(0)
            }
            lastPush = now
            redo.clear()
            store.write(current, new.text)
        }
        tfv = new
    }

    fun undoAction() {
        if (undo.isEmpty()) return
        val prev = undo.removeAt(undo.lastIndex)
        redo.add(tfv.text)
        tfv = TextFieldValue(prev, TextRange(cursorAfter(tfv.text, prev)))
        store.write(current, prev)
        lastPush = 0L
    }

    fun redoAction() {
        if (redo.isEmpty()) return
        val next = redo.removeAt(redo.lastIndex)
        undo.add(tfv.text)
        tfv = TextFieldValue(next, TextRange(cursorAfter(tfv.text, next)))
        store.write(current, next)
        lastPush = 0L
    }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
                    Text("Files", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(4.dp))
                    Button(onClick = { dlg = Dlg.New }, modifier = Modifier.fillMaxWidth()) { Text("+ New file") }
                    Spacer(Modifier.height(8.dp))
                    files.forEach { name ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = { open(name); scope.launch { drawer.close() } },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    name,
                                    fontWeight = if (name == current) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            TextButton(onClick = { dlg = Dlg.Rename(name) }) { Text("✎") }
                            TextButton(enabled = files.size > 1, onClick = { dlg = Dlg.Delete(name) }) { Text("✕") }
                        }
                    }
                }
            }
        },
    ) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { scope.launch { drawer.open() } }) { Text("☰") }
                Text(
                    current, style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                TextButton(enabled = undo.isNotEmpty(), onClick = { undoAction() }) { Text("↩") }
                TextButton(enabled = redo.isNotEmpty(), onClick = { redoAction() }) { Text("↪") }
                Button(enabled = !running, onClick = {
                    running = true
                    output = "Compiling…"
                    val src = tfv.text
                    val cur = current
                    val input = stdin
                    scope.launch {
                        output = withContext(Dispatchers.IO) {
                            backend.run(Includes.expand(src, store, mutableSetOf(cur)), input).render()
                        }
                        running = false
                    }
                }) { Text(if (running) "Running…" else "▶ Run") }
            }
            Box(
                Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF1B1B1F)).padding(8.dp),
            ) {
                BasicTextField(
                    value = tfv,
                    onValueChange = { edit(it) },
                    textStyle = mono,
                    cursorBrush = SolidColor(Color.White),
                    visualTransformation = highlighter,
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                )
            }
            OutlinedTextField(
                value = stdin,
                onValueChange = { stdin = it; prefs.edit().putString("stdin", it).apply() },
                label = { Text("stdin") },
                textStyle = mono,
                modifier = Modifier.fillMaxWidth().heightIn(max = 90.dp),
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Output (long-press text to select)", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { clipboard.setText(AnnotatedString(output)); copied = true }) {
                    Text(if (copied) "Copied ✓" else "Copy all")
                }
            }
            Box(
                Modifier.weight(0.8f).fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF111114)).padding(8.dp),
            ) {
                SelectionContainer(Modifier.fillMaxSize()) {
                    Text(output, style = mono, modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()))
                }
            }
        }
    }

    when (val d = dlg) {
        null -> {}
        Dlg.New -> NameDialog("New file", "", files.toSet(), { dlg = null }) { name ->
            store.write(name, templateFor(name))
            files = store.list()
            open(name)
            dlg = null
            scope.launch { drawer.close() }
        }
        is Dlg.Rename -> NameDialog("Rename file", d.name, files.toSet(), { dlg = null }) { name ->
            if (name != d.name) {
                store.rename(d.name, name)
                files = store.list()
                if (current == d.name) {
                    current = name
                    prefs.edit().putString("current", name).apply()
                }
            }
            dlg = null
        }
        is Dlg.Delete -> AlertDialog(
            onDismissRequest = { dlg = null },
            title = { Text("Delete ${d.name}?") },
            text = { Text("This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    store.delete(d.name)
                    files = store.list()
                    if (current == d.name) open(files.first())
                    dlg = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { dlg = null }) { Text("Cancel") } },
        )
    }
}
