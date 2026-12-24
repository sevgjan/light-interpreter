package io.github.sevgjan.interpreter

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFalse

class InterpreterTest {
    private val en = Languages.of("en")!!
    private val sq = Languages.of("sq")!!

    @Test fun liveSessionAsksForTheSpeakersLanguage() {
        val body = LiveDictation.sessionUpdate("sq").toString()
        assertTrue("\"language\":\"sq\"" in body)
    }

    @Test fun eachSideSeesTheRightText() {
        val t = Turn(Side.ME, "Hello", "Përshëndetje")
        assertEquals("Hello", Conversation.textFor(Side.ME, t))
        assertEquals("Përshëndetje", Conversation.textFor(Side.THEM, t))
    }

    @Test fun keepsOnlyRecentTurns() {
        var list = emptyList<Turn>()
        repeat(25) { list = Conversation.add(list, Turn(Side.ME, "$it", "$it")) }
        assertEquals(20, list.size); assertEquals("24", list.last().heard)
    }

    @Test fun requestsAndParsing() {
        val body = OpenAi.translateBody("Hi", en, sq).toString()
        assertTrue("gpt-4o-mini" in body && "into Albanian" in body)
        assertEquals("Mirë", OpenAi.parseChat("""{"choices":[{"message":{"content":" Mirë "}}]}"""))
        assertEquals("hello there", OpenAi.parseTranscript("""{"text":"hello there"}"""))
        assertEquals("OpenAI rejected the key. Set a new one in settings.", OpenAi.errorMessage(401, "{}"))
        assertEquals("The OpenAI account is out of credit.", OpenAi.errorMessage(429, """{"error":{"code":"insufficient_quota"}}"""))
    }
}
