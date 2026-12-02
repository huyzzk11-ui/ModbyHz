package com.example.shizuku

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

data class CommandLogEntry(
    val id: Long,
    val timestampMs: Long,
    val command: String,
    val code: Int,
    val stdout: String,
    val stderr: String,
    val durationMs: Long,
    val timedOut: Boolean = false
)

class CommandLogBuffer(private val capacity: Int = 200) {
    private val lock = Any()
    private val idCounter = AtomicLong(1L)
    private val ring = ArrayDeque<CommandLogEntry>(capacity)
    private val _logs = MutableStateFlow<List<CommandLogEntry>>(emptyList())
    val logs: StateFlow<List<CommandLogEntry>> = _logs.asStateFlow()

    fun append(command: String, result: ShellResult, durationMs: Long) {
        val entry = CommandLogEntry(
            id = idCounter.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            command = command,
            code = result.code,
            stdout = result.stdout,
            stderr = result.stderr,
            durationMs = durationMs,
            timedOut = result.timedOut
        )
        synchronized(lock) {
            if (ring.size >= capacity) {
                ring.removeFirst()
            }
            ring.addLast(entry)
            _logs.value = ring.toList().asReversed()
        }
    }

    fun clear() {
        synchronized(lock) {
            ring.clear()
            _logs.value = emptyList()
        }
    }
}
