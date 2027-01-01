package org.rch.register.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import org.rch.register.RchApplication

/**
 * One-shot, battery-safe WorkManager worker:
 * - Exits immediately with zero network wakeup when already synced (0 pending local rows).
 * - Runs at most 2 attempts (never loops endlessly in background — next app open retries cleanly).
 * - Immediately trims photo caches and evicts idle OkHttp sockets when finished so Android
 *   returns the process to inactive/frozen state with minimal RAM.
 */
class SyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? RchApplication ?: return Result.success()
        val syncManager = app.container.syncManager
        val state = syncManager.session.state.value
        if (!syncManager.config.isConfigured || !state.isSupabaseActive) {
            return Result.success()
        }
        return try {
            val res = syncManager.syncInBackgroundIfPending()
            when {
                res == null || res.ok || res.isAuthError -> Result.success()
                runAttemptCount < MAX_BACKGROUND_ATTEMPTS -> Result.retry()
                else -> Result.failure()
            }
        } finally {
            app.container.releaseBackgroundResources()
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "maatrini_team_sync"
        private const val MAX_BACKGROUND_ATTEMPTS = 2
    }
}
