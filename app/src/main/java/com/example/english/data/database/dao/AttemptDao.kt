package com.example.english.data.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.example.english.data.database.entity.AttemptEntity

@Dao
interface AttemptDao {
    @Insert suspend fun insert(attempt: AttemptEntity)
    @Query("SELECT COUNT(*) FROM question_attempts WHERE question_id=:id")
    suspend fun countForQuestion(id: Long): Int
    @Query("SELECT COUNT(*) FROM question_attempts") suspend fun countAll(): Int
}
