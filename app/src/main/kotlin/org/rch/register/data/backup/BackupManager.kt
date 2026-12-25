package org.rch.register.data.backup

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import org.rch.register.data.db.AppDatabase
import org.rch.register.data.photo.PhotoStore
import org.rch.register.security.KeystoreCrypto
import org.rch.register.security.pbkdf2
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

private const val MAGIC = "RCHBACKUP1"
private const val AADHAAR = "aadhaarEncrypted"
/** Parents first. */
private val TABLES = listOf("areas", "pregnant_women", "anc_visits", "delivery_outcomes",
    "newborns", "pnc_visits", "hbnc_visits")

/** Call from Dispatchers.IO. */
class BackupManager(
    private val context: Context, private val database: AppDatabase,
    private val crypto: KeystoreCrypto, private val photos: PhotoStore,
) {
    fun backup(target: Uri, password: CharArray) {
        require(password.size >= 8) { "Password must have at least 8 characters" }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val out = DataOutputStream(checkNotNull(context.contentResolver.openOutputStream(target, "wt")))
        out.writeUTF(MAGIC)
        out.write(salt)
        ZipOutputStream(GcmOutputStream(out, pbkdf2(password, salt))).use { zip ->
            fun entry(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            database.runInTransaction {
                for (table in TABLES) entry("table/$table", dump(table).toString().toByteArray())
                photos.directory.listFiles().orEmpty().forEach { entry("photo/${it.name}", photos.read(it.name)) }
            }
        }
    }

    private fun dump(table: String): JSONArray {
        val rows = JSONArray()
        database.openHelper.writableDatabase.query("SELECT * FROM $table").use { c ->
            while (c.moveToNext()) {
                val row = JSONObject()
                for (i in 0 until c.columnCount) {
                    val name = c.getColumnName(i)
                    val value: Any = when (c.getType(i)) {
                        Cursor.FIELD_TYPE_NULL -> JSONObject.NULL
                        Cursor.FIELD_TYPE_INTEGER -> c.getLong(i)
                        Cursor.FIELD_TYPE_FLOAT -> c.getDouble(i)
                        else -> c.getString(i).let { if (name == AADHAAR) crypto.decryptText(it) else it }
                    }
                    row.put(name, value)
                }
                rows.put(row)
            }
        }
        return rows
    }

    private fun read(source: Uri, password: CharArray, each: (String, () -> ByteArray) -> Unit) {
        DataInputStream(checkNotNull(context.contentResolver.openInputStream(source))).use { input ->
            require(input.readUTF() == MAGIC) { "Not a backup file" }
            val salt = ByteArray(16).also { input.readFully(it) }
            val plain = GcmInputStream(input, pbkdf2(password, salt))
            val zip = ZipInputStream(plain)
            while (true) {
                val entry = zip.nextEntry ?: break
                each(entry.name) { zip.readBytes() }
            }
            // Drain the zip directory so the final chunk is authenticated.
            val rest = ByteArray(8192)
            while (plain.read(rest) != -1) Unit
        }
    }

    /** Replaces all records. The whole file is verified before anything is changed. */
    fun restore(source: Uri, password: CharArray) {
        val found = mutableSetOf<String>()
        read(source, password) { name, _ -> found.add(name) }
        require(TABLES.all { "table/$it" in found }) { "Incomplete backup" }
        val restored = mutableSetOf<String>()
        database.runInTransaction {
            val db = database.openHelper.writableDatabase
            TABLES.asReversed().forEach { db.execSQL("DELETE FROM $it") }
            read(source, password) { name, bytes ->
                if (name.startsWith("photo/")) {
                    val file = name.removePrefix("photo/")
                    photos.write(file, bytes())
                    restored.add(file)
                } else {
                    val table = name.removePrefix("table/")
                    require(table in TABLES)
                    val rows = JSONArray(String(bytes()))
                    for (i in 0 until rows.length()) {
                        val row = rows.getJSONObject(i)
                        val values = ContentValues()
                        for (key in row.keys()) when (val v = row.get(key)) {
                            JSONObject.NULL -> values.putNull(key)
                            is Int -> values.put(key, v)
                            is Long -> values.put(key, v)
                            is Number -> values.put(key, v.toDouble())
                            else -> values.put(key, if (key == AADHAAR) crypto.encryptText("$v") else "$v")
                        }
                        db.insert(table, SQLiteDatabase.CONFLICT_ABORT, values)
                    }
                }
            }
        }
        photos.directory.listFiles().orEmpty().filter { it.name !in restored }.forEach { it.delete() }
    }
}
