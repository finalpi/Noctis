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
        return try {
            val process = ProcessBuilder("su", "-c", script).start()
            val stdoutBuf = StringBuilder()
            val stderrBuf = StringBuilder()

            val outThread = Thread {
                BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8)).use { br ->
                    var line = br.readLine()
                    while (line != null) {
                        stdoutBuf.append(line).append('\n')
                        line = br.readLine()
                    }
                }
            }
            val errThread = Thread {
                BufferedReader(InputStreamReader(process.errorStream, Charsets.UTF_8)).use { br ->
                    var line = br.readLine()
                    while (line != null) {
                        stderrBuf.append(line).append('\n')
                        line = br.readLine()
                    }
                }
            }
            outThread.start()
            errThread.start()

            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                outThread.join(500)
                errThread.join(500)
                return ShellResult(-1, stdoutBuf.toString().trim(), "Timeout after ${timeoutSeconds}s")
            }
            outThread.join(1000)
            errThread.join(1000)
            ShellResult(
                exitCode = process.exitValue(),
                stdout = stdoutBuf.toString().trimEnd('\r', '\n'),
                stderr = stderrBuf.toString().trimEnd('\r', '\n')
            )
        } catch (t: Throwable) {
            ShellResult(-1, "", t.message ?: t.javaClass.simpleName)
        }
    }

    fun quoteArg(raw: String): String = "'" + raw.replace("'", "'\"'\"'") + "'"
}
