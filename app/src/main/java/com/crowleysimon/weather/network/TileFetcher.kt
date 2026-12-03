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

/**
 * Fetches map tiles through a disk LRU cache (app-private). Returns null on any
 * HTTP/IO failure so callers can render a blank tile instead of failing a screen
 * (spec §9). Cache keys are URL digests; the cap trims oldest-first by mtime.
 */
class TileFetcher(
    private val client: OkHttpClient,
    private val cacheDir: File,
    private val capBytes: Long = DEFAULT_CAP_BYTES,
) : TileSource {
    private val mutex = Mutex()

    override suspend fun fetch(url: String): ByteArray? = withContext(Dispatchers.IO) {
        val file = cacheDir.resolve(cacheKey(url))
        mutex.withLock {
            if (file.exists() && file.length() > 0) {
                return@withContext runCatching { file.readBytes() }.getOrNull()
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
                trim()
            }
        }
        bytes
    }

    override suspend fun clearCache() {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                cacheDir.listFiles()?.forEach { it.delete() }
            }
        }
    }

    private fun download(url: String): ByteArray? = try {
        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                null
            } else {
                response.body.bytes().takeIf { it.isNotEmpty() }
            }
        }
    } catch (_: IOException) {
        null
    }

    private fun trim() {
        val files = cacheDir.listFiles()?.filter { it.isFile } ?: return
        var total = files.sumOf { it.length() }
        if (total <= capBytes) return
        val oldestFirst = files.sortedWith(compareBy({ it.lastModified() }, { it.name }))
        for (file in oldestFirst) {
            if (total <= capBytes) break
            total -= file.length()
            file.delete()
        }
    }

    companion object {
        const val DEFAULT_CAP_BYTES: Long = 24L * 1024 * 1024

        fun cacheKey(url: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
