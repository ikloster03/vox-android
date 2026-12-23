package ru.vox.assistant.appfunctions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppFunctionsXmlParserTest {

    @Test
    fun parse_readsIdsAndDescriptions() {
        val xml = """
            <appfunctions>
              <appfunction id="createNote" description="Create a note" />
              <appfunction>
                <id>listNotes</id>
                <description>List notes</description>
              </appfunction>
            </appfunctions>
        """.trimIndent()
        val functions = AppFunctionsXmlParser.parse(xml)
        assertEquals(listOf("createNote", "listNotes"), functions.map { it.id })
        assertEquals("Create a note", functions[0].description)
        assertEquals("List notes", functions[1].description)
    }

    @Test
    fun parse_emptyXml_returnsEmpty() {
        assertTrue(AppFunctionsXmlParser.parse("<appfunctions/>").isEmpty())
    }
}
