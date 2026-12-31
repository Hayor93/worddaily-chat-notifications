package com.worddaily.chatnotifications

import android.content.Context
import android.graphics.Bitmap
import android.view.View
import android.widget.RemoteViews

/** Explicit avatars in both layouts, independent of OEM MessagingStyle placement.
 * The native MessagingStyle, tap intents, grouping and public redaction remain.
 * Only private, preview-authorized notifications may attach these views. */
internal object NotificationPhotoViews {
    fun compact(context: Context, latest: ChatEvent, image: (String?) -> Bitmap?): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.wd_chat_compact)
        bindHeader(views, latest, image)
        return views
    }
    fun expanded(context: Context, history: List<ChatEvent>, image: (String?) -> Bitmap?): RemoteViews {
        val latest = history.last()
        val views = RemoteViews(context.packageName, R.layout.wd_chat_expanded)
        bindHeader(views, latest, image)
        views.setTextViewText(R.id.wd_chat_body, if (history.size == 1) "1 message" else "${history.size} messages")
        views.removeAllViews(R.id.wd_message_history)
        for (event in history.takeLast(4)) {
            val row = RemoteViews(context.packageName, R.layout.wd_chat_message_row)
            row.setTextViewText(R.id.wd_chat_title, event.senderName ?: "Message")
            row.setTextViewText(R.id.wd_chat_body, event.label())
            setPhoto(row, R.id.wd_sender_avatar, if (event.previews) image(event.senderAvatarUrl) else null)
            views.addView(R.id.wd_message_history, row)
        }
        return views
    }
    private fun bindHeader(views: RemoteViews, event: ChatEvent, image: (String?) -> Bitmap?) {
        val isGroup = event.chatType == "group"
        val title = event.title ?: event.senderName ?: "Messages"
        views.setTextViewText(R.id.wd_chat_title, title)
        views.setTextViewText(R.id.wd_chat_body,
            if (isGroup) "${event.senderName ?: "Message"}: ${event.label()}" else event.label())
        // Never use a sender's portrait as the group's identity. A missing group
        // image has a neutral app fallback and a separate sender thumbnail.
        val conversation = if (isGroup) event.conversationAvatarUrl else event.senderAvatarUrl
        setPhoto(views, R.id.wd_conversation_avatar, image(conversation))
        val sender = if (isGroup) image(event.senderAvatarUrl) else null
        views.setViewVisibility(R.id.wd_sender_avatar, if (sender != null) View.VISIBLE else View.GONE)
        if (sender != null) views.setImageViewBitmap(R.id.wd_sender_avatar, sender)
    }
    private fun setPhoto(views: RemoteViews, id: Int, bitmap: Bitmap?) {
        if (bitmap != null) views.setImageViewBitmap(id, bitmap)
        else views.setImageViewResource(id, R.drawable.ic_worddaily_chat_notification)
    }
}
