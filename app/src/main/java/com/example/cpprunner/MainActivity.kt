package com.example.cpprunner

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val DEFAULT_CODE = """#include <bits/stdc++.h>
using namespace std;

int main() {
    int n;
    cin >> n;
    cout << "Hello, C++! n = " << n << "\n";
}
"""

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("cpp", Context.MODE_PRIVATE)
        // Swap to OnDeviceBackend(applicationInfo.nativeLibraryDir, File(filesDir, "work")) once you bundle clang.
        val backend: CompilerBackend = Judge0Backend()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    App(
                        initialCode = prefs.getString("code", DEFAULT_CODE)!!,
                        initialStdin = prefs.getString("stdin", "5")!!,
                        onSave = { c, i -> prefs.edit().putString("code", c).putString("stdin", i).apply() },
                        backend = backend,
                    )
                }
            }
        }
    }
}

@Composable
fun App(initialCode: String, initialStdin: String, onSave: (String, String) -> Unit, backend: CompilerBackend) {
    var code by rememberSaveable { mutableStateOf(initialCode) }
    var stdin by rememberSaveable { mutableStateOf(initialStdin) }
    var output by rememberSaveable { mutableStateOf("Press Run to compile and execute.") }
    var running by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = Color(0xFFE6E6E6))

    LaunchedEffect(code, stdin) { onSave(code, stdin) }

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("main.cpp", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Button(enabled = !running, onClick = {
                running = true; output = "Compiling…"
                scope.launch {
                    output = withContext(Dispatchers.IO) { backend.run(code, stdin).render() }
                    running = false
                }
            }) { Text(if (running) "Running…" else "▶ Run") }
        }
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFF1B1B1F)).padding(8.dp)) {
            BasicTextField(
                value = code, onValueChange = { code = it }, textStyle = mono,
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            )
        }
        OutlinedTextField(
            value = stdin, onValueChange = { stdin = it }, label = { Text("stdin") },
            textStyle = mono, modifier = Modifier.fillMaxWidth().heightIn(max = 90.dp),
        )
        Box(Modifier.weight(0.8f).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFF111114)).padding(8.dp)) {
            Text(output, style = mono, modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()))
        }
    }
}
