package com.example.shizuku

object ShellExecutor {
    suspend fun run(cmd: String): ShellResult {
        return ShizukuManager.runCommand(cmd, timeoutMs = 5_000L).getOrElse { err ->
            ShellResult(
                code = -1,
                stdout = "",
                stderr = err.message ?: "Shizuku unavailable",
                timedOut = false
            )
        }
    }

    suspend fun runWithResult(cmd: String, timeoutMs: Long = 5_000L): Result<ShellResult> {
        return ShizukuManager.runCommand(cmd, timeoutMs = timeoutMs)
    }

    fun quote(arg: String): String {
        return "'" + arg.replace("'", "'\"'\"'") + "'"
    }
}
