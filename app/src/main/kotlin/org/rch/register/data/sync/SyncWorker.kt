package org.rch.register.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import org.rch.register.RchApplication

/**
 * Battery-friendly one-shot background sync worker scheduled only when Supabase Sync mode
 * is active, unsynced local changes exist, and Android reports an active network connection.
 */
class SyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? RchApplication ?: return Result.failure()
        val syncManager = app.container.syncManager
        val state = syncManager.session.state.value
        if (!syncManager.config.isConfigured || !state.isSupabaseActive) {
            return Result.success()
        }
        val res = syncManager.syncNow()
        return when {
            res.ok -> Result.success()
            runAttemptCount < 4 -> Result.retry()
            else -> Result.failure()
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "janani_team_sync"
    }
}
