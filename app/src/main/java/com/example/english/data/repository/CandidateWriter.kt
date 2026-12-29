package com.example.english.data.repository

import androidx.room.withTransaction
import com.example.english.data.database.AppDatabase
import com.example.english.data.database.entity.toEntity
import com.example.english.data.parser.CandidateValidation
import org.json.JSONObject
import java.time.Instant

data class ConfirmedCandidate(val payload: String, val edited: Boolean)

class CandidateWriter(private val database: AppDatabase) {
    suspend fun insert(deckId: Long, confirmed: List<ConfirmedCandidate>): Int =
        insertBatch(deckId, confirmed).size

    suspend fun insertBatch(deckId: Long, confirmed: List<ConfirmedCandidate>): List<Long> {
        val rows = confirmed.map { item ->
            val candidate = JSONObject(item.payload)
            require(!candidate.optBoolean("manual_revision") || item.edited) { "人工修订尚未确认" }
            val q = CandidateValidation.toQuestion(candidate, deckId)
            val audit = JSONObject()
                .put("method", "user_confirmation")
                .put("confirmed_at", Instant.now().toString())
                .put("edited", item.edited)
                .put("source_candidate", candidate)
            q.toEntity().copy(
                origin = if (item.edited) "user_edited" else q.origin, auditJson = audit.toString()
            )
        }
        return database.withTransaction {
            val dao = database.questionDao()
            val inserted = mutableListOf<Long>()
            for (row in rows) {
                val id = requireNotNull(row.externalId)
                val duplicate = dao.findDuplicateQuestion(deckId, row.questionText)
                if (duplicate != null && duplicate.externalId != id) continue
                val previous = dao.getGeneratedRevisions(deckId, id)
                val current = previous.firstOrNull { it.status == "ready" }
                if (current != null && current.questionText == row.questionText &&
                    current.questionType == row.questionType && current.correctAnswer == row.correctAnswer &&
                    current.optionA == row.optionA && current.optionB == row.optionB &&
                    current.optionC == row.optionC && current.optionD == row.optionD &&
                    current.explanation == row.explanation && current.sourceJson == row.sourceJson) continue
                check(current == null || current.origin != "user_edited" || row.origin == "user_edited") {
                    "题目已被编辑，请在查看题库中修改"
                }
                val revision = (previous.maxOfOrNull { it.contentRevision } ?: 0) + 1
                dao.retirePrevious(deckId, id, revision)
                inserted += dao.insertQuestion(row.copy(contentRevision = revision))
            }
            database.deckDao().updateWordCount(deckId, dao.getQuestionCountByDeckId(deckId), System.currentTimeMillis())
            inserted
        }
    }
}
