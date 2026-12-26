package org.rch.register.data.backup

import java.io.*
import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

private const val CHUNK = 256 * 1024
private val AAD_MORE = byteArrayOf(0)
private val AAD_LAST = byteArrayOf(1)

private fun gcm(mode: Int, keySpec: SecretKeySpec, iv: ByteArray, index: Int, last: Boolean): Cipher =
    Cipher.getInstance("AES/GCM/NoPadding").apply {
        ByteBuffer.wrap(iv).putInt(8, index)
        init(mode, keySpec, GCMParameterSpec(128, iv))
        updateAAD(if (last) AAD_LAST else AAD_MORE)
    }

/** Encrypts in chunks so large backups do not exhaust memory. Use each key once. */
class GcmOutputStream(private val out: DataOutputStream, key: ByteArray) : OutputStream() {
    private val keySpec = SecretKeySpec(key, "AES")
    private val iv = ByteArray(12)
    private val buffer = ByteArray(CHUNK)
    private var used = 0
    private var index = 0
    private var closed = false

    override fun write(b: Int) {
        if (used == CHUNK) emit(false)
        buffer[used++] = b.toByte()
    }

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
        val sealed = gcm(Cipher.ENCRYPT_MODE, keySpec, iv, index++, last).doFinal(buffer, 0, used)
        out.writeBoolean(last)
        out.writeInt(sealed.size)
        out.write(sealed)
        used = 0
    }

    override fun close() {
        if (closed) return
        closed = true
        try {
            emit(true)
        } finally {
            buffer.fill(0)
            out.close()
        }
    }
}

/** A wrong password, edit or truncation throws instead of returning partial data as complete. */
class GcmInputStream(private val input: DataInputStream, key: ByteArray) : InputStream() {
    private val keySpec = SecretKeySpec(key, "AES")
    private val iv = ByteArray(12)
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
            chunk.fill(0)
            chunk = gcm(Cipher.DECRYPT_MODE, keySpec, iv, index++, last).doFinal(sealed)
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

    override fun close() {
        chunk.fill(0)
        input.close()
    }
}
