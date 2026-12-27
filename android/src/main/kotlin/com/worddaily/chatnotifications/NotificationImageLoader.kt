package com.worddaily.chatnotifications

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.LruCache
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.URL
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** Optional cosmetics only. Never delays message delivery or logs image URLs. */
internal class NotificationImageLoader(
    private val fetcher: (String, () -> Boolean) -> Bitmap? = { url, current -> download(url, current) },
    private val executor: Executor = ThreadPoolExecutor(2, 2, 30, TimeUnit.SECONDS,
        ArrayBlockingQueue<Runnable>(32), { task -> Thread(task, "wd-notification-image").apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy()),
    private val dispatch: (() -> Unit) -> Unit = { task -> Handler(Looper.getMainLooper()).post { task() }; Unit },
) {
    private val epoch = AtomicLong()
    private val lock = Any()
    private val pending = mutableMapOf<String, Long>()
    private val cache = object : LruCache<String, Bitmap>(2 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private fun key(owner: String, url: String) = ChatEvent.digest("$owner\u0000$url")
    fun get(owner: String, url: String?): Bitmap? = url?.let { cache.get(key(owner, it)) }
    fun request(owner: String, url: String, ready: () -> Unit) {
        if (validUrl(url) == null) { NotificationImageDiagnostics.record(NotificationImageDiagnostics.Stage.URL_REJECTED); return }
        val id = key(owner, url)
        val version = epoch.get()
        synchronized(lock) {
            if (pending.containsKey(id) || cache.get(id) != null) return
            pending[id] = version
        }
        try {
            executor.execute {
                val current = { epoch.get() == version && !Thread.currentThread().isInterrupted }
                try {
                    if (current()) {
                        val bitmap = fetcher(url, current)
                        synchronized(lock) { if (bitmap != null && current()) cache.put(id, bitmap) }
                        if (bitmap != null && current()) dispatch { if (epoch.get() == version) ready() }
                    }
                } catch (_: Exception) { NotificationImageDiagnostics.record(NotificationImageDiagnostics.Stage.DOWNLOAD_FAILED) }
                finally { synchronized(lock) { if (pending[id] == version) pending.remove(id) } }
            }
        } catch (_: RejectedExecutionException) {
            synchronized(lock) { if (pending[id] == version) pending.remove(id) }
        }
    }
    fun clear() { synchronized(lock) { epoch.incrementAndGet(); pending.clear(); cache.evictAll() } }
    fun close() { clear(); (executor as? ExecutorService)?.shutdownNow() }
    companion object {
        private val hosts = setOf("assets.worddailyapp.com", "firebasestorage.googleapis.com", "storage.googleapis.com")
        private const val BUCKET = "worddaily-93695.firebasestorage.app"
        private const val MAX_BYTES = 1024 * 1024
        /** Additional CDN hosts require explicit review, never payload configuration. */
        fun validUrl(value: String?): String? = runCatching {
            if (value.isNullOrBlank() || value.length > 4096 || value.any(Char::isISOControl)) return null
            val uri = URI(value)
            if (uri.scheme != "https" || uri.host?.lowercase() !in hosts || uri.userInfo != null ||
                uri.fragment != null || (uri.port != -1 && uri.port != 443)) return null
            val parts = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
            when (uri.host.lowercase()) {
                "firebasestorage.googleapis.com" -> if (parts.size < 4 || parts[0] != "v0" || parts[1] != "b" || parts[2] != BUCKET || parts[3] != "o") return null
                "storage.googleapis.com" -> if (parts.firstOrNull() != BUCKET) return null
            }
            value
        }.getOrNull()
        private fun download(value: String, current: () -> Boolean): Bitmap? {
            if (validUrl(value) == null || !current()) return null
            return readConnection(URL(value).openConnection() as javax.net.ssl.HttpsURLConnection, current)
        }
        internal fun readConnection(connection: javax.net.ssl.HttpsURLConnection, current: () -> Boolean): Bitmap? {
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 4000
                connection.readTimeout = 4000
                connection.setRequestProperty("Accept", "image/png,image/jpeg,image/webp")
                val status=connection.responseCode
                if(!current())return null
                if(status!=200){
                    NotificationImageDiagnostics.record(when(status){
                        in 300..399->NotificationImageDiagnostics.Stage.HTTP_REDIRECT
                        401,403->NotificationImageDiagnostics.Stage.HTTP_DENIED
                        404->NotificationImageDiagnostics.Stage.HTTP_MISSING
                        else->NotificationImageDiagnostics.Stage.HTTP_FAILURE
                    });return null
                }
                val type = connection.contentType?.substringBefore(';')?.trim()?.lowercase()
                if (type !in setOf("image/png", "image/jpeg", "image/webp") || connection.contentLength > MAX_BYTES) { NotificationImageDiagnostics.record(NotificationImageDiagnostics.Stage.CONTENT_REJECTED); return null }
                val deadline = SystemClock.elapsedRealtime() + 8000
                val bytes = connection.inputStream.use { input ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        if (!current() || SystemClock.elapsedRealtime() > deadline) return null
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (output.size() + count > MAX_BYTES) return null
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                }
                if (!current()) return null
                val decoded=decode(bytes)
                NotificationImageDiagnostics.record(if(decoded==null)NotificationImageDiagnostics.Stage.DECODE_FAILURE else NotificationImageDiagnostics.Stage.IMAGE_READY)
                return decoded
            } finally { connection.disconnect() }
        }
        internal fun decode(bytes: ByteArray): Bitmap? {
            if (bytes.size > MAX_BYTES || bytes.size < 12) return null
            val png = bytes.take(8).map { it.toInt() and 255 } == listOf(137,80,78,71,13,10,26,10)
            val jpeg = (bytes[0].toInt() and 255)==255 && (bytes[1].toInt() and 255)==216 && (bytes[2].toInt() and 255)==255
            val webp = String(bytes,0,4,Charsets.US_ASCII)=="RIFF" && String(bytes,8,4,Charsets.US_ASCII)=="WEBP"
            if (!png && !jpeg && !webp) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || bounds.outWidth.toLong() * bounds.outHeight > 16_000_000) return null
            var sample = 1
            while (bounds.outWidth / sample > 192 || bounds.outHeight / sample > 192) sample *= 2
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
            val result = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
            val scale = maxOf(96f / decoded.width, 96f / decoded.height)
            val matrix = Matrix().apply { setScale(scale, scale); postTranslate((96 - decoded.width * scale) / 2, (96 - decoded.height * scale) / 2) }
            val shader = BitmapShader(decoded, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(matrix) }
            Canvas(result).drawCircle(48f, 48f, 48f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader })
            decoded.recycle()
            return result
        }
    }
}
