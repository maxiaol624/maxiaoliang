package com.maxiaol624.wordtrail.lookup

import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class OnlineDictionaryTest {
    private fun parse(entries: String) = OnlineDictionary.parse(
        """{"result":{"code":200},"data":{"entries":[$entries]}}""".reader()
    )

    @Test fun validatesTermsBeforeSending() {
        listOf("apple", "well-known", "look up", "don't", "I").forEach {
            assertTrue(OnlineDictionary.valid(it))
        }
        listOf("", " ", "apple&num=1", "123", "a".repeat(81), "x\ny").forEach {
            assertFalse(OnlineDictionary.valid(it))
        }
    }

    @Test fun trimsDeduplicatesAndFiltersBrokenRecords() {
        val words = parse("""{"entry":" apple ","explain":" n. 苹果 "},
            {"entry":"APPLE","explain":"重复"},{"entry":"bad","explain":null},
            {"entry":"pear","explain":"梨"},null,{"entry":"a","explain":" "}""")
        assertEquals(listOf(Definition("apple", "n. 苹果"), Definition("pear", "梨")), words)
    }

    @Test fun noMatchIsDistinctFromFailure() {
        assertTrue(OnlineDictionary.parse("""{"result":{"code":404},"data":{}}""".reader()).isEmpty())
        assertTrue(parse("").isEmpty())
        assertThrows(IOException::class.java) {
            OnlineDictionary.parse("""{"result":{"code":500}}""".reader())
        }
    }

    @Test fun invalidResponseCannotBeSaved() {
        assertThrows(IOException::class.java) { parse("""{"entry":"apple"}""") }
        assertThrows(IOException::class.java) { OnlineDictionary.parse(" ".repeat(65537).reader()) }
        assertThrows(com.google.gson.JsonSyntaxException::class.java) {
            OnlineDictionary.parse("<html>unavailable</html>".reader())
        }
    }

    @Test fun limitsSuggestionsToFive() {
        val words = parse((1..7).joinToString(",") { """{"entry":"word$it","explain":"释义"}""" })
        assertEquals(5, words.size)
        assertEquals("word1", words.first().term)
    }
}
