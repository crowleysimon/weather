package com.crowleysimon.weather.network

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** A real access-time disk LRU with independently bounded network response bodies. */
class TileFetcher(
    private val client: OkHttpClient,
    private val cacheDir: File,
    private val capBytes: Long = DEFAULT_CAP_BYTES,
    private val now: () -> Long = { System.currentTimeMillis() },
) : TileSource {
    private val mutex = Mutex()
    private var lastAccessTimestamp = 0L
    private var accessClockInitialized = false

    /** Wall-clock ties, process restarts, or regressions must never lose access order. */
    private fun touch(file: File) {
        if (!accessClockInitialized) {
            lastAccessTimestamp = cacheDir.listFiles().orEmpty()
                .filter { it.name.endsWith(".access") }
                .maxOfOrNull { runCatching { it.readText().toLong() }.getOrDefault(0L) } ?: 0L
            accessClockInitialized = true
        }
        lastAccessTimestamp = maxOf(now(), lastAccessTimestamp + 1)
        accessFile(file).writeText(lastAccessTimestamp.toString())
    }

    override suspend fun fetch(url: String): ByteArray? = withContext(Dispatchers.IO) {
        val file = cacheDir.resolve(cacheKey(url))
        mutex.withLock {
            if (file.isFile && file.length() > MAX_TILE_BYTES) {
                file.delete()
                accessFile(file).delete()
            }
            if (file.isFile && file.length() > 0) {
                return@withContext runCatching {
                    file.readBytes().also { touch(file) }
                }.getOrNull()
            }
        }
        val bytes = download(url) ?: return@withContext null
        mutex.withLock {
            runCatching {
                cacheDir.mkdirs()
                val temp = File(cacheDir, "${file.name}.part")
                temp.writeBytes(bytes)
                if (!temp.renameTo(file)) {
                    temp.copyTo(file, overwrite = true)
                    temp.delete()
                }
                touch(file)
                trim()
            }
        }
        bytes
    }

    override suspend fun clearCache() {
        withContext(Dispatchers.IO) {
            mutex.withLock { cacheDir.listFiles()?.forEach { it.delete() } }
        }
    }

    private fun download(url: String): ByteArray? = try {
        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) null else response.body.readLimitedBytes(MAX_TILE_BYTES).takeIf { it.isNotEmpty() }
        }
    } catch (_: IOException) {
        null
    }

    private fun accessFile(tile: File): File = File(cacheDir, "${tile.name}.access")

    /** A missing marker must not turn an evictable newer tile into a fresh legacy one. */
    private fun lastAccess(file: File): Long = when {
        file.name.endsWith(".access") || file.name.endsWith(".part") -> Long.MAX_VALUE
        accessFile(file).isFile -> runCatching {
            accessFile(file).readText().toLong()
        }.getOrDefault(Long.MIN_VALUE)
        else -> file.lastModified()
    }

    private fun trim() {
        val files = cacheDir.listFiles()?.filter { it.isFile && !it.name.endsWith(".access") && !it.name.endsWith(".part") }
            ?: return
        if (files.sumOf { it.length() } <= capBytes) return
        var excess = files.sumOf { it.length() } - capBytes
        files.sortedBy { lastAccess(it) }.forEach { file ->
            if (excess <= 0L) return@forEach
            excess -= file.length()
            if (file.delete()) accessFile(file).delete()
        }
        cacheDir.listFiles()?.filter {
            it.name.endsWith(".access") && !File(cacheDir, it.name.removeSuffix(".access")).exists()
        }?.forEach(File::delete)
    }

    companion object {
        const val DEFAULT_CAP_BYTES: Long = 24L * 1024 * 1024
        internal const val MAX_TILE_BYTES: Long = 1024L * 1024

        fun cacheKey(url: String): String = MessageDigest.getInstance("SHA-256")
            .digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
