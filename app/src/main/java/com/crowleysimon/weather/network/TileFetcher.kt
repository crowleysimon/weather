package com.crowleysimon.weather.network

import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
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
    // Unit tests hold callers after joining a key flight; never held under either lock.
    internal val afterAdmission: suspend () -> Unit = {},
) : TileSource {
    private val mutex = Mutex()
    private val keyFlights = mutableMapOf<String, KeyFlight>()
    private var cacheGeneration = 0L
    private var lastAccessTimestamp = 0L
    private var accessClockInitialized = false

    /** Reference counting lets the last waiter retire exactly the lock it shared. */
    private class KeyFlight {
        val mutex = Mutex()
        var callers = 0
    }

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
        val flight = mutex.withLock {
            keyFlights.getOrPut(file.name) { KeyFlight() }.also { it.callers++ }
        }
        try {
            afterAdmission()
            flight.mutex.withLock {
                mutex.withLock { readCached(file) }?.let { return@withLock it }
                val generation = mutex.withLock { cacheGeneration }
                val bytes = download(url) ?: return@withLock null
                mutex.withLock {
                    // clear() must not be followed by an old download repopulating the cache.
                    if (generation == cacheGeneration && readCached(file) == null) {
                        publish(file, bytes)
                    }
                }
                bytes
            }
        } finally {
            withContext(NonCancellable) {
                mutex.withLock {
                    flight.callers--
                    if (flight.callers == 0) keyFlights.remove(file.name, flight)
                }
            }
        }
    }

    override suspend fun clearCache() {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                cacheGeneration++
                cacheDir.listFiles()?.forEach { it.delete() }
            }
        }
    }

    /** Run with the cache mutex: never return or publish an empty/truncated placeholder. */
    private fun readCached(file: File): ByteArray? {
        if (!file.isFile) {
            return null
        }
        if (file.length() <= 0L || file.length() > MAX_TILE_BYTES) {
            file.delete()
            accessFile(file).delete()
            return null
        }
        return try {
            file.readBytes().also { touch(file) }
        } catch (_: IOException) {
            file.delete()
            accessFile(file).delete()
            null
        }
    }

    /** A failed write or publish leaves no destination; only this call's temp is removed. */
    private fun publish(file: File, bytes: ByteArray) {
        if (bytes.isEmpty()) return
        cacheDir.mkdirs()
        val temp = File(cacheDir, "${file.name}.${UUID.randomUUID()}.part")
        try {
            temp.outputStream().buffered().use { output ->
                output.write(bytes)
                output.flush()
            }
            if (!temp.isFile || temp.length() != bytes.size.toLong()) {
                throw IOException("Tile temp write is incomplete")
            }
            TileCacheFilePublisher.publish(temp, file)
            if (!file.isFile || file.length() != bytes.size.toLong()) {
                file.delete()
                accessFile(file).delete()
                return
            }
            touch(file)
            trim()
        } catch (_: IOException) {
            file.delete()
            accessFile(file).delete()
        } finally {
            temp.delete()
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

internal object TileCacheFilePublisher {
    /**
     * API-34-compatible NIO gives replacement atomicity. The rename fallback also replaces
     * the complete file; unlike copyTo(final), neither exposes a partially copied payload.
     */
    @Volatile
    var forceRenameFallback: Boolean = false

    @Throws(IOException::class)
    fun publish(source: File, target: File) {
        if (!forceRenameFallback) {
            try {
                Files.move(
                    source.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
                return
            } catch (_: AtomicMoveNotSupportedException) {
                // The ordinary move retains source-directory atomic rename where available.
            }
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } else if (!source.renameTo(target)) {
            throw IOException("Unable to publish complete tile payload")
        }
    }
}
