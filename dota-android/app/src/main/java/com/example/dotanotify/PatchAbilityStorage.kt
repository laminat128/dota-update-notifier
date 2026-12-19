package com.example.dotanotify

import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.SystemClock
import java.io.File
import java.io.InputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

internal object PatchAbilityStorage {
    private const val MAX_CLIP = 24 * 1024 * 1024
    private const val CACHE_QUOTA = 48 * 1024 * 1024L
    private const val DEADLINE = 40_000L
    private val worker = Executors.newSingleThreadExecutor()
    private val slug = Regex("[a-z0-9_]{1,90}")
    private fun asset(hero: String, ability: String) = "ability_videos/$hero/$ability.mp4"

    fun bundled(c: Context, hero: String, ability: String): Boolean {
        if (!slug.matches(hero) || !slug.matches(ability)) return false
        return runCatching { c.assets.open(asset(hero, ability)).use { true } }.getOrDefault(false)
    }

    private fun file(dir: File, hero: String, ability: String, type: String) =
        File(dir, "$hero/$ability.$type")

    fun prepareBundled(c: Context, hero: String, ability: String,
        cancelled: AtomicBoolean, done: (File?) -> Unit) {
        worker.execute {
            if (cancelled.get()) return@execute
            val result = runCatching {
                require(slug.matches(hero) && slug.matches(ability))
                val deadline = SystemClock.elapsedRealtime() + DEADLINE
                val cache = File(c.cacheDir, "ability_bundled")
                val destination = file(cache, hero, ability, "mp4")
                if (destination.isFile && destination.length() in 12L..MAX_CLIP.toLong()) {
                    destination.setLastModified(System.currentTimeMillis())
                    return@runCatching destination
                }
                val value = c.assets.open(asset(hero, ability)).use { input ->
                    copyChecked(input, destination, "mp4", cancelled, deadline)
                }
                val entries = cache.walkTopDown().maxDepth(2).filter { it.isFile && it.extension == "mp4" }
                    .sortedBy { it.lastModified() }.toList()
                var total = entries.sumOf { it.length() }
                for (entry in entries) {
                    if (total <= CACHE_QUOTA) break
                    if (entry == value) continue
                    val size = entry.length()
                    if (entry.delete()) total -= size
                }
                value
            }.getOrNull()
            if (!cancelled.get()) done(result)
        }
    }

    private fun copyChecked(input: InputStream, destination: File, type: String,
        cancelled: AtomicBoolean, deadline: Long, limit: Long = MAX_CLIP.toLong()): File {
        val dir = checkNotNull(destination.parentFile)
        check(dir.isDirectory || dir.mkdirs())
        val pending = File.createTempFile("clip-", ".pending", dir)
        try {
            var total = 0L
            pending.outputStream().use { out ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    check(!cancelled.get() && SystemClock.elapsedRealtime() < deadline)
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    check(total <= limit)
                    out.write(buffer, 0, read)
                }
                out.fd.sync()
            }
            val head = ByteArray(12)
            check(pending.inputStream().use { it.read(head) } == head.size)
            val mp4 = head.copyOfRange(4, 8).contentEquals(byteArrayOf(102, 116, 121, 112))
            val webm = head.copyOfRange(0, 4).contentEquals(byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte()))
            check(if (type == "mp4") mp4 else webm)
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(pending.absolutePath)
                check(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes")
                check((retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) > 0)
            } finally {
                retriever.release()
            }
            check(!cancelled.get())
            check(pending.renameTo(destination))
            return destination
        } finally {
            pending.delete()
        }
    }
}
