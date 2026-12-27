package com.worddaily.chatnotifications

import android.util.Log

/** Once-per-stage diagnostics; never accepts URLs, tokens, identities or messages. */
internal object NotificationImageDiagnostics {
    enum class Stage {
        MISSING_SENDER_METADATA, MISSING_GROUP_METADATA,
        URL_REJECTED, HTTP_REDIRECT, HTTP_DENIED, HTTP_MISSING, HTTP_FAILURE,
        CONTENT_REJECTED, DECODE_FAILURE, DOWNLOAD_FAILED, IMAGE_READY
    }
    private val reported = mutableSetOf<Stage>()
    @Synchronized fun record(stage: Stage) {
        if (reported.add(stage)) Log.i("WDChatImage", "stage=${stage.name.lowercase()}")
    }
}
