package org.rch.register.data.backup

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import org.rch.register.data.db.AppDatabase
import org.rch.register.data.photo.PhotoStore
import org.rch.register.security.KeystoreCrypto
import org.rch.register.security.pbkdf2
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.security.SecureRandom
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

private const val MAGIC = "RCHBACKUP1"
private const val AADHAAR = "aadhaarEncrypted"
/** Parents first. */
private val TABLES = listOf("areas", "pregnant_women", "anc_visits", "delivery_outcomes",
    "newborns", "pnc_visits", "hbnc_visits")

private class NonClosingOutputStream(private val target: OutputStream) : OutputStream() {
    override fun write(b: Int) = target.write(b)
    override fun write(b: ByteArray, off: Int, len: Int) = target.write(b, off, len)
    override fun flush() = target.flush()
    override fun close() = target.flush()
}

private class NonClosingInputStream(private val source: InputStream) : InputStream() {
    override fun read(): Int = source.read()
    override fun read(b: ByteArray, off: Int, len: Int): Int = source.read(b, off, len)
    override fun close() = Unit
}

/** Call from Dispatchers.IO. */
class BackupManager(
    private val context: Context, private val database: AppDatabase,
    private val crypto: KeystoreCrypto, private val photos: PhotoStore,
) {
    fun backup(target: Uri, password: CharArray) {
        require(password.size >= 8) { "Password must have at least 8 characters" }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val key = pbkdf2(password, salt)
        try {
            val rawOut = checkNotNull(context.contentResolver.openOutputStream(target, "wt"))
            DataOutputStream(BufferedOutputStream(rawOut, 16_384)).use { out ->
                out.writeUTF(MAGIC)
                out.write(salt)
                ZipOutputStream(GcmOutputStream(out, key)).use { zip ->
                    database.runInTransaction {
                        for (table in TABLES) {
                            zip.putNextEntry(ZipEntry("table/$table"))
                            streamTableJson(table, zip)
                            zip.closeEntry()
                        }
                        photos.directory.listFiles().orEmpty().forEach { photoFile ->
                            zip.putNextEntry(ZipEntry("photo/${photoFile.name}"))
                            val plain = photos.read(photoFile.name)
                            try {
                                zip.write(plain)
                            } finally {
                                plain.fill(0)
                            }
                            zip.closeEntry()
                        }
                    }
                }
            }
        } finally {
            key.fill(0)
        }
    }

    private fun streamTableJson(table: String, zip: ZipOutputStream) {
        val writer = JsonWriter(OutputStreamWriter(NonClosingOutputStream(zip), Charsets.UTF_8))
        writer.beginArray()
        database.openHelper.writableDatabase.query("SELECT * FROM $table").use { c ->
            val colCount = c.columnCount
            val colNames = Array(colCount) { i -> c.getColumnName(i) }
            while (c.moveToNext()) {
                writer.beginObject()
                for (i in 0 until colCount) {
                    val name = colNames[i]
                    writer.name(name)
                    when (c.getType(i)) {
                        Cursor.FIELD_TYPE_NULL -> writer.nullValue()
                        Cursor.FIELD_TYPE_INTEGER -> writer.value(c.getLong(i))
                        Cursor.FIELD_TYPE_FLOAT -> writer.value(c.getDouble(i))
                        else -> {
                            val raw = c.getString(i)
                            writer.value(if (name == AADHAAR) crypto.decryptText(raw) else raw)
                        }
                    }
                }
                writer.endObject()
            }
        }
        writer.endArray()
        writer.flush()
    }

    private fun readHeader(input: DataInputStream): ByteArray {
        require(input.readUTF() == MAGIC) { "Not a backup file" }
        return ByteArray(16).also { input.readFully(it) }
    }

    private fun streamZipEntries(
        source: Uri,
        expectedSalt: ByteArray,
        key: ByteArray,
        each: (String, ZipInputStream) -> Unit,
    ) {
        val rawIn = checkNotNull(context.contentResolver.openInputStream(source))
        DataInputStream(BufferedInputStream(rawIn, 16_384)).use { input ->
            val salt = readHeader(input)
            require(salt.contentEquals(expectedSalt)) { "Backup file changed during restore" }
            val plain = GcmInputStream(input, key)
            val zip = ZipInputStream(plain)
            while (true) {
                val entry = zip.nextEntry ?: break
                each(entry.name, zip)
            }
            // Drain the zip directory so the final chunk is authenticated.
            val rest = ByteArray(8192)
            while (plain.read(rest) != -1) Unit
        }
    }

    /** Replaces all records. The whole file is verified before anything is changed. */
    fun restore(source: Uri, password: CharArray) {
        // Read salt and derive PBKDF2 key once, then reuse across verify & restore passes.
        val salt = DataInputStream(
            BufferedInputStream(checkNotNull(context.contentResolver.openInputStream(source)), 1024),
        ).use { readHeader(it) }
        val key = pbkdf2(password, salt)
        try {
            val found = mutableSetOf<String>()
            streamZipEntries(source, salt, key) { name, _ -> found.add(name) }
            require(TABLES.all { "table/$it" in found }) { "Incomplete backup" }

            val restored = mutableSetOf<String>()
            val copyBuf = ByteArray(16_384)
            val restoreNow = System.currentTimeMillis()
            database.runInTransaction {
                val db = database.openHelper.writableDatabase
                db.execSQL("DELETE FROM sync_cursors")
                TABLES.asReversed().forEach { db.execSQL("DELETE FROM $it") }
                val tableColumns = TABLES.associateWith { tbl ->
                    val cols = HashSet<String>()
                    db.query("PRAGMA table_info(`$tbl`)").use { c ->
                        val nameIdx = c.getColumnIndex("name")
                        while (c.moveToNext()) {
                            if (nameIdx >= 0) cols.add(c.getString(nameIdx))
                        }
                    }
                    cols
                }
                streamZipEntries(source, salt, key) { name, zip ->
                    if (name.startsWith("photo/")) {
                        val file = name.removePrefix("photo/")
                        val out = ByteArrayOutputStream(64 * 1024)
                        while (true) {
                            val n = zip.read(copyBuf)
                            if (n == -1) break
                            out.write(copyBuf, 0, n)
                        }
                        val plainBytes = out.toByteArray()
                        try {
                            photos.write(file, plainBytes)
                        } finally {
                            plainBytes.fill(0)
                        }
                        restored.add(file)
                    } else {
                        val table = name.removePrefix("table/")
                        require(table in TABLES)
                        val validCols = tableColumns[table].orEmpty()
                        val reader = JsonReader(InputStreamReader(NonClosingInputStream(zip), Charsets.UTF_8))
                        reader.beginArray()
                        val values = ContentValues()
                        while (reader.hasNext()) {
                            values.clear()
                            reader.beginObject()
                            while (reader.hasNext()) {
                                val col = reader.nextName()
                                if (col !in validCols) {
                                    reader.skipValue()
                                    continue
                                }
                                when (reader.peek()) {
                                    JsonToken.NULL -> {
                                        reader.nextNull()
                                        values.putNull(col)
                                    }
                                    JsonToken.NUMBER -> {
                                        val raw = reader.nextString()
                                        val asLong = raw.toLongOrNull()
                                        if (asLong != null) values.put(col, asLong)
                                        else values.put(col, raw.toDouble())
                                    }
                                    JsonToken.BOOLEAN -> {
                                        values.put(col, if (reader.nextBoolean()) 1 else 0)
                                    }
                                    else -> {
                                        val s = reader.nextString()
                                        values.put(col, if (col == AADHAAR) crypto.encryptText(s) else s)
                                    }
                                }
                            }
                            reader.endObject()
                            // Backfill Phase 2 sync columns so offline v5 .rchbak backups restore seamlessly.
                            if ("recordUuid" in validCols && values.getAsString("recordUuid").isNullOrBlank()) {
                                values.put("recordUuid", UUID.randomUUID().toString())
                            }
                            if ("updatedAt" in validCols && !values.containsKey("updatedAt")) {
                                values.put("updatedAt", restoreNow)
                            }
                            if ("updatedByName" in validCols && !values.containsKey("updatedByName")) {
                                values.put("updatedByName", "")
                            }
                            if ("isDeleted" in validCols && !values.containsKey("isDeleted")) {
                                values.put("isDeleted", 0)
                            }
                            if ("syncState" in validCols) {
                                values.put("syncState", "PENDING_PUSH")
                            }
                            if ("reportPhotoPaths" in validCols && !values.containsKey("reportPhotoPaths")) {
                                values.put("reportPhotoPaths", "")
                            }
                            db.insert(table, SQLiteDatabase.CONFLICT_ABORT, values)
                        }
                        reader.endArray()
                    }
                }
            }
            photos.directory.listFiles().orEmpty().filter { it.name !in restored }.forEach { it.delete() }
        } finally {
            key.fill(0)
        }
    }
}
