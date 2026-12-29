package com.example.english

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.english.data.database.AppDatabase
import com.example.english.data.database.entity.DeckEntity
import com.example.english.data.local.entity.SettingsEntity
import com.example.english.data.repository.BackupRepository
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class BackupSafetyTest {
    @Test fun backupReplacementAndSettings() = runBlocking<Unit> {
        val app = ApplicationProvider.getApplicationContext<EnglishApp>()
        val id = "backup-test-${UUID.randomUUID()}"
        val dir = File(app.cacheDir, id).apply { mkdirs() }
        val db = Room.databaseBuilder(app, AppDatabase::class.java, id).build()
        try {
            val store = BackupRepository(db, dir)
            val original = db.deckDao().insertDeck(DeckEntity(name="原有"))
            db.settingsDao().saveSettings(SettingsEntity(isAutoBackup=false))
            store.create()
            store.repair(store.list().single())
            val backup = store.list().single()
            db.settingsDao().updateAutoBackup(true)
            val newer = db.deckDao().insertDeck(DeckEntity(name="恢复前"))
            val safety = store.restore(backup)
            assertTrue(File(dir,safety).isFile)
            assertNotNull(db.deckDao().getDeckById(original))
            assertNull(db.deckDao().getDeckById(newer))
            assertTrue(db.settingsDao().getSettings().first()!!.isAutoBackup)
            val bad = File(dir,"bad.db").apply { writeText("invalid") }
            val item = store.list().single { it.name == "bad.db" }
            assertTrue(runCatching { store.repair(item) }.isFailure)
            assertEquals("invalid",bad.readText())
            assertTrue(runCatching { store.restore(item) }.isFailure)
            assertNotNull(db.deckDao().getDeckById(original))
            assertTrue(dir.list().orEmpty().none { it.endsWith(".tmp") })
        } finally {
            db.close()
            app.deleteDatabase(id)
            dir.deleteRecursively()
        }
    }
}
