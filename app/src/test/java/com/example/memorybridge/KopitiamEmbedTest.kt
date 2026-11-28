package com.example.memorybridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KopitiamEmbedTest {
    private val guideJson = """{"type":"guide","stage":"coffee","title":"4. Cut open the packet (2/3)",
        "text":"Open and close two fingers.","note":"","actions":[{"label":"Pull filter","enabled":false},
        {"label":"Cut packet 2/3 ✂","enabled":true}],"camera":{"status":"2 hands detected","hint":"","live":true},
        "order":{"drink":"teh","spread":"butter","text":"One teh and one butter toast, please!"}}"""

    @Test
    fun parsesGuide() {
        val guide = KopitiamEmbedParser.parseGuide(guideJson)!!
        assertEquals(KopitiamStage.COFFEE, guide.stage)
        assertEquals(2, guide.actions.size)
        assertTrue(guide.actions[1].enabled)
        assertTrue(guide.camera.live)
        assertEquals(KopitiamOrder("teh", "butter"), guide.order)
    }

    @Test
    fun rejectsUnknownStageOrOrder() {
        assertNull(KopitiamEmbedParser.parseGuide(guideJson.replace("\"coffee\"", "\"nuke\"")))
        assertNull(KopitiamEmbedParser.parseGuide(guideJson.replace("\"teh\"", "\"beer\"")))
        assertNull(KopitiamEmbedParser.parseGuide("not json"))
        assertNull(KopitiamEmbedParser.parseGuide("{\"type\":\"guide\",\"pad\":\"" + "x".repeat(7_000) + "\"}"))
    }

    @Test
    fun parsesResult() {
        val outcome = KopitiamEmbedParser.parseResult(
            """{"type":"result","score":3,"checks":[{"name":"Correct drink","ok":true},{"name":"Drink prepared","ok":true},
            {"name":"Correct toast spread","ok":true},{"name":"Toast closed and plated","ok":false}],
            "order":{"drink":"kopi","spread":"kaya"}}"""
        )!!
        assertEquals(3, outcome.score)
        assertEquals(4, outcome.total)
        assertFalse(outcome.perfect)
    }

    @Test
    fun resultScoreComesFromChecksNotFromThePage() {
        val outcome = KopitiamEmbedParser.parseResult(
            """{"type":"result","score":99,"checks":[{"name":"A","ok":true},{"name":"B","ok":true}],"order":{"drink":"kopi","spread":"kaya"}}"""
        )!!
        assertEquals(2, outcome.score)
        assertTrue(outcome.perfect)
    }

    @Test
    fun stepCountersDoNotRepeatSpeech() {
        assertEquals(kopitiamStepKey("4. Cut open the packet (1/3)"), kopitiamStepKey("4. Cut open the packet (2/3)"))
        assertEquals("Cut open the packet", kopitiamSpokenStep("4. Cut open the packet (2/3)"))
    }

    @Test
    fun orderPhrasing() {
        val order = KopitiamOrder("kopi", "kaya")
        assertEquals("One kopi and one kaya toast, please!", order.display())
        assertTrue(order.spoken("English").contains("coffee"))
        assertTrue(order.spoken("中文").contains("咖啡"))
    }
}
