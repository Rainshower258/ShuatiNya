package com.example.english.data.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(
    tableName = "question_attempts",
    indices = [androidx.room.Index(
        value = ["question_id", "question_revision", "answered_at"],
        name = "idx_attempt_latest"
    )]
)
data class AttemptEntity(
    @PrimaryKey @ColumnInfo(name="attempt_id") val attemptId: String,
    @ColumnInfo(name="question_id") val questionId: Long,
    @ColumnInfo(name="question_revision") val questionRevision: Int,
    @ColumnInfo(name="question_snapshot") val questionSnapshot: String,
    @ColumnInfo(name="user_answer") val userAnswer: String,
    @ColumnInfo(name="is_correct") val isCorrect: Boolean,
    @ColumnInfo(name="answered_at") val answeredAt: Long,
    @ColumnInfo(name="session_id") val sessionId: String,
    @ColumnInfo(name="is_retry") val isRetry: Boolean,
    @ColumnInfo(name="answer_revealed") val answerRevealed: Boolean = false,
    @ColumnInfo(name="hint_used") val hintUsed: Boolean = false
)
