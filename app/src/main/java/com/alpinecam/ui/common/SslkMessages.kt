package com.alpinecam.ui.common

import com.alpinecam.R
import com.alpinecam.data.sslk.SslkException
import com.alpinecam.data.sslk.SslkSyncResult
import com.alpinecam.ui.racers.UiMessage
import java.io.IOException

/** Sammanfattar en synk av åkare och kommande pass. */
fun sslkSyncMessage(r: SslkSyncResult): UiMessage = UiMessage(
    R.string.sslk_sync_all_done,
    listOf(
        r.riders.created, r.riders.updated, r.riders.archived,
        r.sessions.created, r.sessions.updated, r.sessions.removed,
    ),
)

/** Gör ett fel från SSLK Pass till ett meddelande för användaren. */
fun sslkErrorMessage(e: Exception): UiMessage = when (e) {
    is SslkException -> UiMessage(R.string.sslk_error, listOf(e.message.orEmpty()))
    is IOException -> UiMessage(R.string.sslk_network_error)
    else -> UiMessage(R.string.sslk_error, listOf(e.message ?: e.javaClass.simpleName))
}
