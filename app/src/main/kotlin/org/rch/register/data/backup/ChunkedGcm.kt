package org.rch.register.data.backup

import java.io.*
import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

private const val CHUNK = 256 * 1024

private fun gcm(mode: Int, key: ByteArray, index: Int, last: Boolean): Cipher =
    Cipher.getInstance("AES/GCM/NoPadding").apply {
        val iv = ByteBuffer.allocate(12).putInt(8, index).array()
        init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        updateAAD(byteArrayOf(if (last) 1 else 0))
    }

/** Encrypts in chunks so large backups do not exhaust memory. Use each key once. */
class GcmOutputStream(private val out: DataOutputStream, private val key: ByteArray) : OutputStream() {
    private val buffer = ByteArray(CHUNK)
    private var used = 0
    private var index = 0
    private var closed = false

    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
    override fun write(b: ByteArray, off: Int, len: Int) {
        var done = 0
        while (done < len) {
            if (used == CHUNK) emit(false)
            val n = minOf(len - done, CHUNK - used)
            b.copyInto(buffer, used, off + done, off + done + n)
            used += n
            done += n
        }
    }
    private fun emit(last: Boolean) {
        val sealed = gcm(Cipher.ENCRYPT_MODE, key, index++, last).doFinal(buffer, 0, used)
        out.writeBoolean(last)
        out.writeInt(sealed.size)
        out.write(sealed)
        used = 0
    }
    override fun close() {
        if (closed) return
        closed = true
        emit(true)
        out.close()
    }
}

/** A wrong password, edit or truncation throws instead of returning partial data as complete. */
class GcmInputStream(private val input: DataInputStream, private val key: ByteArray) : InputStream() {
    private var chunk = ByteArray(0)
    private var position = 0
    private var index = 0
    private var finished = false

    private fun fill(): Boolean {
        while (position == chunk.size) {
            if (finished) return false
            val last = input.readBoolean()
            val size = input.readInt()
            if (size !in 16..CHUNK + 16) throw IOException("Damaged backup")
            val sealed = ByteArray(size).also { input.readFully(it) }
            chunk = gcm(Cipher.DECRYPT_MODE, key, index++, last).doFinal(sealed)
            position = 0
            finished = last
        }
        return true
    }
    override fun read(): Int = if (fill()) chunk[position++].toInt() and 0xff else -1
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (!fill()) return -1
        val n = minOf(len, chunk.size - position)
        chunk.copyInto(b, off, position, position + n)
        position += n
        return n
    }
    override fun close() = input.close()
}
