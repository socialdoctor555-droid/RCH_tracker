package org.rch.register.data.sync

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.rch.register.data.backup.GcmInputStream
import org.rch.register.data.backup.GcmOutputStream
import org.rch.register.data.db.*
import org.rch.register.data.photo.PhotoStore
import org.rch.register.security.KeystoreCrypto
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

enum class WhatsAppExportMode { DELTA, FULL }

data class WhatsAppExportResult(
    val file: File,
    val contentUri: Uri,
    val areaName: String,
    val mode: WhatsAppExportMode,
    val womanCount: Int,
    val visitCount: Int,
    val photoCount: Int,
    val fileSizeBytes: Long,
)

data class WhatsAppSyncPreview(
    val areaUuid: String,
    val areaName: String,
    val senderName: String,
    val mode: WhatsAppExportMode,
    val createdAtEpochMs: Long,
    val keyId: String,
    val womanCount: Int,
    val visitCount: Int,
    val photoCount: Int,
)

sealed interface WhatsAppInspectResult {
    data class Ready(val preview: WhatsAppSyncPreview) : WhatsAppInspectResult
    data class PassphraseRequired(val fileKeyId: String, val localKeyId: String) : WhatsAppInspectResult
    data class Invalid(val message: String) : WhatsAppInspectResult
}

data class WhatsAppImportResult(
    val areaName: String,
    val added: Int,
    val updated: Int,
    val skipped: Int,
    val photosSaved: Int,
)

private class WaNonClosingOutputStream(private val target: OutputStream) : OutputStream() {
    override fun write(b: Int) = target.write(b)
    override fun write(b: ByteArray, off: Int, len: Int) = target.write(b, off, len)
    override fun flush() = target.flush()
    override fun close() = target.flush()
}

private class WaNonClosingInputStream(private val source: InputStream) : InputStream() {
    override fun read(): Int = source.read()
    override fun read(b: ByteArray, off: Int, len: Int): Int = source.read(b, off, len)
    override fun close() = Unit
}

/**
 * Zero-server WhatsApp / Nearby Share encrypted .rchsync export and transactional merge engine.
 * Active only when SyncMode.WHATSAPP_SYNC is selected; makes zero network calls.
 */
