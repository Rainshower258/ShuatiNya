package com.example.english
import com.example.english.data.parser.QuestionParser
import org.junit.Assert.*
import org.junit.Test

class QuestionParserTest {
    @Test fun keepsMultilineAndReportsMissingAnswer() {
        val result=QuestionParser().parseDetailed("""<Q>
题型：单选
题目：第一行
第二行
选项A：甲
选项B：乙
正确答案：A
</Q>
<Q>
题型：判断
题目：缺答案
</Q>""",1)
        assertEquals("第一行\n第二行",result.questions.single().questionText)
        assertEquals(1,result.errors.size)
    }
    @Test fun normalizesJudgmentAndRejectsUnknownOptions() {
        val good=QuestionParser().parseDetailed("<Q>\n题型：判断\n题目：命题\n正确答案：正确\n</Q>",1)
        assertEquals("true",good.questions.single().correctAnswer)
        val bad=QuestionParser().parseDetailed("<Q>\n题型：单选\n题目：选项\n选项A：甲\n选项B：乙\n正确答案：D\n</Q>",1)
        assertTrue(bad.questions.isEmpty());assertEquals(1,bad.errors.size)
    }
}
