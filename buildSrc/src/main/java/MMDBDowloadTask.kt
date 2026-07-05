import org.gradle.api.DefaultTask
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

open class MMDBDowloadTask : DefaultTask() {
    companion object {
        val URLS = listOf(
            "https://hub.keccak.top/MetaCubeX/meta-rules-dat/releases/download/latest/country.mmdb",
            "https://gh-proxy.com/https://github.com/MetaCubeX/meta-rules-dat/releases/download/latest/geoip.metadb",
            "https://github.com/MetaCubeX/meta-rules-dat/releases/download/latest/geoip.metadb"
        )
    }

    @get:Internal
    var output: String = ""

    @TaskAction
    fun exec() {
        val file = File(output).apply {
            parentFile?.mkdirs()
        }

        fun tryDownload(urlStr: String, label: String): Boolean {
            return try {
                println("Downloading MMDB from $label: $urlStr")
                (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 30000
                    readTimeout = 60000

                    connect()
                    if (responseCode / 100 != 2) {
                        disconnect()
                        return false
                    }

                    FileOutputStream(file).use {
                        inputStream.copyTo(it)
                    }

                    disconnect()
                }
                println("MMDB downloaded successfully from $label")
                true
            } catch (e: Throwable) {
                println("WARNING: Failed to download MMDB from $label: ${e.message}")
                false
            }
        }

        for ((index, url) in URLS.withIndex()) {
            val label = when (index) {
                0 -> "Keccak"
                1 -> "GitHub Proxy"
                else -> "GitHub"
            }
            if (tryDownload(url, label)) {
                return
            }
        }

        println("WARNING: All MMDB download attempts failed. Continuing without MMDB.")
    }
}