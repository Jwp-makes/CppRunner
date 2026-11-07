package com.example.cpprunner

import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class RunResult(
    val status: String,
    val stdout: String = "",
    val stderr: String = "",
    val compileOutput: String = "",
    val time: String? = null,
    val memoryKb: Int? = null,
) {
    fun render(): String = buildString {
        if (compileOutput.isNotBlank()) append("── compiler ──\n").append(compileOutput.trimEnd()).append("\n")
        if (stdout.isNotEmpty()) append(stdout)
        if (stderr.isNotBlank()) append("\n── stderr ──\n").append(stderr.trimEnd()).append("\n")
        append("\n[").append(status)
        time?.let { append(" · ${it}s") }
        memoryKb?.let { append(" · ${it} KB") }
        append("]")
    }
}

interface CompilerBackend {
    /** Blocking; call from Dispatchers.IO. */
    fun run(source: String, stdin: String): RunResult
}

/** Compiles + runs remotely via a Judge0 server (language 54 = C++ GCC). Needs internet. */
class Judge0Backend(
    private val baseUrl: String = "https://ce.judge0.com",
    private val flags: String = "-std=c++17 -O2",
) : CompilerBackend {

    private fun enc(t: String): String =
        java.util.Base64.getEncoder().encodeToString(t.toByteArray(Charsets.UTF_8))

    private fun dec(t: String): String =
        String(java.util.Base64.getMimeDecoder().decode(t), Charsets.UTF_8)

    override fun run(source: String, stdin: String): RunResult = try {
        val body = JSONObject()
            .put("language_id", 54)
            .put("source_code", enc(source))
            .put("stdin", enc(stdin))
            .put("compiler_options", flags)
            .put("cpu_time_limit", 5)
            .toString()

        val conn = (URL("$baseUrl/submissions?base64_encoded=true&wait=true").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 15000
            readTimeout = 40000
            setRequestProperty("Content-Type", "application/json")
        }
        conn.outputStream.use { it.write(body.toByteArray()) }
        val text = (if (conn.responseCode < 400) conn.inputStream else conn.errorStream).bufferedReader().readText()
        if (conn.responseCode >= 400) RunResult("HTTP ${conn.responseCode}", stderr = text)
        else {
            val j = JSONObject(text)
            fun s(k: String) = if (j.isNull(k)) "" else dec(j.getString(k))
            RunResult(
                status = j.optJSONObject("status")?.optString("description") ?: "Unknown",
                stdout = s("stdout"), stderr = s("stderr"), compileOutput = s("compile_output"),
                time = if (j.isNull("time")) null else j.getString("time"),
                memoryKb = if (j.isNull("memory")) null else j.getInt("memory"),
            )
        }
    } catch (e: Exception) {
        RunResult("Network error", stderr = e.message ?: e.toString())
    }
}

/**
 * EXPERIMENTAL offline backend. Expects a clang binary packaged as app/src/main/jniLibs/arm64-v8a/libclang.so
 * plus a sysroot/libc++ headers in filesDir/sysroot. Android 10+ blocks exec() from writable app dirs
 * for targetSdk >= 29, so running the compiled binary only works if targetSdk is 28 (sideload only).
 */
class OnDeviceBackend(private val nativeLibDir: String, private val workDir: File) : CompilerBackend {
    override fun run(source: String, stdin: String): RunResult = try {
        workDir.mkdirs()
        val src = File(workDir, "main.cpp").apply { writeText(source) }
        val out = File(workDir, "a.out").apply { delete() }
        val clang = File(nativeLibDir, "libclang.so")
        val sysroot = File(workDir.parentFile, "sysroot")
        val cc = ProcessBuilder(
            clang.path, "--sysroot=${sysroot.path}", "-std=c++17", "-O1",
            src.path, "-o", out.path,
        ).redirectErrorStream(true).start()
        val log = cc.inputStream.bufferedReader().readText()
        if (cc.waitFor() != 0) RunResult("Compilation Error", compileOutput = log)
        else {
            out.setExecutable(true)
            val p = ProcessBuilder(out.path).directory(workDir).start()
            p.outputStream.use { it.write(stdin.toByteArray()) }
            val o = p.inputStream.bufferedReader().readText()
            val e = p.errorStream.bufferedReader().readText()
            val code = p.waitFor()
            RunResult(if (code == 0) "Accepted" else "Exit code $code", o, e, log)
        }
    } catch (e: Exception) {
        RunResult("On-device error", stderr = e.message ?: e.toString())
    }
}
