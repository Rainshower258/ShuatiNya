package com.example.english.ai

internal object ModelPrompts {
    const val PLAN =
        "依据资料制定出题计划，输出JSON：{\"goals\":[{\"concept_id\":\"c1\",\"objective\":\"可观察学习目标\"" +
        ",\"cognitive_level\":\"understand\",\"target_count\":1}]}。总题数不超过count，不为凑数" +
        "重复知识点。"

    const val EXTRACT =
        "仅从 text 提取已有试题，逐字保留题干、选项和顺序。输出一个 JSON 对象 {\"questions\":[{\"type\":\"sing" +
        "le_choice\",\"stem\":\"原题干\",\"options\":[{\"id\":\"A\",\"text\":\"原选项\"},{\"id\":\"B\"" +
        ",\"text\":\"原选项\"}],\"answer\":[\"B\"],\"answer_quote\":\"正确答案：B\",\"quote\":\"原题干\"" +
        ",\"explanation\":\"\"}]}。选项有几个写几个，最多四项。quote 必须是原文连续子串。无答案时 answer 为 nul" +
        "l，不推断，answer_quote 为空。判断题用 true_false，options 为空数组，answer 为布尔值。多选 mu" +
        "ltiple_choice 用字母数组。不得生成新题。最多 count 道。"

    const val GENERATE =
        "根据资料和计划输出JSON：{\"questions\":[{\"type\":\"single_choice\",\"stem\":\"题干\",\"opt" +
        "ions\":[{\"id\":\"A\",\"text\":\"选项\"},{\"id\":\"B\",\"text\":\"选项\"}],\"answer\":[\"A\"]" +
        ",\"explanation\":\"答案理由\",\"option_explanations\":{\"A\":\"为什么对\",\"B\":\"为什么错\"}," +
        "\"concept_id\":\"c1\",\"objective\":\"学习目标\",\"quote\":\"逐字复制的原文依据\"}]}。single_c" +
        "hoice单选1答案数组，multiple_choice多选至少2答案数组，true_false判断题的answer为布尔且option" +
        "s为空。选择题2至4项，选项A至D，必须解释所有选项。generate模式按count生成新题。extract模式忠实提取现有题目，缺原" +
        "答案必须answer=null，不从知识点编造原题；原文没有解析可以为空。extract模式非空answer必须附answer_quot" +
        "e字段，逐字摘录原文的答案标记及答案；没有可摘录的答案则answer=null。输出不超过count题，无法处理则questions为空" +
        "并说明reason。所有quote必须是text的原文子串。"

    const val REVIEW =
        "独立核对题目和原文，输出JSON：{\"reviews\":[{\"id\":\"题目id\",\"checks\":{\"answer_correct\"" +
        ":\"pass或fail\",\"source_support\":\"pass或fail\",\"unambiguous\":\"pass或fail\"," +
        "\"distractors\":\"pass或fail\",\"explanation\":\"pass或fail\"},\"evidence\":\"具体核" +
        "对理由\"}]}。不能因为题目自称正确就通过；缺答案必须fail，判断题无选项可通过distractors并说明。"
}
