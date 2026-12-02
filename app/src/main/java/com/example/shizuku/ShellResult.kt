package com.example.shizuku

data class ShellResult(
    val code: Int,
    val stdout: String,
    val stderr: String,
    val timedOut: Boolean = false
) {
    val isSuccess: Boolean get() = code == 0 && !timedOut

    fun combinedOutput(): String = buildString {
        if (stdout.isNotBlank()) append(stdout.trim())
        if (stderr.isNotBlank()) {
            if (isNotEmpty()) append('\n')
            append(stderr.trim())
        }
        if (timedOut) {
            if (isNotEmpty()) append('\n')
            append("[Timed out]")
        }
    }.ifEmpty { "exit=$code" }
}
