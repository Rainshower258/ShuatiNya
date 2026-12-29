package com.example.english

import com.example.english.data.model.Question
import com.example.english.data.model.QuestionType
import com.example.english.data.parser.QuestionRules
import com.example.english.service.CalendarTrial
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RulesTest {
    private val multi = Question(deckId = 1, questionType = QuestionType.MULTIPLE_CHOICE,
        questionText = "示例", optionA = "甲", optionB = "乙", optionC = "丙", correctAnswer = "c，a")
    @Test fun validAndInvalidAnswers() {
        assertEquals("AC", QuestionRules.normalize(multi).correctAnswer)
        assertEquals("false", QuestionRules.canonicalAnswer(QuestionType.TRUE_FALSE, "错误"))
        for (raw in listOf("", "AA", "A", "AD", "AX", "CAB+")) {
            assertTrue(runCatching { QuestionRules.normalize(multi.copy(correctAnswer = raw)) }.isFailure)
        }
        assertTrue(runCatching { QuestionRules.normalize(multi.copy(optionB = null)) }.isFailure)
        assertTrue(runCatching { QuestionRules.normalize(multi.copy(optionA = "丙")) }.isFailure)
    }

    @Test fun repeatedCalendarTestsAndDisable() = runBlocking<Unit> {
        var id: Long? = null
        val events = mutableSetOf(5L)
        val trial = CalendarTrial({id}, {id = it}, {events.remove(it)}, {events.add(it); it})
        trial.schedule(12L)
        trial.schedule(13L)
        assertEquals(setOf(5L,13L),events)
        trial.clear()
        assertEquals(setOf(5L),events)
        assertNull(id)
    }
}
