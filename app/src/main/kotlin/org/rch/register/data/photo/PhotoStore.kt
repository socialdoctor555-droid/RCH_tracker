package org.rch.register.data.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.LruCache
import androidx.exifinterface.media.ExifInterface
import org.rch.register.security.KeystoreCrypto
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/** Call from Dispatchers.IO. Only encrypted files are kept; nothing goes to MediaStore. */
class PhotoStore(private val context: Context, private val crypto: KeystoreCrypto) {
    val directory = File(context.filesDir, "private_docs").apply { mkdirs() }

    /** In-memory only (cleared on background/trimMemory and process exit), capped at 6 MB. */
    private val thumbCache = object : LruCache<String, Bitmap>(6 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    fun trimMemory() {
        thumbCache.evictAll()
    }

    fun newTempFile(): File = File.createTempFile("capture_", ".jpg", context.cacheDir)

    fun import(uri: Uri): String {
        val temp = newTempFile()
        try {
            checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                temp.outputStream().use { input.copyTo(it, bufferSize = 16_384) }
            }
            return import(temp)
        } finally {
            temp.delete()
        }
    }

    /** Takes ownership of [temp] and always deletes it. Returns the relative file name. */
    fun import(temp: File): String {
        var source: Bitmap? = null
        var fixed: Bitmap? = null
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(temp.path, bounds)
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            check(maxDim > 0) { "Not an image" }
            var sample = 1
            while (maxDim / (sample * 2) >= 1280) sample *= 2
            val decoded = checkNotNull(
                BitmapFactory.decodeFile(
                    temp.path,
                    BitmapFactory.Options().apply { inSampleSize = sample },
                ),
            ) { "Not an image" }
            source = decoded
            val exif = ExifInterface(temp)
            val scale = minOf(1f, 1280f / maxOf(decoded.width, decoded.height))
            val matrix = Matrix().apply {
                postScale(scale, scale)
                if (exif.isFlipped) postScale(-1f, 1f)
                postRotate(exif.rotationDegrees.toFloat())
            }
            val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            fixed = rotated
            if (rotated !== decoded) {
                decoded.recycle()
                source = null
            }
            val jpegBytes = ByteArrayOutputStream(64 * 1024).also {
                rotated.compress(Bitmap.CompressFormat.JPEG, 78, it)
            }.toByteArray()
            rotated.recycle()
            fixed = null
            val name = "${UUID.randomUUID()}.enc"
            write(name, jpegBytes)
            return name
        } finally {
            val f = fixed
            if (f != null && !f.isRecycled) f.recycle()
            val s = source
            if (s != null && !s.isRecycled) s.recycle()
            temp.delete()
        }
    }

    fun exists(name: String): Boolean = runCatching { file(name).exists() }.getOrDefault(false)

    fun isValidName(name: String): Boolean = VALID_NAME.matches(name)

    fun write(name: String, plain: ByteArray) {
        thumbCache.remove(name)
        file(name).writeBytes(crypto.encrypt(plain))
    }

    /** Stores bytes already encrypted with [KeystoreCrypto], clearing any cached thumbnail. */
    fun writePreEncrypted(name: String, encrypted: ByteArray): Boolean {
        thumbCache.remove(name)
        val target = file(name)
        target.writeBytes(encrypted)
        return target.exists() && target.length() > 0L
    }

    fun read(name: String): ByteArray = crypto.decrypt(file(name).readBytes())

    /** Decodes viewer photo with safe bounds (preserves full 1280 px resolution while guarding against oversized legacy files). */
    fun load(name: String, maxPx: Int = 1600): Bitmap? {
        val bytes = read(name)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        if (maxDim <= 0) return null
        var sample = 1
        while (maxDim / (sample * 2) >= maxPx) sample *= 2
        return BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )
    }

    fun cachedThumbnail(name: String): Bitmap? = thumbCache.get(name)

    fun loadThumbnail(name: String, maxPx: Int = 192): Bitmap? {
        thumbCache.get(name)?.let { return it }
        val bytes = read(name)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        if (maxDim <= 0) return null
        var sample = 1
        while (maxDim / (sample * 2) >= maxPx) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                // Stored photos are opaque JPEGs; RGB_565 cuts thumbnail native & GPU texture RAM in half.
                inPreferredConfig = Bitmap.Config.RGB_565
            },
        ) ?: return null
        thumbCache.put(name, bmp)
        return bmp
    }

    fun delete(name: String): Boolean {
        thumbCache.remove(name)
        return file(name).delete()
    }

    private fun file(name: String): File {
        require(VALID_NAME.matches(name)) { "Bad file name" }
        return File(directory, name)
    }

    companion object {
        private val VALID_NAME = Regex("[A-Za-z0-9-]+\\.enc")
    }
}
