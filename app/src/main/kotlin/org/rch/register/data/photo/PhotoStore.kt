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

    /** In-memory only (cleared on process exit), capped at 8 MB for smooth list scrolling. */
    private val thumbCache = object : LruCache<String, Bitmap>(8 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    fun newTempFile(): File = File.createTempFile("capture_", ".jpg", context.cacheDir)

    fun import(uri: Uri): String {
        val temp = newTempFile()
        try {
            checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                temp.outputStream().use { input.copyTo(it) }
            }
            return import(temp)
        } finally {
            temp.delete()
        }
    }

    /** Takes ownership of [temp] and always deletes it. Returns the relative file name. */
    fun import(temp: File): String {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(temp.path, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1280) sample *= 2
            val source = checkNotNull(BitmapFactory.decodeFile(temp.path,
                BitmapFactory.Options().apply { inSampleSize = sample })) { "Not an image" }
            val exif = ExifInterface(temp)
            val scale = minOf(1f, 1280f / maxOf(source.width, source.height))
            val matrix = Matrix().apply {
                postScale(scale, scale)
                if (exif.isFlipped) postScale(-1f, 1f)
                postRotate(exif.rotationDegrees.toFloat())
            }
            val fixed = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
            val jpeg = ByteArrayOutputStream().also { fixed.compress(Bitmap.CompressFormat.JPEG, 78, it) }
            val name = "${UUID.randomUUID()}.enc"
            write(name, jpeg.toByteArray())
            return name
        } finally {
            temp.delete()
        }
    }

    fun write(name: String, plain: ByteArray) {
        thumbCache.remove(name)
        file(name).writeBytes(crypto.encrypt(plain))
    }

    fun read(name: String): ByteArray = crypto.decrypt(file(name).readBytes())

    fun load(name: String): Bitmap? = read(name).let { BitmapFactory.decodeByteArray(it, 0, it.size) }

    fun cachedThumbnail(name: String): Bitmap? = thumbCache.get(name)

    fun loadThumbnail(name: String, maxPx: Int = 192): Bitmap? {
        thumbCache.get(name)?.let { return it }
        val bytes = read(name)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return null
        thumbCache.put(name, bmp)
        return bmp
    }

    fun delete(name: String): Boolean {
        thumbCache.remove(name)
        return file(name).delete()
    }

    private fun file(name: String): File {
        require(name.matches(Regex("[A-Za-z0-9-]+\\.enc"))) { "Bad file name" }
        return File(directory, name)
    }
}
