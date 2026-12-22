package io.github.imalpacat.tidepass.core.net

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** The sign-in address the gateway handed out for this connection. Session-specific; never stored or logged. */
public class PortalEntry(public val url: HttpUrl) {
    /** Host-independent shape, safe for diagnostics. */
    public val shape: String
        get() = "${url.scheme}://<host>:${url.port}${url.encodedPath} [${url.queryParameterNames.sorted().joinToString(",")}]"

    override fun toString(): String = shape

    public companion object {
        public fun parse(location: String?): PortalEntry? = location?.trim()?.toHttpUrlOrNull()?.let(::PortalEntry)
    }
}
