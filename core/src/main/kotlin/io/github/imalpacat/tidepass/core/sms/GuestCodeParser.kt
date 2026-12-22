package io.github.imalpacat.tidepass.core.sms

public data class GuestCode(val value: String) {
    /** Codes are secrets; never let one reach a log through string interpolation. */
    override fun toString(): String = "GuestCode(******)"
}

/**
 * Extracts a visitor code from one message, and rejects messages that are about something else.
 *
 * A message must name itself a visitor/guest Wi-Fi code. When it also states a phone suffix, that has to
 * match the user's own number.
 */
public class GuestCodeParser(private val phoneSuffix: String?) {
    public fun parse(message: String): GuestCode? {
        if (!subject.containsMatchIn(message)) return null
        val code = code.find(message)?.groupValues?.get(1) ?: return null
        val statedSuffix = suffix.find(message)?.groupValues?.get(1)
        if (statedSuffix != null && phoneSuffix != null && statedSuffix != phoneSuffix) return null
        return GuestCode(code)
    }

    private companion object {
        val subject = Regex("""访客\s*(?:码|Wi-?Fi)|guest\s*(?:code|wi-?fi)""", RegexOption.IGNORE_CASE)
        val code = Regex(
            """(?:访客码|验证码|(?:guest|verification)\s*code)\s*(?:is|为|是)?\s*[:：]?\s*(\d{4,8})(?!\d)""",
            RegexOption.IGNORE_CASE
        )
        val suffix = Regex("""尾号\s*[:：]?\s*(\d{4})(?!\d)""")
    }
}
