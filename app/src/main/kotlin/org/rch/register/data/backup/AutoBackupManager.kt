package org.rch.register.data.backup

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.AssetFileDescriptor
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.rch.register.MainActivity
import org.rch.register.R
import org.rch.register.security.KeystoreCrypto
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

const val AUTO_BACKUP_INTERVAL_MS: Long = 72L * 60L * 60L * 1000L
const val AUTO_BACKUP_MAX_COPIES: Int = 2

data class AutoBackupState(
    val enabled: Boolean = false,
    val folderUri: String? = null,
    val folderLabel: String = "",
    val hasPassword: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val lastBackupAt: Long = 0L,
    val lastBackupFile: String = "",
    val keptCopies: Int = 0,
    val lastError: Boolean = false,
) {
    val isConfigured: Boolean get() = !folderUri.isNullOrBlank() && hasPassword

    fun isDue(nowMs: Long = System.currentTimeMillis()): Boolean =
        enabled && isConfigured && (lastBackupAt == 0L || (nowMs - lastBackupAt) >= AUTO_BACKUP_INTERVAL_MS)

    fun remainingMs(nowMs: Long = System.currentTimeMillis()): Long {
        if (!enabled || !isConfigured || lastBackupAt == 0L) return 0L
        return (AUTO_BACKUP_INTERVAL_MS - (nowMs - lastBackupAt)).coerceAtLeast(0L)
    }

    fun elapsedMs(nowMs: Long = System.currentTimeMillis()): Long {
        if (lastBackupAt == 0L) return 0L
        return (nowMs - lastBackupAt).coerceAtLeast(0L)
    }
}

private data class BackupChild(
    val docId: String,
    val name: String,
    val lastModified: Long,
)

/**
 * Manages strictly offline, 72-hour automatic encrypted backups to a user-selected internal storage
 * folder (SAF tree URI), keeping the latest 2 rolling timestamped copies and posting privacy-safe
 * Android notification bar alerts with zero patient information.
 */
