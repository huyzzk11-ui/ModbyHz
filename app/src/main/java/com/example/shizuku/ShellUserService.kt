package com.example.shizuku

import androidx.annotation.Keep
import com.example.IShellService
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

@Keep
class ShellUserService @Keep constructor() : IShellService.Stub() {

    override fun destroy() {
        exitProcess(0)
    }

    override fun exec(command: String?, timeoutMs: Long): Array<String> {
        if (command.isNullOrBlank()) {
            return arrayOf("-1", "", "Empty command", "false")
        }
        val effectiveTimeout = timeoutMs.coerceIn(500L, 30_000L)
        return try {
            val process = ProcessBuilder("sh", "-c", command).start()
            val stdoutBytes = ByteArrayOutputStream()
            val stderrBytes = ByteArrayOutputStream()

            val outThread = Thread {
                copyStreamBounded(process.inputStream, stdoutBytes, MAX_OUTPUT_BYTES)
            }
            val errThread = Thread {
                copyStreamBounded(process.errorStream, stderrBytes, MAX_OUTPUT_BYTES)
            }
            outThread.start()
            errThread.start()

            val finished = process.waitFor(effectiveTimeout, TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
            }
            outThread.join(300L)
            errThread.join(300L)

            val code = if (finished) process.exitValue() else -1
            val out = stdoutBytes.toString(Charsets.UTF_8.name())
            val err = stderrBytes.toString(Charsets.UTF_8.name())
            arrayOf(code.toString(), out, err, (!finished).toString())
        } catch (t: Throwable) {
            arrayOf("-1", "", t.message ?: "Execution failed", "false")
        }
    }

    private fun copyStreamBounded(input: InputStream, output: ByteArrayOutputStream, maxBytes: Int) {
        val buf = ByteArray(4096)
        var total = 0
        try {
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                val remaining = maxBytes - total
                if (remaining > 0) {
                    val toWrite = minOf(read, remaining)
                    output.write(buf, 0, toWrite)
                    total += toWrite
                }
            }
        } catch (_: Throwable) {
        }
    }

    private companion object {
        const val MAX_OUTPUT_BYTES = 512 * 1024
    }
}
