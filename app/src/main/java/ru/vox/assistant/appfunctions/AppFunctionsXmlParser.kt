package ru.vox.assistant.appfunctions

import org.xmlpull.v1.XmlPullParser

/**
 * Reads function ids from an `android.app.appfunctions` XML asset when the
 * platform does not expose `searchAppFunctions` (Android 16 indexes via AppSearch).
 */
object AppFunctionsXmlParser {

    fun parse(xml: String): List<AppFunctionInfo> {
        val out = linkedMapOf<String, AppFunctionInfo>()
        val block = Regex(
            """(?is)<appfunction\b([^>]*?)(?:/>|>(.*?)</appfunction>)""",
        )
        for (match in block.findAll(xml)) {
            val attrs = match.groupValues[1]
            val body = match.groupValues[2]
            val id = attr(attrs, "id")
                ?: attr(attrs, "functionId")
                ?: tagText(body, "id")
                ?: tagText(body, "functionId")
                ?: continue
            val description = attr(attrs, "description")
                ?: tagText(body, "description").orEmpty()
            out[id] = AppFunctionInfo(id = id, description = description)
        }
        return out.values.toList()
    }

    fun parse(parser: XmlPullParser): List<AppFunctionInfo> {
        val out = linkedMapOf<String, AppFunctionInfo>()
        var event = parser.eventType
        var currentId: String? = null
        var currentTag: String? = null
        var description = ""
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    currentTag = parser.name
                    if (parser.name.equals("appfunction", ignoreCase = true)) {
                        currentId = parser.getAttributeValue(null, "id")
                            ?: parser.getAttributeValue(null, "functionId")
                        description = parser.getAttributeValue(null, "description").orEmpty()
                    }
                }
                XmlPullParser.TEXT -> {
                    val text = parser.text?.trim().orEmpty()
                    if (text.isNotEmpty()) {
                        when (currentTag?.lowercase()) {
                            "id", "functionid" -> if (currentId.isNullOrBlank()) currentId = text
                            "description" -> if (description.isBlank()) description = text
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name.equals("appfunction", ignoreCase = true)) {
                        val id = currentId?.trim().orEmpty()
                        if (id.isNotEmpty()) {
                            out[id] = AppFunctionInfo(id = id, description = description)
                        }
                        currentId = null
                        description = ""
                    }
                    currentTag = null
                }
            }
            event = parser.next()
        }
        return out.values.toList()
    }

    private fun attr(attrs: String, name: String): String? {
        val match = Regex("""(?i)\b$name\s*=\s*["']([^"']+)["']""").find(attrs) ?: return null
        return match.groupValues[1].trim().takeIf { it.isNotEmpty() }
    }

    private fun tagText(body: String, name: String): String? {
        val match = Regex("""(?is)<$name\b[^>]*>(.*?)</$name>""").find(body) ?: return null
        return match.groupValues[1].trim().takeIf { it.isNotEmpty() }
    }
}