class WhatsAppSyncManager(
    context: Context,
    private val session: SyncSessionStore,
    private val dbProvider: () -> AppDatabase,
    private val crypto: KeystoreCrypto,
    private val photos: PhotoStore,
    private val notificationFeed: NotificationFeedStore? = null,
) {
    private val app = context.applicationContext
    private val exportDir = File(app.cacheDir, EXPORT_DIR_NAME)

    /** Deletes temporary exported .rchsync files and staging folders from cacheDir. */
    fun cleanupExportCache() {
        runCatching {
            if (exportDir.exists()) exportDir.deleteRecursively()
            File(app.cacheDir, IMPORT_TMP_DIR_NAME).takeIf { it.exists() }?.deleteRecursively()
        }
    }

    /**
     * Exports a single Area (or all areas when [area] is null) into an AES-256-GCM encrypted
     * .rchsync file inside cacheDir/sync_exports/ and returns a FileProvider URI ready to share.
     */
    suspend fun exportToCache(
        area: AreaEntity?,
        mode: WhatsAppExportMode,
        includePhotos: Boolean,
    ): Result<WhatsAppExportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val st = session.state.value
            require(st.isWhatsAppMode) { "WhatsApp sync is disabled in the current mode." }
            val masterKey = session.getWhatsAppMasterKey()
                ?: throw IllegalStateException("Set your transfer passphrase before sending.")

            val fileSalt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val fileKey = WhatsAppSyncCrypto.deriveFileKey(masterKey, fileSalt)
            val keyId = WhatsAppSyncCrypto.keyFingerprint(masterKey)
            try {
                val db = dbProvider()
                val dao = db.syncDao()
                val scopeKey = area?.recordUuid ?: SCOPE_ALL
                val lastExport = if (mode == WhatsAppExportMode.DELTA) {
                    session.getWhatsAppLastExportFor(scopeKey)
                } else 0L
                val effectiveMode = if (mode == WhatsAppExportMode.DELTA && lastExport > 0L) {
                    WhatsAppExportMode.DELTA
                } else {
                    WhatsAppExportMode.FULL
                }

                lateinit var allAreas: List<AreaEntity>
                lateinit var allWomen: List<PregnantWomanEntity>
                lateinit var allAnc: List<AncVisitEntity>
                lateinit var allDeliveries: List<DeliveryOutcomeEntity>
                lateinit var allNewborns: List<NewbornEntity>
                lateinit var allPnc: List<PncVisitEntity>
                lateinit var allHbnc: List<HbncVisitEntity>
                // Read all 7 tables inside one transaction for a consistent point-in-time snapshot.
                db.withTransaction {
                    allAreas = if (area != null) listOfNotNull(dao.findAreaById(area.id)) else dao.allAreas()
                    allWomen = if (area != null) dao.womenByArea(area.id) else dao.allWomen()
                    val pwIds = allWomen.map { it.id }
                    allAnc = pwIds.chunked(400).flatMap { dao.ancByPwIds(it) }
                    allDeliveries = pwIds.chunked(400).flatMap { dao.deliveriesByPwIds(it) }
                    val deliveryIds = allDeliveries.map { it.id }
                    allNewborns = deliveryIds.chunked(400).flatMap { dao.newbornsByDeliveryIds(it) }
                    val newbornIds = allNewborns.map { it.id }
                    allPnc = pwIds.chunked(400).flatMap { dao.pncByPwIds(it) }
                    allHbnc = newbornIds.chunked(400).flatMap { dao.hbncByNewbornIds(it) }
                }
                val areaById = allAreas.associateBy { it.id }
                val womanById = allWomen.associateBy { it.id }
                val deliveryById = allDeliveries.associateBy { it.id }
                val newbornById = allNewborns.associateBy { it.id }

                // Filter for delta mode while keeping parent closure so foreign keys always resolve on import.
                val since = if (effectiveMode == WhatsAppExportMode.DELTA) lastExport else -1L
                val outHbnc = if (since >= 0L) allHbnc.filter { it.updatedAt > since } else allHbnc
                val outPnc = if (since >= 0L) allPnc.filter { it.updatedAt > since } else allPnc
                val neededNewbornIds = outHbnc.mapTo(HashSet()) { it.newbornId }
                val outNewborns = if (since >= 0L) {
                    allNewborns.filter { it.updatedAt > since || it.id in neededNewbornIds }
                } else allNewborns
                val neededDeliveryIds = outNewborns.mapTo(HashSet()) { it.deliveryId }
                val outDeliveries = if (since >= 0L) {
                    allDeliveries.filter { it.updatedAt > since || it.id in neededDeliveryIds }
                } else allDeliveries
                val outAnc = if (since >= 0L) allAnc.filter { it.updatedAt > since } else allAnc

                val neededPwIds = HashSet<Long>().apply {
                    outAnc.forEach { add(it.pwId) }
                    outDeliveries.forEach { add(it.pwId) }
                    outPnc.forEach { add(it.pwId) }
                }
                val outWomen = if (since >= 0L) {
                    allWomen.filter { it.updatedAt > since || it.id in neededPwIds }
                } else allWomen
                val neededAreaIds = outWomen.mapTo(HashSet()) { it.areaId }
                val outAreas = if (since >= 0L) {
                    allAreas.filter { it.updatedAt > since || it.id in neededAreaIds }
                } else allAreas

                val totalRows = outAreas.size + outWomen.size + outAnc.size +
                    outDeliveries.size + outNewborns.size + outPnc.size + outHbnc.size
                if (effectiveMode == WhatsAppExportMode.DELTA && totalRows == 0) {
                    throw EmptyDeltaException()
                }

                val photoNames = if (includePhotos) {
                    LinkedHashSet<String>().apply {
                        outWomen.forEach { w ->
                            w.profilePhotoPath?.takeIf { photos.isValidName(it) && photos.exists(it) }?.let(::add)
                            w.aadhaarFrontPhotoPath?.takeIf { photos.isValidName(it) && photos.exists(it) }?.let(::add)
                            w.aadhaarBackPhotoPath?.takeIf { photos.isValidName(it) && photos.exists(it) }?.let(::add)
                        }
                        outAnc.forEach { v ->
                            v.usgEncryptedPhotoPath?.takeIf { photos.isValidName(it) && photos.exists(it) }?.let(::add)
                            v.reportPhotoList().filter { photos.isValidName(it) && photos.exists(it) }.forEach(::add)
                        }
                        outPnc.forEach { v ->
                            v.reportPhotoList().filter { photos.isValidName(it) && photos.exists(it) }.forEach(::add)
                        }
                        outHbnc.forEach { v ->
                            v.reportPhotoList().filter { photos.isValidName(it) && photos.exists(it) }.forEach(::add)
                        }
                    }.toList()
                } else emptyList()

                val areasArr = JSONArray().apply {
                    outAreas.forEach { put(SyncPayloadMapper.areaToRemote(it, WA_TEAM_TAG, WA_USER_TAG)) }
                }
                val womenArr = JSONArray().apply {
                    outWomen.forEach { w ->
                        val areaUuid = areaById[w.areaId]?.recordUuid ?: return@forEach
                        val plainAadhaar = w.aadhaarEncrypted?.let { enc ->
                            runCatching { crypto.decryptText(enc) }.getOrNull()
                        }
                        put(SyncPayloadMapper.womanToRemote(w, areaUuid, WA_TEAM_TAG, WA_USER_TAG, plainAadhaar))
                    }
                }
                val ancArr = JSONArray().apply {
                    outAnc.forEach { v ->
                        val w = womanById[v.pwId] ?: return@forEach
                        val areaUuid = areaById[w.areaId]?.recordUuid ?: return@forEach
                        put(SyncPayloadMapper.ancToRemote(v, areaUuid, w.recordUuid, WA_TEAM_TAG, WA_USER_TAG))
                    }
                }
                val deliveriesArr = JSONArray().apply {
                    outDeliveries.forEach { d ->
                        val w = womanById[d.pwId] ?: return@forEach
                        val areaUuid = areaById[w.areaId]?.recordUuid ?: return@forEach
                        put(SyncPayloadMapper.deliveryToRemote(d, areaUuid, w.recordUuid, WA_TEAM_TAG, WA_USER_TAG))
                    }
                }
                val newbornsArr = JSONArray().apply {
                    outNewborns.forEach { n ->
                        val d = deliveryById[n.deliveryId] ?: return@forEach
                        val w = womanById[d.pwId] ?: return@forEach
                        val areaUuid = areaById[w.areaId]?.recordUuid ?: return@forEach
                        put(SyncPayloadMapper.newbornToRemote(n, d.recordUuid, areaUuid, w.recordUuid, WA_TEAM_TAG, WA_USER_TAG))
                    }
                }
                val pncArr = JSONArray().apply {
                    outPnc.forEach { v ->
                        val w = womanById[v.pwId] ?: return@forEach
                        val areaUuid = areaById[w.areaId]?.recordUuid ?: return@forEach
                        put(SyncPayloadMapper.pncToRemote(v, areaUuid, w.recordUuid, WA_TEAM_TAG, WA_USER_TAG))
                    }
                }
                val hbncArr = JSONArray().apply {
                    outHbnc.forEach { v ->
                        val n = newbornById[v.newbornId] ?: return@forEach
                        val d = deliveryById[n.deliveryId] ?: return@forEach
                        val w = womanById[d.pwId] ?: return@forEach
                        val areaUuid = areaById[w.areaId]?.recordUuid ?: return@forEach
                        put(SyncPayloadMapper.hbncToRemote(v, n.recordUuid, areaUuid, w.recordUuid, WA_TEAM_TAG, WA_USER_TAG))
                    }
                }

                val nowMs = System.currentTimeMillis()
                val exportAreaName = area?.name ?: "All Areas"
                val senderLabel = session.actorDisplayName().ifBlank { st.waRole.name }
                val visitCount = ancArr.length() + deliveriesArr.length() + pncArr.length() + hbncArr.length()

                val metaJson = JSONObject()
                    .put("areaUuid", scopeKey)
                    .put("areaName", exportAreaName)
                    .put("senderName", senderLabel)
                    .put("senderRole", st.waRole.name)
                    .put("mode", effectiveMode.name)
                    .put("sinceEpochMs", if (effectiveMode == WhatsAppExportMode.DELTA) lastExport else 0L)
                    .put("includePhotos", includePhotos)
                    .put("womanCount", womenArr.length())
                    .put("visitCount", visitCount)
                    .put("photoCount", photoNames.size)
                    .put("createdAtEpochMs", nowMs)

                exportDir.mkdirs()
                exportDir.listFiles()?.forEach { it.delete() }
                val stamp = FILE_STAMP_FMT.format(Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault()))
                val slug = WhatsAppSyncCrypto.sanitizeAreaSlug(exportAreaName)
                val outFile = File(exportDir, "eMaatrini_${slug}_$stamp.rchsync")

                DataOutputStream(BufferedOutputStream(outFile.outputStream(), 16_384)).use { out ->
                    out.writeUTF(WhatsAppSyncCrypto.MAGIC)
                    out.writeByte(WhatsAppSyncCrypto.FORMAT_VERSION.toInt())
                    out.write(fileSalt)
                    out.writeUTF(keyId)
                    out.writeLong(nowMs)

                    GcmOutputStream(out, fileKey).use { gcmOut ->
                        ZipOutputStream(BufferedOutputStream(gcmOut, 16_384)).use { zip ->
                            writeUtfEntry(zip, ENTRY_META, metaJson.toString())
                            writeUtfEntry(zip, ENTRY_AREAS, areasArr.toString())
                            writeUtfEntry(zip, ENTRY_WOMEN, womenArr.toString())
                            writeUtfEntry(zip, ENTRY_ANC, ancArr.toString())
                            writeUtfEntry(zip, ENTRY_DELIVERIES, deliveriesArr.toString())
                            writeUtfEntry(zip, ENTRY_NEWBORNS, newbornsArr.toString())
                            writeUtfEntry(zip, ENTRY_PNC, pncArr.toString())
                            writeUtfEntry(zip, ENTRY_HBNC, hbncArr.toString())

                            for (photoName in photoNames) {
                                val plain = runCatching { photos.read(photoName) }.getOrNull() ?: continue
                                try {
                                    zip.putNextEntry(ZipEntry("$PHOTO_PREFIX$photoName"))
                                    zip.write(plain)
                                    zip.closeEntry()
                                } finally {
                                    plain.fill(0)
                                }
                            }
                        }
                    }
                }

                session.recordWhatsAppExport(scopeKey, nowMs)
                val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", outFile)
                WhatsAppExportResult(
                    file = outFile,
                    contentUri = uri,
                    areaName = exportAreaName,
                    mode = effectiveMode,
                    womanCount = womenArr.length(),
                    visitCount = visitCount,
                    photoCount = photoNames.size,
                    fileSizeBytes = outFile.length(),
                )
            } finally {
                masterKey.fill(0)
                fileKey.fill(0)
            }
        }
    }

    /**
     * Authenticates the entire .rchsync GCM stream (draining through AAD_LAST) without mutating
     * the database, returning a preview summary or prompting for a matching passphrase.
     */
    suspend fun inspectSyncFile(
        uri: Uri,
        overridePassphrase: CharArray? = null,
    ): WhatsAppInspectResult = withContext(Dispatchers.IO) {
        val st = session.state.value
        if (!st.isWhatsAppMode) {
            overridePassphrase?.fill('\u0000')
            return@withContext WhatsAppInspectResult.Invalid("WhatsApp sync is disabled in the current mode.")
        }

        val header = runCatching { readHeader(uri) }.getOrElse { err ->
            overridePassphrase?.fill('\u0000')
            return@withContext WhatsAppInspectResult.Invalid(err.message ?: "Not a valid .rchsync file.")
        }

        val masterKey = try {
            if (overridePassphrase != null) {
                WhatsAppSyncCrypto.deriveMasterKey(overridePassphrase)
            } else {
                session.getWhatsAppMasterKey()
            }
        } catch (t: Throwable) {
            return@withContext WhatsAppInspectResult.Invalid(t.message ?: "Invalid passphrase.")
        } finally {
            overridePassphrase?.fill('\u0000')
        }

        if (masterKey == null) {
            return@withContext WhatsAppInspectResult.PassphraseRequired(
                fileKeyId = header.keyId,
                localKeyId = "",
            )
        }

        val localKeyId = WhatsAppSyncCrypto.keyFingerprint(masterKey)
        if (!localKeyId.equals(header.keyId, ignoreCase = true)) {
            masterKey.fill(0)
            return@withContext WhatsAppInspectResult.PassphraseRequired(
                fileKeyId = header.keyId,
                localKeyId = localKeyId,
            )
        }

        val fileKey = WhatsAppSyncCrypto.deriveFileKey(masterKey, header.fileSalt)
        try {
            var meta: JSONObject? = null
            var countedPhotos = 0
            openDecryptedArchive(uri, fileKey) { zip ->
                val discardBuf = ByteArray(16_384)
                while (true) {
                    val entry = zip.nextEntry ?: break
                    when {
                        entry.name == ENTRY_META -> {
                            meta = JSONObject(readLimitedUtf(zip, MAX_META_BYTES))
                        }
                        entry.name.startsWith(PHOTO_PREFIX) -> {
                            countedPhotos++
                            drainStream(zip, discardBuf)
                        }
                        else -> drainStream(zip, discardBuf)
                    }
                    zip.closeEntry()
                }
            }
            val m = meta ?: return@withContext WhatsAppInspectResult.Invalid("Missing metadata inside .rchsync file.")
            val parsedMode = runCatching {
                WhatsAppExportMode.valueOf(m.optString("mode", WhatsAppExportMode.FULL.name))
            }.getOrDefault(WhatsAppExportMode.FULL)

            WhatsAppInspectResult.Ready(
                WhatsAppSyncPreview(
                    areaUuid = m.optString("areaUuid", SCOPE_ALL),
                    areaName = m.optString("areaName", "Area"),
                    senderName = m.optString("senderName", ""),
                    mode = parsedMode,
                    createdAtEpochMs = m.optLong("createdAtEpochMs", header.createdAtEpochMs),
                    keyId = header.keyId,
                    womanCount = m.optInt("womanCount", 0),
                    visitCount = m.optInt("visitCount", 0),
                    photoCount = m.optInt("photoCount", countedPhotos),
                ),
            )
        } catch (t: Throwable) {
            WhatsAppInspectResult.Invalid(
                t.message?.takeIf { it.isNotBlank() } ?: "Could not decrypt file. Check passphrase or file integrity.",
            )
        } finally {
            masterKey.fill(0)
            fileKey.fill(0)
        }
    }

    /**
     * Decrypts, verifies full GCM integrity (staging photos already encrypted with KeystoreCrypto),
     * then atomically merges all 7 tables parent-first by UUID inside a single Room transaction.
     */
    suspend fun importSyncFile(
        uri: Uri,
        overridePassphrase: CharArray? = null,
    ): Result<WhatsAppImportResult> = withContext(Dispatchers.IO) {
        val st = session.state.value
        if (!st.isWhatsAppMode) {
            overridePassphrase?.fill('\u0000')
            return@withContext Result.failure(IllegalStateException("WhatsApp sync is disabled in the current mode."))
        }

        val tempDir = File(app.cacheDir, "$IMPORT_TMP_DIR_NAME/${UUID.randomUUID()}")
        var masterKey: ByteArray? = null
        var fileKey: ByteArray? = null
        try {
            val header = readHeader(uri)
            masterKey = if (overridePassphrase != null) {
                WhatsAppSyncCrypto.deriveMasterKey(overridePassphrase)
            } else {
                session.getWhatsAppMasterKey()
            } ?: throw IllegalStateException("Transfer passphrase is required.")

            val localKeyId = WhatsAppSyncCrypto.keyFingerprint(masterKey)
            if (!localKeyId.equals(header.keyId, ignoreCase = true)) {
                throw IllegalStateException("Passphrase mismatch (file Key ID: ${header.keyId}).")
            }

            fileKey = WhatsAppSyncCrypto.deriveFileKey(masterKey, header.fileSalt)
            tempDir.mkdirs()

            var areaName = "Area"
            var senderName = ""
            var areasArr = JSONArray()
            var womenArr = JSONArray()
            var ancArr = JSONArray()
            var deliveriesArr = JSONArray()
            var newbornsArr = JSONArray()
            var pncArr = JSONArray()
            var hbncArr = JSONArray()
            val stagedPhotos = HashSet<String>()

            // Pass 1: authenticate ENTIRE GCM archive through AAD_LAST before mutating Room or PhotoStore.
            openDecryptedArchive(uri, fileKey) { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    when {
                        entry.name == ENTRY_META -> {
                            val m = JSONObject(readLimitedUtf(zip, MAX_META_BYTES))
                            areaName = m.optString("areaName", "Area").ifBlank { "Area" }
                            senderName = m.optString("senderName", "").trim()
                        }
                        entry.name == ENTRY_AREAS -> areasArr = JSONArray(readLimitedUtf(zip, MAX_TABLE_BYTES))
                        entry.name == ENTRY_WOMEN -> womenArr = JSONArray(readLimitedUtf(zip, MAX_TABLE_BYTES))
                        entry.name == ENTRY_ANC -> ancArr = JSONArray(readLimitedUtf(zip, MAX_TABLE_BYTES))
                        entry.name == ENTRY_DELIVERIES -> deliveriesArr = JSONArray(readLimitedUtf(zip, MAX_TABLE_BYTES))
                        entry.name == ENTRY_NEWBORNS -> newbornsArr = JSONArray(readLimitedUtf(zip, MAX_TABLE_BYTES))
                        entry.name == ENTRY_PNC -> pncArr = JSONArray(readLimitedUtf(zip, MAX_TABLE_BYTES))
                        entry.name == ENTRY_HBNC -> hbncArr = JSONArray(readLimitedUtf(zip, MAX_TABLE_BYTES))
                        entry.name.startsWith(PHOTO_PREFIX) -> {
                            val name = entry.name.removePrefix(PHOTO_PREFIX)
                            if (photos.isValidName(name)) {
                                val plain = readLimitedBytes(zip, MAX_PHOTO_BYTES)
                                try {
                                    if (plain.isNotEmpty()) {
                                        val reEncrypted = crypto.encrypt(plain)
                                        File(tempDir, name).writeBytes(reEncrypted)
                                        stagedPhotos.add(name)
                                    }
                                } finally {
                                    plain.fill(0)
                                }
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }

            // Pass 2: atomic parent-first UUID-remapped merge into encrypted Room DB.
            val db = dbProvider()
            val dao = db.syncDao()
            var added = 0
            var updated = 0
            var skipped = 0
            val wantedPhotos = HashSet<String>()

            class WaAreaBucket(val areaUuid: String) {
                var newWomen = 0
                val newNames = ArrayList<String>(4)
                var updatedWomen = 0
                var anc = 0
                var deliveries = 0
                var pnc = 0
                var hbnc = 0
                var actor = senderName
            }
            val areaBuckets = LinkedHashMap<String, WaAreaBucket>()
            fun waBucket(au: String): WaAreaBucket = areaBuckets.getOrPut(au) { WaAreaBucket(au) }

            val areaUuidToId = HashMap<String, Long?>()
            val womanUuidToId = HashMap<String, Long?>()
            val deliveryUuidToId = HashMap<String, Long?>()
            val newbornUuidToId = HashMap<String, Long?>()

            suspend fun resolveAreaId(uuid: String): Long? =
                if (areaUuidToId.containsKey(uuid)) areaUuidToId[uuid]
                else dao.findAreaByUuid(uuid)?.id.also { areaUuidToId[uuid] = it }

            suspend fun resolveWomanId(uuid: String): Long? =
                if (womanUuidToId.containsKey(uuid)) womanUuidToId[uuid]
                else dao.findWomanByUuid(uuid)?.id.also { womanUuidToId[uuid] = it }

            suspend fun resolveDeliveryId(uuid: String): Long? =
                if (deliveryUuidToId.containsKey(uuid)) deliveryUuidToId[uuid]
                else dao.findDeliveryByUuid(uuid)?.id.also { deliveryUuidToId[uuid] = it }

            suspend fun resolveNewbornId(uuid: String): Long? =
                if (newbornUuidToId.containsKey(uuid)) newbornUuidToId[uuid]
                else dao.findNewbornByUuid(uuid)?.id.also { newbornUuidToId[uuid] = it }

            db.withTransaction {
                // 1. Areas
                for (i in 0 until areasArr.length()) {
                    val row = areasArr.getJSONObject(i)
                    val uuid = row.getString("uuid")
                    val remoteTs = row.optLong("client_updated_at", 0L)
                    val existing = dao.findAreaByUuid(uuid)
                    if (existing == null) {
                        areaUuidToId[uuid] = dao.insertArea(SyncPayloadMapper.areaFromRemote(row, 0L))
                        added++
                    } else {
                        areaUuidToId[uuid] = existing.id
                        if (WhatsAppSyncCrypto.shouldAcceptIncoming(existing.updatedAt, remoteTs)) {
                            dao.updateArea(SyncPayloadMapper.areaFromRemote(row, existing.id))
                            updated++
                        } else {
                            skipped++
                        }
                    }
                }

                // 2. Pregnant Women
                for (i in 0 until womenArr.length()) {
                    val row = womenArr.getJSONObject(i)
                    val uuid = row.getString("uuid")
                    val areaUuid = row.optString("area_uuid")
                    val areaId = resolveAreaId(areaUuid) ?: continue
                    val remoteTs = row.optLong("client_updated_at", 0L)
                    val existing = dao.findWomanByUuid(uuid)
                    val payload = row.optJSONObject("payload") ?: JSONObject()

                    val incomingPhotos = listOfNotNull(
                        payload.optString("profilePhotoPath").takeIf { it.isNotBlank() && !payload.isNull("profilePhotoPath") },
                        payload.optString("aadhaarFrontPhotoPath").takeIf { it.isNotBlank() && !payload.isNull("aadhaarFrontPhotoPath") },
                        payload.optString("aadhaarBackPhotoPath").takeIf { it.isNotBlank() && !payload.isNull("aadhaarBackPhotoPath") },
                    )

                    if (existing == null || WhatsAppSyncCrypto.shouldAcceptIncoming(existing.updatedAt, remoteTs)) {
                        val aadhaarRaw = if (payload.isNull("aadhaarE2ee")) null
                        else payload.optString("aadhaarE2ee").takeIf { it.isNotBlank() }
                        val localAadhaar = when {
                            aadhaarRaw == null -> null
                            TeamE2eeCrypto.isEncryptedString(aadhaarRaw) -> existing?.aadhaarEncrypted
                            else -> crypto.encryptText(aadhaarRaw)
                        }
                        val entity = SyncPayloadMapper.womanFromRemote(row, existing?.id ?: 0L, areaId, localAadhaar)
                        if (existing == null) {
                            womanUuidToId[uuid] = dao.insertWoman(entity)
                            added++
                            if (!entity.isDeleted) {
                                val b = waBucket(areaUuid)
                                b.newWomen++
                                if (b.newNames.size < 4 && entity.name.isNotBlank()) b.newNames.add(entity.name)
                                entity.updatedByName.takeIf { it.isNotBlank() }?.let { b.actor = it }
                            }
                        } else {
                            dao.updateWoman(entity)
                            womanUuidToId[uuid] = existing.id
                            updated++
                            if (!entity.isDeleted) {
                                val b = waBucket(areaUuid)
                                b.updatedWomen++
                                entity.updatedByName.takeIf { it.isNotBlank() }?.let { b.actor = it }
                            }
                        }
                        incomingPhotos.forEach { wantedPhotos.add(it) }
                    } else {
                        womanUuidToId[uuid] = existing.id
                        incomingPhotos.filter { !photos.exists(it) }.forEach { wantedPhotos.add(it) }
                        skipped++
                    }
                }

                // 3. ANC Visits
                for (i in 0 until ancArr.length()) {
                    val row = ancArr.getJSONObject(i)
                    val uuid = row.getString("uuid")
                    val pwId = resolveWomanId(row.optString("pw_uuid")) ?: continue
                    val remoteTs = row.optLong("client_updated_at", 0L)
                    val payload = row.optJSONObject("payload") ?: JSONObject()
                    val usgPhoto = if (payload.isNull("usgEncryptedPhotoPath")) null
                    else payload.optString("usgEncryptedPhotoPath").takeIf { it.isNotBlank() }
                    val visitPhotos = listOfNotNull(usgPhoto) + VisitPhotoPaths.parse(payload.optString("reportPhotoPaths", ""))

                    val existing = dao.findAncByUuid(uuid)
                    if (existing != null) {
                        if (WhatsAppSyncCrypto.shouldAcceptIncoming(existing.updatedAt, remoteTs)) {
                            dao.updateAnc(SyncPayloadMapper.ancFromRemote(row, existing.id, pwId))
                            visitPhotos.forEach { wantedPhotos.add(it) }
                            updated++
                            if (!row.optBoolean("is_deleted", false)) {
                                waBucket(row.optString("area_uuid")).anc++
                            }
                        } else {
                            visitPhotos.filter { !photos.exists(it) }.forEach { wantedPhotos.add(it) }
                            skipped++
                        }
                    } else {
                        var visitNum = payload.optInt("visitNumber", 1)
                        if (dao.findAncByNaturalKey(pwId, visitNum) != null) {
                            var candidate = visitNum + 1
                            while (dao.findAncByNaturalKey(pwId, candidate) != null) candidate++
                            visitNum = candidate
                        }
                        dao.insertAnc(SyncPayloadMapper.ancFromRemote(row, 0L, pwId, visitNumberOverride = visitNum))
                        visitPhotos.forEach { wantedPhotos.add(it) }
                        added++
                        if (!row.optBoolean("is_deleted", false)) {
                            waBucket(row.optString("area_uuid")).anc++
                        }
                    }
                }

                // 4. Delivery Outcomes
                for (i in 0 until deliveriesArr.length()) {
                    val row = deliveriesArr.getJSONObject(i)
                    val uuid = row.getString("uuid")
                    val pwId = resolveWomanId(row.optString("pw_uuid")) ?: continue
                    val remoteTs = row.optLong("client_updated_at", 0L)
                    val existing = dao.findDeliveryByUuid(uuid) ?: dao.findDeliveryByPwId(pwId)
                    if (existing == null) {
                        deliveryUuidToId[uuid] = dao.insertDelivery(SyncPayloadMapper.deliveryFromRemote(row, 0L, pwId))
                        added++
                        if (!row.optBoolean("is_deleted", false)) {
                            waBucket(row.optString("area_uuid")).deliveries++
                        }
                    } else {
                        deliveryUuidToId[uuid] = existing.id
                        if (WhatsAppSyncCrypto.shouldAcceptIncoming(existing.updatedAt, remoteTs)) {
                            dao.updateDelivery(SyncPayloadMapper.deliveryFromRemote(row, existing.id, pwId))
                            updated++
                            if (!row.optBoolean("is_deleted", false)) {
                                waBucket(row.optString("area_uuid")).deliveries++
                            }
                        } else {
                            skipped++
                        }
                    }
                }

                // 5. Newborns
                for (i in 0 until newbornsArr.length()) {
                    val row = newbornsArr.getJSONObject(i)
                    val uuid = row.getString("uuid")
                    val payload = row.optJSONObject("payload") ?: JSONObject()
                    val deliveryId = resolveDeliveryId(payload.optString("deliveryUuid"))
                        ?: resolveWomanId(row.optString("pw_uuid"))?.let { dao.findDeliveryByPwId(it)?.id }
                        ?: continue
                    val babyIndex = payload.optInt("babyIndex", 1)
                    val remoteTs = row.optLong("client_updated_at", 0L)
                    val existing = dao.findNewbornByUuid(uuid) ?: dao.findNewbornByNaturalKey(deliveryId, babyIndex)
                    if (existing == null) {
                        newbornUuidToId[uuid] = dao.insertNewborn(SyncPayloadMapper.newbornFromRemote(row, 0L, deliveryId))
                        added++
                    } else {
                        newbornUuidToId[uuid] = existing.id
                        if (WhatsAppSyncCrypto.shouldAcceptIncoming(existing.updatedAt, remoteTs)) {
                            dao.updateNewborn(SyncPayloadMapper.newbornFromRemote(row, existing.id, deliveryId))
                            updated++
                        } else {
                            skipped++
                        }
                    }
                }

                // 6. PNC Visits
                for (i in 0 until pncArr.length()) {
                    val row = pncArr.getJSONObject(i)
                    val uuid = row.getString("uuid")
                    val pwId = resolveWomanId(row.optString("pw_uuid")) ?: continue
                    val payload = row.optJSONObject("payload") ?: JSONObject()
                    val dayNum = payload.optInt("dayNumber", 1)
                    val remoteTs = row.optLong("client_updated_at", 0L)
                    val pncPhotos = VisitPhotoPaths.parse(payload.optString("reportPhotoPaths", ""))
                    val existing = dao.findPncByUuid(uuid) ?: dao.findPncByNaturalKey(pwId, dayNum)
                    val pncCompleted = payload.optString("status", "").let { it.equals("DONE", ignoreCase = true) || it.equals("COMPLETED", ignoreCase = true) }
                    if (existing == null) {
                        dao.insertPnc(SyncPayloadMapper.pncFromRemote(row, 0L, pwId))
                        pncPhotos.forEach { wantedPhotos.add(it) }
                        added++
                        if (pncCompleted && !row.optBoolean("is_deleted", false)) waBucket(row.optString("area_uuid")).pnc++
                    } else if (WhatsAppSyncCrypto.shouldAcceptIncoming(existing.updatedAt, remoteTs)) {
                        dao.updatePnc(SyncPayloadMapper.pncFromRemote(row, existing.id, pwId))
                        pncPhotos.forEach { wantedPhotos.add(it) }
                        updated++
                        if (pncCompleted && !row.optBoolean("is_deleted", false)) waBucket(row.optString("area_uuid")).pnc++
                    } else {
                        pncPhotos.filter { !photos.exists(it) }.forEach { wantedPhotos.add(it) }
                        skipped++
                    }
                }

                // 7. HBNC Visits
                for (i in 0 until hbncArr.length()) {
                    val row = hbncArr.getJSONObject(i)
                    val uuid = row.getString("uuid")
                    val payload = row.optJSONObject("payload") ?: JSONObject()
                    val newbornId = resolveNewbornId(payload.optString("newbornUuid")) ?: continue
                    val dayNum = payload.optInt("dayNumber", 1)
                    val remoteTs = row.optLong("client_updated_at", 0L)
                    val hbncPhotos = VisitPhotoPaths.parse(payload.optString("reportPhotoPaths", ""))
                    val existing = dao.findHbncByUuid(uuid) ?: dao.findHbncByNaturalKey(newbornId, dayNum)
                    val hbncCompleted = payload.optString("status", "").let { it.equals("DONE", ignoreCase = true) || it.equals("COMPLETED", ignoreCase = true) }
                    if (existing == null) {
                        dao.insertHbnc(SyncPayloadMapper.hbncFromRemote(row, 0L, newbornId))
                        hbncPhotos.forEach { wantedPhotos.add(it) }
                        added++
                        if (hbncCompleted && !row.optBoolean("is_deleted", false)) waBucket(row.optString("area_uuid")).hbnc++
                    } else if (WhatsAppSyncCrypto.shouldAcceptIncoming(existing.updatedAt, remoteTs)) {
                        dao.updateHbnc(SyncPayloadMapper.hbncFromRemote(row, existing.id, newbornId))
                        hbncPhotos.forEach { wantedPhotos.add(it) }
                        updated++
                        if (hbncCompleted && !row.optBoolean("is_deleted", false)) waBucket(row.optString("area_uuid")).hbnc++
                    } else {
                        hbncPhotos.filter { !photos.exists(it) }.forEach { wantedPhotos.add(it) }
                        skipped++
                    }
                }
            }

            // Drop parsed table JSON arrays before moving photos so GC can reclaim heap promptly.
            areasArr = JSONArray()
            womenArr = JSONArray()
            ancArr = JSONArray()
            deliveriesArr = JSONArray()
            newbornsArr = JSONArray()
            pncArr = JSONArray()
            hbncArr = JSONArray()

            // Pass 3: move verified pre-encrypted photos into PhotoStore with zero-copy atomic rename.
            var photosSaved = 0
            for (name in stagedPhotos) {
                if (name in wantedPhotos) {
                    val staged = File(tempDir, name)
                    if (photos.movePreEncryptedFrom(name, staged)) {
                        photosSaved++
                    }
                }
            }

            if (notificationFeed != null && areaBuckets.isNotEmpty()) {
                val nowMs = System.currentTimeMillis()
                val events = areaBuckets.values.mapIndexedNotNull { idx, b ->
                    val resolvedName = dao.findAreaByUuid(b.areaUuid)?.name?.takeIf { it.isNotBlank() } ?: areaName
                    SyncActivityEvent(
                        id = "wa_${nowMs}_$idx",
                        timestampMs = nowMs,
                        source = NotificationFeedStore.SOURCE_WHATSAPP,
                        areaUuid = b.areaUuid,
                        areaName = resolvedName,
                        actorName = b.actor,
                        newWomenCount = b.newWomen,
                        newWomenNames = b.newNames.toList(),
                        updatedWomenCount = b.updatedWomen,
                        ancCount = b.anc,
                        deliveryCount = b.deliveries,
                        pncCount = b.pnc,
                        hbncCount = b.hbnc,
                    ).takeIf { it.hasChanges }
                }
                notificationFeed.recordSyncEvents(events)
            }
            session.recordWhatsAppImport()
            Result.success(
                WhatsAppImportResult(
                    areaName = areaName,
                    added = added,
                    updated = updated,
                    skipped = skipped,
                    photosSaved = photosSaved,
                ),
            )
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            overridePassphrase?.fill('\u0000')
            masterKey?.fill(0)
            fileKey?.fill(0)
            runCatching { tempDir.deleteRecursively() }
        }
    }

    // ---------- Internal Binary & Stream Helpers ----------
    private data class SyncFileHeader(
        val fileSalt: ByteArray,
        val keyId: String,
        val createdAtEpochMs: Long,
    )

    private fun readHeader(uri: Uri): SyncFileHeader {
        val raw = app.contentResolver.openInputStream(uri)
            ?: throw IOException("Cannot open selected file.")
        DataInputStream(BufferedInputStream(raw, 4_096)).use { input ->
            val magic = input.readUTF()
            if (magic != WhatsAppSyncCrypto.MAGIC) {
                throw IOException("Not an e-Maatrini .rchsync update file.")
            }
            val version = input.readByte()
            if (version != WhatsAppSyncCrypto.FORMAT_VERSION) {
                throw IOException("Unsupported .rchsync version ($version). Update the app.")
            }
            val salt = ByteArray(16).also { input.readFully(it) }
            val keyId = input.readUTF()
            val createdAt = input.readLong()
            return SyncFileHeader(salt, keyId, createdAt)
        }
    }

    private fun openDecryptedArchive(uri: Uri, fileKey: ByteArray, block: (ZipInputStream) -> Unit) {
        val raw = app.contentResolver.openInputStream(uri)
            ?: throw IOException("Cannot open selected file.")
        DataInputStream(BufferedInputStream(raw, 16_384)).use { input ->
            val magic = input.readUTF()
            if (magic != WhatsAppSyncCrypto.MAGIC) throw IOException("Invalid .rchsync header.")
            val version = input.readByte()
            if (version != WhatsAppSyncCrypto.FORMAT_VERSION) throw IOException("Unsupported .rchsync version.")
            val salt = ByteArray(16).also { input.readFully(it) }
            input.readUTF()
            input.readLong()
            salt.fill(0)

            GcmInputStream(input, fileKey).use { gcmIn ->
                ZipInputStream(BufferedInputStream(WaNonClosingInputStream(gcmIn), 16_384)).use { zip ->
                    block(zip)
                }
                val tail = ByteArray(4_096)
                while (gcmIn.read(tail) != -1) Unit
            }
        }
    }

    private fun writeUtfEntry(zip: ZipOutputStream, entryName: String, content: String) {
        zip.putNextEntry(ZipEntry(entryName))
        val out = WaNonClosingOutputStream(zip)
        out.write(content.toByteArray(Charsets.UTF_8))
        out.flush()
        zip.closeEntry()
    }

    private fun readLimitedBytes(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16_384)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) throw IOException("Sync file entry exceeds safe size limit.")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun readLimitedUtf(input: InputStream, maxBytes: Int): String =
        String(readLimitedBytes(input, maxBytes), Charsets.UTF_8)

    private fun drainStream(input: InputStream, buf: ByteArray) {
        while (input.read(buf) > 0) Unit
    }

    class EmptyDeltaException : IllegalStateException("No new changes since the last send.")

    companion object {
        const val EXPORT_DIR_NAME = "sync_exports"
        private const val IMPORT_TMP_DIR_NAME = "sync_import_tmp"
        const val SCOPE_ALL = "ALL"
        private const val WA_TEAM_TAG = "wa"
        private const val WA_USER_TAG = "wa"

        private const val ENTRY_META = "meta.json"
        private const val ENTRY_AREAS = "table/areas"
        private const val ENTRY_WOMEN = "table/pregnant_women"
        private const val ENTRY_ANC = "table/anc_visits"
        private const val ENTRY_DELIVERIES = "table/delivery_outcomes"
        private const val ENTRY_NEWBORNS = "table/newborns"
        private const val ENTRY_PNC = "table/pnc_visits"
        private const val ENTRY_HBNC = "table/hbnc_visits"
        private const val PHOTO_PREFIX = "photo/"

        private const val MAX_META_BYTES = 128 * 1024
        private const val MAX_TABLE_BYTES = 20 * 1024 * 1024
        private const val MAX_PHOTO_BYTES = 6 * 1024 * 1024

        private val FILE_STAMP_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm", Locale.US)

        fun formatFileSize(bytes: Long): String = when {
            bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
            bytes >= 1_024L -> String.format(Locale.US, "%.0f KB", bytes / 1_024.0)
            else -> "$bytes B"
        }
    }
}
