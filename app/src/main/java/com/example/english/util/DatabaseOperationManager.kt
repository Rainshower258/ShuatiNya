package com.example.english.util

import android.content.Context

object DatabaseOperationManager {
    enum class OperationType {
        RESTORING_BACKUP,
        MIGRATING_DATA
    }

    data class RestoreProgress(
        val tableDisplayName: String,
        val currentCount: Int,
        val totalCount: Int,
        val percentage: Int
    )

    suspend fun <T> executeCriticalOperation(
        context: Context,
        operationType: OperationType,
        description: String,
        operation: suspend (updateProgress: (String, Int) -> Unit, updateDetailedProgress: (RestoreProgress) -> Unit) -> T
    ): Result<T> {
        return try {
            val res = operation(
                { _, _ -> },
                { _ -> }
            )
            Result.success(res)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
