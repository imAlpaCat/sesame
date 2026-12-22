package io.github.imalpacat.tidepass.core.flow

import io.github.imalpacat.tidepass.core.sms.GuestCode
import io.github.imalpacat.tidepass.core.sms.GuestCodeParser
import kotlinx.coroutines.channels.ReceiveChannel

/** A user-approved way for a code to reach the app: SMS consent, SMS permission, or typing it in. */
public interface CodeSource {
    /** Returns once armed. Must be called before the SMS is requested, or the message could be missed. */
    public suspend fun open(parser: GuestCodeParser): CodeListener
}

public interface CodeListener : AutoCloseable {
    public val codes: ReceiveChannel<GuestCode>
}
