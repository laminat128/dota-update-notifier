package com.example.dotanotify

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.util.LruCache
import android.view.View
import android.view.ViewTreeObserver
import android.widget.ImageView
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

internal object PatchNotesImages {
    private val source = "https://cdn.cloudflare.steamstatic.com/apps/dota2/images/dota_react/"
    private val slug = Regex("[a-z0-9_]{1,90}")
    private val executor = Executors.newFixedThreadPool(2)
    private val memory = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    private val failed = LruCache<String, Long>(128)
    private val diskLock = Any()

    fun validSlug(slug: String): Boolean = this.slug.matches(slug)

    fun thumbnail(c: Context, slug: String, hero: Boolean, placeholder: Int): ImageView =
        ImageView(c).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(placeholder)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            if (validSlug(slug)) {
                val kind = if (hero) "heroes" else "abilities"
                val key = "$kind-$slug.png"
                val app = c.applicationContext
                addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    private var pending: ViewTreeObserver.OnPreDrawListener? = null
                    private var observer: ViewTreeObserver? = null
                    override fun onViewAttachedToWindow(view: View) {
                        observer = view.viewTreeObserver
                        pending = ViewTreeObserver.OnPreDrawListener {
                            if (view.isShown && view.getGlobalVisibleRect(Rect())) {
                                stop()
                                load(app, this@apply, key, "$kind/$slug.png")
                            }
                            true
                        }.also { observer?.addOnPreDrawListener(it) }
                    }
                    override fun onViewDetachedFromWindow(view: View) = stop()
                    private fun stop() {
                        pending?.let { listener -> observer?.takeIf { it.isAlive }?.removeOnPreDrawListener(listener) }
                        pending = null
                        observer = null
                    }
                })
            }
        }

    private fun load(c: Context, target: ImageView, key: String, path: String) {
        memory.get(key)?.let { target.setImageBitmap(it); return }
        if ((failed.get(key) ?: 0L) > System.currentTimeMillis()) return
        val weak = java.lang.ref.WeakReference(target)
        executor.execute {
            if (weak.get()?.isAttachedToWindow != true) return@execute
            val bitmap = memory.get(key) ?: runCatching { fromDiskOrNetwork(c, key, path) }.getOrNull()
            if (bitmap == null) {
                failed.put(key, System.currentTimeMillis() + 300_000L)
            } else {
                memory.put(key, bitmap)
                weak.get()?.post { weak.get()?.takeIf { it.isAttachedToWindow }?.setImageBitmap(bitmap) }
            }
        }
    }

    private fun fromDiskOrNetwork(c: Context, key: String, path: String): Bitmap? {
        val dir = File(c.cacheDir, "patch_media")
        val file = File(dir, key)
        if (file.isFile) decode(file.readBytes())?.let { file.setLastModified(System.currentTimeMillis()); return it }
        val conn = URL(source + path).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = false
        conn.connectTimeout = 4000
        conn.readTimeout = 4000
        val bytes = try {
            if (conn.responseCode != 200 || !conn.contentType.orEmpty().startsWith("image/png")) return null
            conn.inputStream.use { input ->
                val buf = ByteArray(8192)
                val out = ByteArrayOutputStream()
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (out.size() + n > 350_000) return null
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
        } finally {
            conn.disconnect()
        }
        val bitmap = decode(bytes) ?: return null
        runCatching { synchronized(diskLock) {
            dir.mkdirs()
            val temp = File.createTempFile("patch", ".tmp", dir)
            try { temp.writeBytes(bytes); temp.renameTo(file) } finally { temp.delete() }
            val candidates = dir.listFiles()?.filter { it.extension == "png" }?.sortedBy { it.lastModified() }.orEmpty()
            var total = candidates.sumOf { it.length() }
            for (old in candidates) {
                if (total <= 12 * 1024 * 1024L) break
                val size = old.length()
                if (old.delete()) total -= size
            }
        } }
        return bitmap
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        if (bytes.size > 350_000) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth !in 1..1024 || bounds.outHeight !in 1..1024) return null
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
            inSampleSize = if (maxOf(bounds.outWidth, bounds.outHeight) > 256) 2 else 1
        })
    }
}
