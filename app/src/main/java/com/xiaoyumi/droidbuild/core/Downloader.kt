package com.xiaoyumi.droidbuild.core

import com.xiaoyumi.droidbuild.I18n
import com.xiaoyumi.droidbuild.R

import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream
import kotlin.math.min

/**
 * HTTP downloader with automatic retry and resumable (Range) downloads, plus zip extraction.
 *
 * Downloads land in a ".part" file while in progress and are renamed to the final file once the
 * full body is present. A network drop, a timeout or a temporary 5xx response therefore resumes
 * from the last byte instead of starting over.
 */
object Downloader {

    private const val MAX_ATTEMPTS = 6
    private const val CONNECT_TIMEOUT = 15_000
    // A socket read must produce data within this window; a stalled CDN therefore throws
    // quickly instead of sitting forever at 0%, letting the caller rotate to another mirror.
    private const val READ_TIMEOUT = 15_000

    /** Open a connection, following redirects manually. */
    private fun open(url: String, extraHeaders: Map<String, String> = emptyMap()): HttpURLConnection {
        var redirects = 0
        var current = URL(url)
        while (true) {
            val conn = current.openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = true
            conn.connectTimeout = CONNECT_TIMEOUT
            conn.readTimeout = READ_TIMEOUT
            conn.setRequestProperty("User-Agent", "DroidBuild/1.0")
            extraHeaders.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            val code = conn.responseCode
            if (code in 300..399 && conn.getHeaderField("Location") != null && redirects < 8) {
                current = URL(current, conn.getHeaderField("Location"))
                redirects++
                continue
            }
            require(code in 200..299) { "HTTP $code for $url" }
            return conn
        }
    }

    /** Resolve the total body length via a HEAD request; -1 if unknown. */
    private fun totalLength(url: String): Long = try {
        val conn = open(url)
        val len = conn.contentLengthLong
        conn.disconnect()
        if (len > 0) len else -1L
    } catch (_: Throwable) { -1L }

    /**
     * Download with retry + resume. [onProgress] reports (fraction, bytesRead, total).
     * A completed target is returned immediately without any network access.
     */
    fun download(
        url: String,
        target: File,
        attempts: Int = MAX_ATTEMPTS,
        onProgress: (fraction: Float, bytesRead: Long, total: Long) -> Unit,
    ) {
        if (target.exists() && target.length() == 0L) target.delete()
        if (target.exists() && target.length() > 0) {
            // Already fully downloaded on a previous run.
            onProgress(1f, target.length(), target.length())
            return
        }
        val part = File(target.parentFile, target.name + ".part")
        var lastError: Throwable? = null

        for (attempt in 1..attempts) {
            try {
                var existing = if (part.exists()) part.length() else 0L
                val total = totalLength(url)
                // A complete .part from an interrupted run (finished body, killed before rename)
                // must be finalized instead of resumed: a Range request at EOF returns 416 and
                // would otherwise fail forever.
                if (total > 0 && existing == total) {
                    if (target.exists()) target.delete()
                    if (!part.renameTo(target)) part.copyTo(target, true)
                    onProgress(1f, target.length(), target.length())
                    return
                }
                // If a previous partial file is larger than the current object, it is stale.
                if (total > 0 && existing > total) {
                    part.delete(); existing = 0
                }

                val headers = if (existing > 0)
                    mapOf("Range" to "bytes=$existing-") else emptyMap()
                val conn = open(url, headers)
                val resumed = conn.responseCode == 206
                val bodyTotal = when {
                    resumed && total > 0 -> total
                    conn.contentLengthLong > 0 ->
                        conn.contentLengthLong + if (resumed) existing else 0
                    else -> total
                }
                if (!resumed && existing > 0) {
                    // Server ignored Range: restart from zero.
                    part.delete(); existing = 0
                }

                val mode = if (existing > 0) "rw" else "rw"
                RandomAccessFile(part, mode).use { raf ->
                    raf.seek(existing)
                    conn.inputStream.use { input ->
                        val buf = ByteArray(64 * 1024)
                        var read = existing
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            raf.write(buf, 0, n)
                            read += n
                            val fraction = if (bodyTotal > 0)
                                (read.toFloat() / bodyTotal).coerceIn(0f, 1f) else -1f
                            onProgress(fraction, read, bodyTotal)
                        }
                    }
                }
                conn.disconnect()
                if (total > 0 && part.length() < total) {
                    throw java.io.IOException("truncated download (${part.length()}/$total)")
                }
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) part.copyTo(target, true)
                onProgress(1f, target.length(), target.length())
                return
            } catch (t: Throwable) {
                lastError = t
                // 416 Range Not Satisfiable: the partial file no longer matches the remote
                // object (re-published package / stale file). Drop it and resume from zero.
                if (t.message?.contains("416") == true && part.exists()) part.delete()
                // Exponential backoff: 1s, 2s, 4s, 8s, 16s ...
                val waitMs = min(1000L shl (attempt - 1), 16_000L)
                try { Thread.sleep(waitMs) } catch (_: InterruptedException) {}
            }
        }
        throw IllegalStateException(I18n.s(R.string.download_failed_retry, lastError?.message ?: url))
    }

    /** Extract a zip while preserving Unix permissions stored in the entries. */
    fun unzip(zip: File, destDir: File) {
        destDir.mkdirs()
        ZipInputStream(zip.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val out = File(destDir, entry.name)
                // Guard against zip-slip.
                require(out.canonicalPath.startsWith(destDir.canonicalPath)) { "bad entry ${entry.name}" }
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { zis.copyTo(it) }
                }
                out.setReadable(true, false)
                out.setExecutable(true, false)
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }
}
