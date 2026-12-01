package com.example.nusukbot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 20 different phrasings of the same fact must return the same option,
 * plus label-stripping, synonyms, confidence bands and "nearest 3" suggestions.
 */
class MatcherBankTest {

    private fun entry(id: Int, q: List<String>, a: List<String>) = Entry(
        id, "", "",
        q.map { Matcher.norm(it) },
        a.map { Matcher.norm(it) },
        emptyList(), emptyList()
    )

    private val bank = Bank(
        listOf(
            entry(1, listOf("من معجزات النبي صلى الله عليه وسلم"), listOf("انشقاق القمر", "شق القمر")),
            entry(2, listOf("كم عدد بنات النبي"), listOf("أربع", "4")),
            entry(3, listOf("أين دفن النبي"), listOf("في حجرة عائشة", "حجرة عائشة")),
            entry(4, listOf("متى كانت غزوة بدر"), listOf("سنة 2 هجرية", "2 هـ")),
            entry(5, listOf("من أول شهيد في الإسلام"), listOf("سمية بنت خياط", "سمية")),
            entry(6, listOf("ما أطول سورة في القرآن"), listOf("البقرة", "سورة البقرة")),
            entry(7, listOf("متى هاجر النبي إلى المدينة"), listOf("سنة 1 هجرية", "1 هجرية")),
            entry(8, listOf("أي مما يلي ليس من معجزات النبي"), listOf("كثرة أسفاره", "أسفاره"))
        )
    )

    private val miraclePhrasings = listOf(
        "أي مما يلي من معجزات النبي ﷺ؟",
        "أي مما يلي يُعد من معجزات النبي؟",
        "اختر الإجابة الصحيحة: من معجزات النبي؟",
        "من معجزات الرسول صلى الله عليه وسلم؟",
        "ايه من معجزات النبي؟",
        "أي مما يأتي من معجزات سيدنا محمد؟",
        "معجزة النبي هي؟",
        "أيّ مما يلي من معجزاته عليه السلام؟",
        "من المعجزات النبوية؟",
        "من معجزات النبي محمد؟",
        "ما هي معجزة النبي؟",
        "أي مما يلي تعد معجزة للنبي؟",
        "اختار معجزة النبي من التالي",
        "اي من دول يعتبر معجزة نبوية؟",
        "حدد الإجابة الصحيحة: معجزة الرسول",
        "أي الآتي من معجزات النبي؟",
        "واحدة من دي معجزة للنبي",
        "مما يلي اختر معجزة النبي",
        "س: من معجزات النبي ﷺ",
        "أي مما يلي صحيح عن معجزات النبي؟"
    )

    private val baseOptions = listOf("شق القمر له", "ولادته يتيمًا", "كثرة أسفاره", "بناء الكعبة")

    @Test
    fun twentyPhrasingsSameAnswer() {
        for ((i, p) in miraclePhrasings.withIndex()) {
            // Rotate the options so the right one lands on a different letter each time.
            val k = i % baseOptions.size
            val opts = baseOptions.drop(k) + baseOptions.take(k)
            val d = bank.decide(p, opts)
            assertTrue("phrasing $i ($p) -> $d", d is Decision.Pick)
            val picked = opts[(d as Decision.Pick).index]
            assertEquals("phrasing $i ($p)", "شق القمر له", picked)
        }
    }

    @Test
    fun optionLabelsStripped() {
        val labeled = listOf("أ) شق القمر له", "ب) ولادته يتيمًا", "ج) كثرة أسفاره", "د) بناء الكعبة")
        val d = bank.decide("أي مما يلي من معجزات النبي؟", labeled)
        assertTrue(d is Decision.Pick)
        assertEquals(0, (d as Decision.Pick).index)
        val numbered = listOf("1- بناء الكعبة", "2- شق القمر له", "3- كثرة أسفاره", "4- ولادته يتيمًا")
        val d2 = bank.decide("من معجزات النبي؟", numbered)
        assertTrue(d2 is Decision.Pick)
        assertEquals(1, (d2 as Decision.Pick).index)
    }

    @Test
    fun synonymsAndDialect() {
        // يثرب = المدينة, امتى = متى, الرسول = النبي
        val opts = listOf("سنة 1 هجرية", "سنة 2 هجرية", "سنة 3 هجرية", "سنة 10 هجرية")
        val d = bank.decide("امتى هاجر الرسول ليثرب؟", opts)
        assertTrue(d is Decision.Pick)
        assertEquals(0, (d as Decision.Pick).index)
    }

    @Test
    fun negatedQuestionKeepsOppositeAnswer() {
        val d = bank.decide("أي مما يلي ليس من معجزات النبي؟", baseOptions)
        assertTrue(d is Decision.Pick)
        assertEquals("كثرة أسفاره", baseOptions[(d as Decision.Pick).index])
    }

    @Test
    fun unknownQuestionSuggestsNearestThree() {
        val d = bank.decide("ما عاصمة فرنسا؟", listOf("باريس", "لندن", "روما", "مدريد"))
        assertTrue(d is Decision.Unsure)
        assertTrue((d as Decision.Unsure).sugs.isNotEmpty())
        assertTrue(d.sugs.size <= 3)
    }

    @Test
    fun exactMatchIsNotLowConfidence() {
        val d = bank.decide("من معجزات النبي صلى الله عليه وسلم؟", baseOptions)
        assertTrue(d is Decision.Pick)
        assertTrue(!(d as Decision.Pick).lowConf)
    }

    @Test
    fun mcqDetection() {
        assertTrue(Matcher.isMcq(Matcher.norm("أي مما يلي من معجزات النبي؟")))
        assertTrue(Matcher.isMcq(Matcher.norm("اختر الإجابة الصحيحة")))
        assertTrue(!Matcher.isMcq(Matcher.norm("متى كانت غزوة بدر؟")))
    }
}