class AutoBackupManager(
    context: Context,
    private val backupManager: BackupManager,
    private val crypto: KeystoreCrypto,
) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val runMutex = Mutex()
    private val _state = MutableStateFlow(loadState())
    val state: StateFlow<AutoBackupState> = _state.asStateFlow()

    private fun loadState(): AutoBackupState = AutoBackupState(
        enabled = prefs.getBoolean(KEY_ENABLED, false),
        folderUri = prefs.getString(KEY_FOLDER_URI, null),
        folderLabel = prefs.getString(KEY_FOLDER_LABEL, "").orEmpty(),
        hasPassword = !prefs.getString(KEY_PASSWORD_ENC, null).isNullOrBlank(),
        notificationsEnabled = prefs.getBoolean(KEY_NOTIF_ENABLED, true),
        lastBackupAt = prefs.getLong(KEY_LAST_AT, 0L),
        lastBackupFile = prefs.getString(KEY_LAST_FILE, "").orEmpty(),
        keptCopies = prefs.getInt(KEY_KEPT_COPIES, 0),
        lastError = prefs.getBoolean(KEY_LAST_ERROR, false),
    )

    private fun refresh() {
        _state.value = loadState()
    }

    fun extractFolderLabel(treeUri: Uri): String {
        val raw = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
        val cleaned = raw.substringAfter(':', raw).trim('/')
        return cleaned.ifBlank { app.getString(R.string.auto_backup_folder_default) }
    }

    private fun persistTreePermission(treeUri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { app.contentResolver.takePersistableUriPermission(treeUri, flags) }
    }

    fun configure(folderUri: Uri, password: CharArray, notificationsEnabled: Boolean = true) {
        try {
            require(password.size >= 8) { "Password must have at least 8 characters" }
            persistTreePermission(folderUri)
            val encrypted = crypto.encryptText(String(password))
            prefs.edit()
                .putBoolean(KEY_ENABLED, true)
                .putString(KEY_FOLDER_URI, folderUri.toString())
                .putString(KEY_FOLDER_LABEL, extractFolderLabel(folderUri))
                .putString(KEY_PASSWORD_ENC, encrypted)
                .putBoolean(KEY_NOTIF_ENABLED, notificationsEnabled)
                .putBoolean(KEY_LAST_ERROR, false)
                .apply()
            refresh()
        } finally {
            password.fill('\u0000')
        }
    }

    fun updateFolder(folderUri: Uri) {
        persistTreePermission(folderUri)
        prefs.edit()
            .putString(KEY_FOLDER_URI, folderUri.toString())
            .putString(KEY_FOLDER_LABEL, extractFolderLabel(folderUri))
            .putBoolean(KEY_LAST_ERROR, false)
            .apply()
        refresh()
    }

    fun updatePassword(password: CharArray) {
        try {
            require(password.size >= 8) { "Password must have at least 8 characters" }
            val encrypted = crypto.encryptText(String(password))
            prefs.edit()
                .putString(KEY_PASSWORD_ENC, encrypted)
                .putBoolean(KEY_LAST_ERROR, false)
                .apply()
            refresh()
        } finally {
            password.fill('\u0000')
        }
    }

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
        if (!enabled) cancelNotification()
        refresh()
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIF_ENABLED, enabled).apply()
        refresh()
        if (!enabled) cancelNotification()
        else postStatusNotification()
    }

    fun hasNotificationPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else true

    /**
     * Writes a fresh timestamped encrypted backup first, verifies non-zero output, and only then
     * prunes older auto-backups so at most [AUTO_BACKUP_MAX_COPIES] rolling copies remain.
     */
    suspend fun runBackupNow(postAlertNotification: Boolean = true): Boolean = runMutex.withLock {
        withContext(Dispatchers.IO) {
            val current = loadState()
            val folderUriStr = current.folderUri
            val passwordEnc = prefs.getString(KEY_PASSWORD_ENC, null)
            if (folderUriStr.isNullOrBlank() || passwordEnc.isNullOrBlank()) {
                markError(postAlertNotification && current.notificationsEnabled)
                return@withContext false
            }

            var passwordChars: CharArray? = null
            var createdUri: Uri? = null
            try {
                val treeUri = Uri.parse(folderUriStr)
                val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
                val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
                val cr = app.contentResolver

                passwordChars = crypto.decryptText(passwordEnc).toCharArray()
                val existingBefore = listBackupChildren(treeUri, treeDocId)
                val existingNames = existingBefore.map { it.name }.toSet()

                val now = LocalDateTime.now()
                val baseName = FILE_PREFIX + now.format(FILE_TIME_FMT) + FILE_EXT
                val fileName = if (baseName in existingNames) {
                    FILE_PREFIX + now.format(FILE_TIME_SEC_FMT) + FILE_EXT
                } else {
                    baseName
                }

                createdUri = DocumentsContract.createDocument(cr, parentDocUri, MIME_BACKUP, fileName)
                    ?: DocumentsContract.createDocument(cr, parentDocUri, "application/octet-stream", fileName)
                val targetUri = checkNotNull(createdUri) { "Could not create backup file in folder" }

                backupManager.backup(targetUri, passwordChars)
                check(verifyNonEmpty(targetUri)) { "Backup file is empty" }

                val createdDocId = DocumentsContract.getDocumentId(targetUri)
                val actualName = queryDisplayName(targetUri) ?: fileName
                val keptCount = pruneRollingBackups(treeUri, treeDocId, keepDocId = createdDocId)

                val nowMs = System.currentTimeMillis()
                prefs.edit()
                    .putLong(KEY_LAST_AT, nowMs)
                    .putString(KEY_LAST_FILE, actualName)
                    .putInt(KEY_KEPT_COPIES, keptCount)
                    .putBoolean(KEY_LAST_ERROR, false)
                    .apply()
                refresh()

                if (postAlertNotification && loadState().notificationsEnabled) {
                    postUpdatedNotification(nowMs, keptCount)
                }
                true
            } catch (_: Exception) {
                createdUri?.let { uri ->
                    runCatching { DocumentsContract.deleteDocument(app.contentResolver, uri) }
                }
                markError(postAlertNotification && current.notificationsEnabled)
                false
            } finally {
                passwordChars?.fill('\u0000')
            }
        }
    }

    private fun markError(notify: Boolean) {
        prefs.edit().putBoolean(KEY_LAST_ERROR, true).apply()
        refresh()
        if (notify) postFailedNotification()
    }

    private fun verifyNonEmpty(uri: Uri): Boolean {
        val cr = app.contentResolver
        val afdSize = runCatching {
            cr.openAssetFileDescriptor(uri, "r")?.use { it.length }
        }.getOrNull()
        if (afdSize != null && afdSize != AssetFileDescriptor.UNKNOWN_LENGTH) {
            return afdSize > 0L
        }
        return runCatching {
            cr.openInputStream(uri)?.use { stream ->
                val probe = ByteArray(16)
                stream.read(probe) > 0
            } ?: false
        }.getOrDefault(false)
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        app.contentResolver.query(
            uri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        )?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun listBackupChildren(treeUri: Uri, treeDocId: String): List<BackupChild> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val result = mutableListOf<BackupChild>()
        runCatching {
            app.contentResolver.query(childrenUri, projection, null, null, null)?.use { c ->
                val idIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val modIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                while (c.moveToNext()) {
                    val docId = if (idIdx >= 0) c.getString(idIdx) else null
                    val name = if (nameIdx >= 0) c.getString(nameIdx) else null
                    val mime = if (mimeIdx >= 0) c.getString(mimeIdx) else null
                    val mod = if (modIdx >= 0 && !c.isNull(modIdx)) c.getLong(modIdx) else 0L
                    if (!docId.isNullOrBlank() && !name.isNullOrBlank() &&
                        mime != DocumentsContract.Document.MIME_TYPE_DIR &&
                        (name.startsWith(FILE_PREFIX) || name.startsWith(LEGACY_FILE_PREFIX))
                    ) {
                        result.add(BackupChild(docId, name, mod))
                    }
                }
            }
        }
        return result
    }

    private fun pruneRollingBackups(treeUri: Uri, treeDocId: String, keepDocId: String): Int {
        val all = listBackupChildren(treeUri, treeDocId)
        val others = all
            .filter { it.docId != keepDocId }
            .sortedWith(compareByDescending<BackupChild> { it.lastModified }.thenByDescending { it.name })
        val keepOthers = (AUTO_BACKUP_MAX_COPIES - 1).coerceAtLeast(0)
        val toDelete = others.drop(keepOthers)
        for (old in toDelete) {
            runCatching {
                val oldUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, old.docId)
                DocumentsContract.deleteDocument(app.contentResolver, oldUri)
            }
        }
        return (1 + minOf(others.size, keepOthers)).coerceIn(1, AUTO_BACKUP_MAX_COPIES)
    }

    private fun ensureChannels() {
        val manager = app.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ALERTS) == null) {
            val alerts = NotificationChannel(
                CHANNEL_ALERTS,
                app.getString(R.string.auto_backup_channel_alerts),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = app.getString(R.string.auto_backup_channel_alerts_desc)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
            }
            manager.createNotificationChannel(alerts)
        }
        if (manager.getNotificationChannel(CHANNEL_STATUS) == null) {
            val status = NotificationChannel(
                CHANNEL_STATUS,
                app.getString(R.string.auto_backup_channel_status),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = app.getString(R.string.auto_backup_channel_status_desc)
                setShowBadge(false)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
            }
            manager.createNotificationChannel(status)
        }
    }

    private fun launchIntent(): PendingIntent {
        val intent = Intent(app, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            app,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    @SuppressLint("MissingPermission")
    private fun notifySafe(channelId: String, title: String, body: String, priority: Int, onlyAlertOnce: Boolean) {
        if (!hasNotificationPermission()) return
        ensureChannels()
        val notification = NotificationCompat.Builder(app, channelId)
            .setSmallIcon(R.drawable.ic_emblem)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(priority)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setOnlyAlertOnce(onlyAlertOnce)
            .setAutoCancel(true)
            .setContentIntent(launchIntent())
            .build()
        runCatching {
            NotificationManagerCompat.from(app).notify(NOTIF_ID_STATUS, notification)
        }
    }

    /** Quiet status bar alert shown when opening the app within the 72-hour window. */
    fun postStatusNotification(nowMs: Long = System.currentTimeMillis()) {
        val s = loadState()
        if (!s.enabled || !s.isConfigured || !s.notificationsEnabled) return
        if (s.lastError) {
            postFailedNotification()
            return
        }
        if (s.lastBackupAt == 0L) return
        val whenStr = formatTimestamp(s.lastBackupAt)
        val nextStr = formatTimeRemaining(s.remainingMs(nowMs))
        val title = app.getString(R.string.auto_backup_notif_status_title)
        val body = app.getString(R.string.auto_backup_notif_status_body, whenStr, nextStr)
        notifySafe(CHANNEL_STATUS, title, body, NotificationCompat.PRIORITY_LOW, onlyAlertOnce = true)
    }

    private fun postUpdatedNotification(timestampMs: Long, keptCount: Int) {
        val whenStr = formatTimestamp(timestampMs)
        val title = app.getString(R.string.auto_backup_notif_updated_title)
        val body = app.getString(R.string.auto_backup_notif_updated_body, whenStr, keptCount)
        notifySafe(CHANNEL_ALERTS, title, body, NotificationCompat.PRIORITY_DEFAULT, onlyAlertOnce = false)
    }

    private fun postFailedNotification() {
        val title = app.getString(R.string.auto_backup_notif_failed_title)
        val body = app.getString(R.string.auto_backup_notif_failed_body)
        notifySafe(CHANNEL_ALERTS, title, body, NotificationCompat.PRIORITY_DEFAULT, onlyAlertOnce = false)
    }

    fun cancelNotification() {
        runCatching { NotificationManagerCompat.from(app).cancel(NOTIF_ID_STATUS) }
    }

    companion object {
        private const val PREFS_NAME = "auto_backup_prefs"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_FOLDER_URI = "folder_uri"
        private const val KEY_FOLDER_LABEL = "folder_label"
        private const val KEY_PASSWORD_ENC = "password_enc"
        private const val KEY_NOTIF_ENABLED = "notif_enabled"
        private const val KEY_LAST_AT = "last_backup_at"
        private const val KEY_LAST_FILE = "last_backup_file"
        private const val KEY_KEPT_COPIES = "kept_copies"
        private const val KEY_LAST_ERROR = "last_error"

        private const val FILE_PREFIX = "Maatrini_Backup_"
        private const val LEGACY_FILE_PREFIX = "Janani_Backup_"
        private const val FILE_EXT = ".rchbak"
        private const val MIME_BACKUP = "application/vnd.rch.backup"

        private const val CHANNEL_ALERTS = "auto_backup_alerts"
        private const val CHANNEL_STATUS = "auto_backup_status"
        private const val NOTIF_ID_STATUS = 4101

        private val FILE_TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm", Locale.US)
        private val FILE_TIME_SEC_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss", Locale.US)
        private val DISPLAY_TIME_FMT = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.getDefault())

        fun formatTimestamp(epochMs: Long): String {
            if (epochMs <= 0L) return ""
            return Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(DISPLAY_TIME_FMT)
        }

        fun formatTimeAgo(elapsedMs: Long): String {
            val totalMinutes = (elapsedMs / 60_000L).coerceAtLeast(0L)
            if (totalMinutes < 1L) return "just now"
            if (totalMinutes < 60L) return "${totalMinutes}m ago"
            val totalHours = totalMinutes / 60L
            if (totalHours < 24L) return "${totalHours}h ago"
            val days = totalHours / 24L
            val remHours = totalHours % 24L
            return if (remHours == 0L) "${days}d ago" else "${days}d ${remHours}h ago"
        }

        fun formatTimeRemaining(remainingMs: Long): String {
            if (remainingMs <= 0L) return "now"
            val totalMinutes = (remainingMs + 59_999L) / 60_000L
            if (totalMinutes < 60L) return "< 1h"
            val totalHours = (remainingMs + 3_599_999L) / 3_600_000L
            if (totalHours < 24L) return "${totalHours}h"
            val days = totalHours / 24L
            val remHours = totalHours % 24L
            return if (remHours == 0L) "${days}d" else "${days}d ${remHours}h"
        }
    }
}
