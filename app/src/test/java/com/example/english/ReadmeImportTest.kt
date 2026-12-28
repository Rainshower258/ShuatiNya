package com.example.english

import com.example.english.data.model.QuestionType
import com.example.english.data.parser.QuestionParser
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class ReadmeImportTest {
    @Test
    fun quickStartExampleImportsAllThreeTypes() {
        val readme = File("../README.md").readText()
        val sample = readme.substringAfter("## 直接试用三道题")
            .substringAfter("```text").substringBefore("```")
        val questions = QuestionParser().parseText(sample, deckId = 1L)
        assertEquals(
            listOf(QuestionType.SINGLE_CHOICE, QuestionType.MULTIPLE_CHOICE, QuestionType.TRUE_FALSE),
            questions.map { it.questionType }
        )
        assertEquals(listOf("B", "AC", "true"), questions.map { it.correctAnswer })
        assertEquals("八位", questions[0].optionB)
        assertEquals("栈", questions[1].optionA)
        assertEquals("队列", questions[1].optionC)
    }
}
