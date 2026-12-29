package com.example.english

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.english.ai.TextGenerationWorker
import com.example.english.ai.source.*
import com.example.english.data.database.AppDatabase
import com.example.english.data.database.entity.*
import com.example.english.data.parser.CandidateValidation
import com.example.english.data.repository.*
import com.example.english.data.service.QuestionPracticeService
import com.example.english.service.*
import com.example.english.ui.screens.import_questions.*
import kotlinx.coroutines.*
import org.json.*
import org.junit.*
import org.junit.Assert.*

class SourceAndReminderTest {
    private val app = ApplicationProvider.getApplicationContext<EnglishApp>()
    private val stem = "选择能飞的动物"
    private val original = "$stem\nA. 鱼\nB. 鹰\n正确答案：B"
    private fun extract(text: String = original, swap: Boolean = false, extra: Boolean = false): JSONObject {
        val q = JSONObject("""{"type":"single_choice","stem":"$stem","options":[{"id":"A","text":"鱼"},{"id":"B","text":"鹰"}],"answer":["B"],"quote":"$stem","answer_quote":"正确答案：B"}""")
        if (extra) q.put("answer_input","A").put("manual_revision",true).put("source_verified",true)
        if (swap) {
            q.getJSONArray("options").getJSONObject(0).put("text","鹰")
            q.getJSONArray("options").getJSONObject(1).put("text","鱼")
        }
        val job = JSONObject().put("text",text).put("count",1).put("mode","extract")
        val result = JSONObject().put("questions",JSONArray().put(q))
        return TextGenerationWorker.normalize("extract",job,result,JSONObject()).getJSONObject(0)
    }

    @Test fun questionWithoutAnswerMustNotBorrowAnother() {
        for (prefix in listOf("（2）","2.","2、","第2题","②","(2)","题型：判断")) {
            val input = "（1）$stem\nA. 鱼\nB. 鹰\n${prefix}选择生活在水中的动物\nA. 鹰\nB. 鱼\n正确答案：B"
            val q = extract(input)
            assertTrue(prefix,q.isNull("answer"))
            assertFalse(q.getBoolean("source_verified"))
            assertNotNull(CandidateValidation.problem(q))
        }
    }
    @Test fun swappedOptionsFailClosed() {
        val q = extract(swap=true)
        assertFalse(q.getBoolean("source_verified"))
        assertNotNull(CandidateValidation.problem(q))
    }
    @Test fun sameAnswerDisplayedAndStored() {
        val c = AiCandidate(extract(extra=true).toString())
        val value = CandidateValidation.toQuestion(c.json,1)
        assertFalse(c.json.has("manual_revision"))
        assertEquals("B",value.correctAnswer)
        assertEquals(value.correctAnswer,c.answerText())
    }
    @Test fun editedCitationOnlySurvivesInAudit() {
        val c = AiCandidate(extract().toString()).edit("stem","选择生活在水中的动物").edit("answer","A")
        val value = CandidateValidation.toQuestion(c.json,1)
        assertFalse(c.json.getBoolean("source_verified"))
        assertFalse(c.approved)
        assertEquals("user_edited",value.origin)
        assertEquals("[]",value.sourceJson)
        assertEquals(stem,c.json.getJSONArray("previous_sources").getJSONObject(0).getString("quote"))
        assertFalse(c.json.has("audit"))
    }
    @Test fun dirtyPagesPersistAndPreventGeneration() = runBlocking<Unit> {
        val id = -System.nanoTime()
        val prefs = app.getSharedPreferences("nya_text_pipeline",0)
        try {
            val vm = AiImportViewModel(app,id)
            val first=SourceBlock("b1","f",1,"初稿")
            val second=SourceBlock("b2","f",2,"第二页")
            val doc=SourceDocumentManifest("f","pdf","hash",2,listOf(1,2),emptyList(),listOf(first,second))
            withContext(Dispatchers.Main) {
                vm.setDocument(doc)
                vm.editPage("b1","改好的内容")
                vm.editPage("b2","更正")
                vm.generate()
            }
            assertFalse(vm.state.value.busy)
            assertTrue(vm.state.value.jobId.isBlank())
            val reopened = AiImportViewModel(app,id)
            assertTrue(reopened.state.value.unconfirmed)
            reopened.confirmPage("b1")
            assertTrue(reopened.state.value.unconfirmed)
            reopened.confirmPage("b2")
            val ready=reopened.state.value
            assertFalse(ready.unconfirmed)
            assertEquals("改好的内容\n\n更正",ready.text)
            assertEquals(ready.document!!.promptText(),ready.text)
            assertEquals("初稿",ready.document!!.blocks.first().originalText)
        } finally { prefs.edit().remove("draft_$id").commit() }
    }

    @Test fun onlyInsertedRowsEnterPractice() = runBlocking<Unit> {
        val db=Room.inMemoryDatabaseBuilder(app,AppDatabase::class.java).build()
        try {
            val deck=db.deckDao().insertDeck(DeckEntity(name="导入",deckType="QUESTION"))
            val dao=db.questionDao()
            val old=dao.insertQuestion(QuestionEntity(deckId=deck,questionType="TRUE_FALSE",
                questionText="旧题",correctAnswer="true",nextReviewTime=1))
            val writer=CandidateWriter(db)
            val c=extract()
            val duplicate=ConfirmedCandidate(AiCandidate(c.toString()).edit("stem","旧题").payload,true)
            val new=ConfirmedCandidate(c.toString(),false)
            val ids=writer.insertBatch(deck,listOf(duplicate,new))
            assertEquals(1,ids.size)
            assertNotEquals(old,ids.single())
            val session=QuestionPracticeService(db)
            val result=session.startPracticeSession(deck,1,importedIds=ids).getOrThrow()
            assertEquals(stem,result.single().question.questionText)
            assertEquals(ids.single(),result.single().question.id)
            assertTrue(writer.insertBatch(deck,listOf(new)).isEmpty())
            assertTrue(session.startPracticeSession(deck,1,importedIds=listOf(-1)).isFailure)
        } finally { db.close() }
    }

    @Test fun failedCalendarSwitchKeepsPreviouslyScheduledNotification() = runBlocking<Unit> {
        val old=ReminderPlan(true,"NOTIFICATION",100L,alarm=1228)
        var saved=old
        val alarms=mutableSetOf(1228)
        val change=ReminderSwitch({null},{_,slot->alarms.add(slot);slot},{true},alarms::remove,{saved=it})
        assertTrue(runCatching { change.replace(old,true,"CALENDAR",200L) }.isFailure)
        assertEquals(old,saved)
        assertEquals(setOf(1228),alarms)
        change.replace(old,true,"ALARM",300L)
        assertEquals(setOf(1229),alarms)
        change.replace(saved,false,"NOTIFICATION",400L)
        assertTrue(alarms.isEmpty())
        assertEquals("NOTIFICATION",saved.channel)
        assertFalse(saved.enabled)
    }

    @Test fun storageAndCancellationFailureRollBack() = runBlocking<Unit> {
        val old=ReminderPlan(true,"NOTIFICATION",100L,alarm=1228)
        for(failWrite in listOf(true,false)){
            var saved=old
            val calendars=mutableSetOf<Long>()
            val switch=ReminderSwitch({calendars.add(19);19L},{_,slot->slot},calendars::remove,
                {false},{if(failWrite) error("模拟写入失败") else saved=it})
            assertTrue(runCatching{ switch.replace(old,true,"CALENDAR",200L) }.isFailure)
            assertEquals(old,saved)
            assertTrue(calendars.isEmpty())
        }
    }
}
