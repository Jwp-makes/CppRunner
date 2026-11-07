package com.example.cpprunner

import java.io.File

const val DEFAULT_CODE = """#include <bits/stdc++.h>
using namespace std;

int main() {
    int n;
    cin >> n;
    cout << "Hello, C++! n = " << n << "\n";
}
"""

fun templateFor(name: String): String =
    if (name.endsWith(".h") || name.endsWith(".hpp")) "#pragma once\n"
    else "#include <bits/stdc++.h>\nusing namespace std;\n\nint main() {\n    \n}\n"

class FileStore(private val dir: File) {
    init {
        dir.mkdirs()
        if (list().isEmpty()) write("main.cpp", DEFAULT_CODE)
    }

    fun list(): List<String> = dir.listFiles()?.filter { it.isFile }?.map { it.name }?.sorted() ?: emptyList()
    fun exists(name: String): Boolean = File(dir, name).isFile
    fun read(name: String): String = File(dir, name).takeIf { it.isFile }?.readText() ?: ""
    fun write(name: String, text: String) { File(dir, name).writeText(text) }
    fun delete(name: String) { File(dir, name).delete() }
    fun rename(from: String, to: String) { File(dir, from).renameTo(File(dir, to)) }
}

/** Inlines local `#include "file"` lines (files from the app) so the remote compiler sees one source. */
object Includes {
    private val INC = Regex("""\s*#\s*include\s*"([^"]+)"\s*""")

    fun expand(src: String, store: FileStore, seen: MutableSet<String>): String =
        src.lines().joinToString("\n") { line ->
            val name = INC.matchEntire(line)?.groupValues?.get(1)
            if (name != null && store.exists(name)) {
                if (seen.add(name)) expand(store.read(name), store, seen) else ""
            } else line
        }
}
