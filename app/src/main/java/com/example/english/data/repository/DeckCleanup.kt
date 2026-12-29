package com.example.english.data.repository

import android.content.Context
import androidx.work.WorkManager
import com.example.english.ai.LocalJobs
import com.example.english.data.database.dao.DeckDao
import com.example.english.data.database.entity.DeckEntity
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Write the cleanup intent before deleting rows; on restart only finish committed deletions. */
class DeckCleanup(
    private val app: Context,
    private val dao: DeckDao,
    private val pending: android.content.SharedPreferences = app.getSharedPreferences("pending_deck_cleanup", 0),
    private val drafts: android.content.SharedPreferences = app.getSharedPreferences("nya_text_pipeline", 0)
) {
    private val mutex = Mutex()

    suspend fun delete(deck: DeckEntity) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val key = deck.id.toString()
            val draft = drafts.getString("draft_$key", null)
            val ids = dao.questionKeys(deck.id).map { it.substringBeforeLast("-q") }.toMutableSet()
            if (draft != null) runCatching { JSONObject(draft).optString("job_id") }.getOrNull()?.let(ids::add)
            File(app.noBackupFilesDir, "generation-jobs").listFiles().orEmpty()
                .filter { it.extension == "json" }.forEach { f ->
                    val job = runCatching { LocalJobs.read(app, f.nameWithoutExtension) }.getOrNull()
                    if (job?.optLong("deck_id") == deck.id) ids += f.nameWithoutExtension
                }
            val valid = ids.filter { it.matches(Regex("[a-zA-Z0-9-]{1,80}")) }.toSet()
            check(pending.edit().putStringSet(key, valid).commit())
            dao.purge(deck)
            finish(key, valid)
        }
    }

    suspend fun resume() = withContext(Dispatchers.IO) {
        mutex.withLock {
            for (key in pending.all.keys) {
                val id = key.toLongOrNull() ?: continue
                if (dao.getDeckById(id) == null) finish(key, pending.getStringSet(key, null).orEmpty())
                else check(pending.edit().remove(key).commit())
            }
        }
    }

    private fun finish(key: String, ids: Set<String>) {
        check(drafts.edit().remove("draft_$key").commit())
        for (id in ids) {
            val job = runCatching { LocalJobs.read(app, id) }.getOrNull()
            // Ignore stale external references to another deck's task, including resumed deletions.
            if (job != null && job.has("deck_id") && job.optLong("deck_id").toString() != key) continue
            WorkManager.getInstance(app).cancelUniqueWork("nya-text-$id")
            LocalJobs.remove(app, id)
        }
        check(pending.edit().remove(key).commit())
    }
}
