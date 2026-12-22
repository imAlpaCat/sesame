package io.github.imalpacat.tidepass.core.privacy

/** Removes anything that could identify the user, the device or the site from free text before it is stored. */
public object Redactor {
    private val rules = listOf(
        Regex("""(?i)\bhttps?://\S+""") to "<url>",
        Regex("""(?i)\b(?:[0-9a-f]{2}[:-]){5}[0-9a-f]{2}\b""") to "<mac>",
        Regex("""\b(?:\d{1,3}\.){3}\d{1,3}\b""") to "<ip>",
        Regex("""(?i)(?<![0-9a-z])(?:[0-9a-f]{0,4}:){3,7}[0-9a-f]{0,4}(?![0-9a-z])""") to "<ip>",
        Regex("""(?i)\b(?=[0-9a-f]*[a-f])(?=[0-9a-f]*\d)[0-9a-f]{12}\b""") to "<mac>",
        Regex("""\+?\d{4,}""") to "<number>"
    )

    public fun redact(text: String): String = rules.fold(text) { acc, (pattern, replacement) -> pattern.replace(acc, replacement) }

    public fun maskPhone(e164: String): String {
        val local = PhoneNumbers.localPart(e164)
        if (local.length < 7) return "•".repeat(local.length)
        return local.take(3) + " •••• " + local.takeLast(4)
    }
}

public object PhoneNumbers {
    private val mainland = Regex("""1[3-9]\d{9}""")

    /** Accepts what people actually type (spaces, dashes, +86) and returns `+86XXXXXXXXXXX`, or null. */
    public fun normalize(input: String): String? {
        val compact = input.filterNot { it.isWhitespace() || it == '-' }
        val local = compact.removePrefix("+86").removePrefix("0086").let {
            if (it.length == 13 && it.startsWith("86")) it.drop(2) else it
        }
        return if (mainland.matches(local)) "+86$local" else null
    }

    public fun localPart(e164: String): String = e164.removePrefix("+86")
}
