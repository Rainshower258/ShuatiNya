package com.example.english

import android.app.*
import android.content.*
import android.net.Uri
import android.provider.MediaStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.example.english.ai.*
import com.example.english.data.database.*
import com.example.english.data.database.entity.*
import com.example.english.data.local.entity.SettingsEntity
import com.example.english.data.parser.*
import com.example.english.data.preferences.SettingsPreferences
import com.example.english.data.repository.*
import com.example.english.data.service.*
import com.example.english.service.StudyReminderReceiver
import com.example.english.data.repository.SourceFiles
import com.example.english.ui.screens.review.ReviewPracticeViewModel
import com.example.english.util.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.util.UUID

class LabDeviceTest {
    private val app=ApplicationProvider.getApplicationContext<EnglishApp>()
    private val files=mutableListOf<Uri>()
    private val db by lazy { Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build() }
    private val assets=InstrumentationRegistry.getInstrumentation().context.assets
    private val resolver=app.contentResolver
    private fun load(name:String)=assets.open("lab/$name").bufferedReader().use{it.readText()}
    private fun put(name:String, content:String?=null):Uri {
        val mime=when(name.substringAfterLast('.')){
            "pdf"->"application/pdf";"jpg"->"image/jpeg";"png"->"image/png";"webp"->"image/webp"
            "csv"->"text/csv";"tsv"->"text/tab-separated-values";else->"text/plain"
        }
        val uri=resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply {
            put("_display_name","NyaLab-${UUID.randomUUID()}-$name");put("mime_type",mime);put("is_pending",1)
        })!!
        files+=uri
        resolver.openOutputStream(uri)!!.use { out ->
            if(content==null) assets.open("lab/$name").use {it.copyTo(out)} else out.write(content.toByteArray())
        }
        resolver.update(uri,ContentValues().apply{put("is_pending",0)},null,null)
        return uri
    }

    @After fun end() { files.forEach{resolver.delete(it,null,null)}; db.close() }

    @Test fun shortChinesePdfAndPageSelection()=runBlocking<Unit>{
        val key=JSONArray(load("key.json"))
        for(name in listOf("text.pdf","standard.pdf")){
            val uri=put(name)
            val preview=SourceFiles.open(app,"pdf",listOf(uri),ai=true)
            assertTrue(preview.note.contains("文字层"))
            for(i in 4..5) assertTrue(preview.text.contains(key.getJSONObject(i).getString("raw")))
            val page=SourceFiles.open(app,"pdf",listOf(uri),"2",ai=true)
            assertFalse(page.text.contains("路由器"))
            assertTrue(page.text.contains("机械硬盘"))
            assertTrue(runCatching{SourceFiles.open(app,"pdf",listOf(uri),"3")}.isFailure)
            if(name=="text.pdf") {
                val source=SourceFiles.open(app,"pdf",listOf(uri))
                val id=db.deckDao().insertDeck(DeckEntity(name="PDF",deckType="QUESTION"))
                assertEquals(2,QuestionRepository(db.questionDao()).importQuestionsFromText(source.text,id).successCount)
                assertEquals(setOf("C","B"),db.questionDao().getQuestionsByDeckId(id).first().map{it.correctAnswer}.toSet())
            }
        }
    }
    @Test fun scannedPdfAndImagesAreEditable()=runBlocking<Unit>{
        val report=JSONObject()
        for((kind,names) in listOf("pdf" to listOf("scan.pdf"),"image" to listOf("screen.png","screen.jpg"),"image" to listOf("repeat.webp"))){
            val result=SourceFiles.open(app,kind,names.map{put(it)})
            report.put(names.first(),result.text)
            File(app.filesDir,"lab-ocr.json").writeText(report.toString())
            assertTrue(result.note.contains("识别"))
            if(kind=="image")assertTrue(result.text.contains("DNS")) else assertTrue(result.text.contains("进程"))
            if(names.size==2)assertTrue(result.text.indexOf("主键")>result.text.indexOf("DNS"))
        }
    }
    @Test fun textAndMistakeRetry()=runBlocking<Unit>{
        val id=db.deckDao().insertDeck(DeckEntity(name="测试",deckType="QUESTION"))
        val input=SourceFiles.open(app,"txt",listOf(put("tagged.txt")))
        val paste=SourceFiles.open(app,"txt",listOf(put("paste.txt")))
        val repo=QuestionRepository(db.questionDao())
        val parsed=repo.importQuestionsFromText(input.text+paste.text+input.text+"<Q>题型：判断\n题目：缺答案</Q>",id)
        assertEquals(4,parsed.successCount);assertEquals(2,parsed.duplicateCount);assertEquals(1,parsed.failureCount)
        val practice=QuestionPracticeService(db)
        val qs=practice.startPracticeSession(id,4).getOrThrow()
        val target=qs.first{it.question.correctAnswer=="B"}.question
        assertFalse(practice.submitAnswer(target.id,"A"))
        assertFalse(practice.submitAnswer(target.id,"B"))
        assertEquals(1,db.attemptDao().countForQuestion(target.id))
        assertEquals(target.id,practice.startPracticeSession(id,Int.MAX_VALUE,true).getOrThrow().single().question.id)
        assertTrue(practice.submitAnswer(target.id,"B"))
        assertTrue(db.questionDao().latestMistakes(id).first().isEmpty())
        assertEquals(2,db.attemptDao().countForQuestion(target.id))
        assertTrue(db.questionDao().getQuestionById(target.id)!!.nextReviewTime>System.currentTimeMillis())
    }
    @Test fun wordsAndDeckIsolation()=runBlocking<Unit>{
        val a=db.deckDao().insertDeck(DeckEntity(name="甲"))
        val b=db.deckDao().insertDeck(DeckEntity(name="乙"))
        val repo=WordRepository(db.wordDao())
        val csv="english,chinese,pos,phonetic\nstack,\"栈,堆\",n.,/stæk/\nstack,栈,n.,"
        val tsv="queue\t队列\tn.\t/kjuː/"
        for ((name,content,deck) in listOf(Triple("terms.csv",csv,a),Triple("terms.tsv",tsv,b),Triple("terms.txt","<W>\n英文：read\n中文：阅读\n词性：v.\n</W>",a))){
            val parsed=SourceFiles.open(app,"txt",listOf(put(name,content)),words=true)
            val result=repo.importWordsFromText(parsed.text,deck)
            assertEquals(1,result.successCount)
            if(name.endsWith(".csv")) assertEquals(1,result.duplicateCount)
        }
        val old=System.currentTimeMillis()-10*86400000L
        for(deck in listOf(a,b)){
            val w=db.wordDao().getWordsByDeckId(deck).first().first{it.english!="read"}
            if(deck==a)assertEquals("栈,堆",w.chinese)
            db.wordDao().updateWordFirstLearn(w.id,old,1,old+86400000L,old)
        }
        val vm=ReviewPracticeViewModel(db.wordDao())
        withContext(Dispatchers.Main){vm.startReview(a)}
        val choice=withTimeout(5000L){vm.state.first{it.choices.isNotEmpty()}.choices}.single{it.isCorrect}
        val selected=vm.state.value.words.single().word
        assertEquals(a,selected.deckId)
        withContext(Dispatchers.Main){ vm.handleChoice(choice); vm.handleChoice(choice) }
        withTimeout(5000L){db.wordDao().getWordsByDeckId(a).first{rows->rows.any{it.correctCount==1}}}
        assertTrue(db.wordDao().getWordsNeedReviewByDeck(a,System.currentTimeMillis()).isEmpty())
        assertEquals(1,db.wordDao().getWordsNeedReviewByDeck(b,System.currentTimeMillis()).size)
        assertEquals(-1L,ReviewManager.updateReviewRemembered(old,5).second)
        assertTrue(ReviewManager.updateReviewForgotten(old).second>System.currentTimeMillis())
    }
    @Test fun automaticBackupDoesNotReplaceManual()=runBlocking<Unit>{
        val directory=File(app.cacheDir,"test-${UUID.randomUUID()}").apply{mkdirs()}
        val disk=Room.databaseBuilder(app,AppDatabase::class.java,"lab-${UUID.randomUUID()}.db").build()
        try {
            assertNull(AutoBackup.saveIfEnabled(disk,directory))
            disk.settingsDao().saveSettings(SettingsEntity(isAutoBackup=true))
            disk.settingsDao().insertIfAbsent(SettingsEntity())
            val manual=File(directory,"manual.db")
            DatabaseBackup.export(disk,manual)
            repeat(4){delay(5);assertNotNull(AutoBackup.saveIfEnabled(disk,directory))}
            assertEquals(directory.list().orEmpty().toList().toString(),3,directory.listFiles()!!.count {it.name.startsWith("auto_")})
            assertTrue(manual.isFile)
            val item=disk.deckDao().insertDeck(DeckEntity(name="临时题库"))
            DatabaseBackup.restore(disk,manual)
            assertNull(disk.deckDao().getDeckById(item))
        }finally{
            val name=disk.openHelper.databaseName!!
            disk.close();app.deleteDatabase(name);directory.deleteRecursively()
        }
    }
    @Test fun sourceAndReviewSafety(){
        val job=JSONObject().put("count",1).put("mode","generate").put("text","栈顶同时支持插入和删除。")
        val raw=JSONObject("""{"questions":[{"type":"single_choice","stem":"栈顶的特点？","options":[{"id":"A","text":"栈顶同时支持插入和删除。"},{"id":"B","text":"只可插入"}],"answer":["A"],"quote":null}]}""")
        val qs=TextGenerationWorker.normalize("job",job,raw,JSONObject())
        val q=qs.getJSONObject(0)
        assertEquals("unique_verbatim_option",q.getString("quote_method"))
        val review=JSONObject("""{"reviews":[{"id":"q1","checks":{"answer_correct":"pass","source_support":"pass","unambiguous":"pass","distractors":"pass","explanation":"pass"},"evidence":"逐字核对"}]}""")
        TextGenerationWorker.applyReview(qs,review,"local")
        assertEquals("ready",q.getString("status"))
        q.put("quote",JSONObject.NULL)
        val other=TextGenerationWorker.normalize("other",job.put("text","无关联材料"),raw,JSONObject()).getJSONObject(0)
        assertFalse(other.getBoolean("source_verified"))
        val missing=TextGenerationWorker.normalize("extract",job.put("mode","extract"),raw,JSONObject()).getJSONObject(0)
        assertTrue(missing.isNull("answer"))
    }
}
