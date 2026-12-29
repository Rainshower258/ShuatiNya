package com.example.english

import com.example.english.data.preferences.SettingsPreferences
import com.example.english.data.repository.*
import com.example.english.data.service.QuestionPracticeService
import com.example.english.data.service.StudyService
import com.example.english.ui.screens.review.ReviewPracticeViewModelFactory
import com.example.english.ui.screens.review.ReviewViewModelFactory
import java.io.File

/** App-scoped storage. Each new practice screen owns a separate session. */
class AppServices(private val app: EnglishApp) {
    private val db get() = app.database
    val decks by lazy { DeckRepository(db.deckDao(), db.wordDao(), cleanup = app.deckCleanup) }
    val words by lazy { WordRepository(db.wordDao()) }
    val questions by lazy { QuestionRepository(db.questionDao()) }
    val settings by lazy { SettingsRepository(db.settingsDao(), SettingsPreferences(app)) }
    val candidates by lazy { CandidateWriter(db) }
    val backups by lazy { BackupRepository(db, File(app.getExternalFilesDir(null) ?: app.filesDir, "backups")) }

    fun study() = StudyService(db.wordDao(), db.studySessionDao(), db)
    fun practice() = QuestionPracticeService(db)
    fun reviews() = ReviewRepository(db.deckDao(), db.wordDao(), db.studySessionDao())
    fun reviewFactory() = ReviewViewModelFactory(db.wordDao())
    fun practiceReviewFactory() = ReviewPracticeViewModelFactory(db)
}
