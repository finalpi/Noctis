package io.github.noctis.root

import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

data class ShellResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String
) {
    val isSuccess: Boolean get() = exitCode == 0
}

object RootShell {

    fun isRootAvailable(): Boolean {
        val res = exec("id", timeoutSeconds = 5)
        return res.isSuccess && res.stdout.contains("uid=0")
    }

    fun exec(script: String, timeoutSeconds: Long = 20): ShellResult {
        var process: Process? = null
        return try {
            val proc = ProcessBuilder("su", "-c", script).start()
            process = proc
            val stdoutBuf = StringBuilder()
            val stderrBuf = StringBuilder()

            val outThread = Thread {
                try {
                    BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8)).use { br ->
                        var line = br.readLine()
                        while (line != null) {
                            stdoutBuf.append(line).append('\n')
                            line = br.readLine()
                        }
                    }
                } catch (_: Throwable) {
                    // Ignore InterruptedIOException / IOException when stream is closed on timeout
                }
            }.apply { isDaemon = true }

            val errThread = Thread {
                try {
                    BufferedReader(InputStreamReader(proc.errorStream, Charsets.UTF_8)).use { br ->
                        var line = br.readLine()
                        while (line != null) {
                            stderrBuf.append(line).append('\n')
                            line = br.readLine()
                        }
                    }
                } catch (_: Throwable) {
                    // Ignore InterruptedIOException / IOException when stream is closed on timeout
                }
            }.apply { isDaemon = true }

            outThread.start()
            errThread.start()

            val finished = proc.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                runCatching { proc.destroyForcibly() }
                runCatching { outThread.join(400) }
                runCatching { errThread.join(400) }
                return ShellResult(-1, stdoutBuf.toString().trim(), "Timeout after ${timeoutSeconds}s")
            }
            runCatching { outThread.join(1000) }
            runCatching { errThread.join(1000) }
            ShellResult(
                exitCode = proc.exitValue(),
                stdout = stdoutBuf.toString().trimEnd('\r', '\n'),
                stderr = stderrBuf.toString().trimEnd('\r', '\n')
            )
        } catch (t: Throwable) {
            runCatching { process?.destroyForcibly() }
            ShellResult(-1, "", t.message ?: t.javaClass.simpleName)
        }
    }

    fun quoteArg(raw: String): String = "'" + raw.replace("'", "'\"'\"'") + "'"
}
