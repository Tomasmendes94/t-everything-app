package io.github.tomasmendes94.everything.update

import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

internal fun <T> httpGet(url: String, read: (InputStream) -> T): T {
    val connection = URL(url).openConnection() as HttpURLConnection
    connection.connectTimeout = 15_000
    connection.readTimeout = 30_000
    connection.useCaches = false
    try {
        val code = connection.responseCode
        if (code == 404) throw FileNotFoundException("GitHub answered 404")
        if (code != 200) throw IOException("GitHub answered $code")
        return connection.inputStream.use(read)
    } finally {
        connection.disconnect()
    }
}

internal fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            digest.update(buffer, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

/**
 * Makes [target] hold the file whose checksum is [expectedSha256]: keeps it if it is already there,
 * otherwise downloads it. Throws, and leaves nothing behind, when the checksum does not match.
 */
internal fun fetchVerified(target: File, expectedSha256: String, download: (File) -> Unit) {
    if (target.exists() && sha256(target).equals(expectedSha256, ignoreCase = true)) return
    target.parentFile?.apply { deleteRecursively(); mkdirs() }
    download(target)
    if (!sha256(target).equals(expectedSha256, ignoreCase = true)) {
        target.delete()
        throw IOException("The download is damaged (checksum does not match)")
    }
}
