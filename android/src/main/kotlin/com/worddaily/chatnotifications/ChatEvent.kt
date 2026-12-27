package com.worddaily.chatnotifications

import org.json.JSONObject
import java.security.MessageDigest

/** A versioned data-only push. Display metadata is optional, never invented. */
data class ChatEvent(
    val uid: String, val room: String, val message: String, val chatType: String,
    val sender: String, val sentAt: Long, val kind: String,
    val title: String?, val senderName: String?, val preview: String?,
    val previews: Boolean, val muted: Boolean,
    val senderAvatarUrl: String? = null, val conversationAvatarUrl: String? = null,
) {
    val accountKey get() = digest(uid)
    val roomKey get() = digest("$uid\u0000$room")
    val eventKey get() = digest("$uid\u0000$room\u0000$message")
    fun privateCopy(allowed: Boolean) = if (allowed && previews) this else copy(title=null, senderName=null, preview=null, previews=false, senderAvatarUrl=null, conversationAvatarUrl=null)
    fun label(): String = when(kind) {
        "image" -> "📷 Photo"; "video" -> "🎬 Video"; "audio" -> "🎤 Audio message"
        "attachment", "file" -> "📎 File"; "pdf" -> "📄 PDF"; "verse" -> "📖 Bible verse"
        else -> preview?.takeIf { it.isNotBlank() } ?: "New message"
    }
    fun toJson() = JSONObject().put("recipientUid",uid).put("roomId",room).put("messageId",message)
        .put("chatType",chatType).put("senderId",sender).put("sentAtMs",sentAt.toString())
        .put("messageType",kind).put("conversationTitle",title).put("senderDisplayName",senderName)
        .put("previewText",preview).put("senderAvatarUrl",senderAvatarUrl).put("conversationAvatarUrl",conversationAvatarUrl).put("previewsEnabled",previews.toString()).put("muted",muted.toString())
        .put("type","chat_message").put("notificationVersion","1")
    companion object {
        fun digest(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
        fun parse(data: Map<String,String>, now: Long): ChatEvent? {
            if(data["type"]!="chat_message" || data["notificationVersion"]!="1") return null
            fun id(key:String) = data[key]?.takeIf { it.isNotBlank() && it.length<=256 && !it.contains('/') && !it.any(Char::isISOControl) }
            val uid=id("recipientUid")?:return null; val room=id("roomId")?:return null
            val message=id("messageId")?:return null; val sender=id("senderId")?:return null
            val type=data["chatType"]?.takeIf { it=="direct" || it=="group" }?:return null
            val at=data["sentAtMs"]?.toLongOrNull()?.takeIf { it>0 && it<=now+300_000 && it>=now-7*86_400_000L }?:return null
            val kind=data["messageType"]?.takeIf { it in setOf("text","image","video","audio","attachment","file","pdf","verse") }?:return null
            fun display(key:String,max:Int)=data[key]?.filter { !it.isISOControl() || it=='\n' }?.trim()?.take(max)?.takeIf { it.isNotEmpty() }
            val previews=data["previewsEnabled"]=="true"
            fun image(key:String):String? {
                if(!previews)return null
                val value=data[key]
                val valid=NotificationImageLoader.validUrl(value)
                if(!value.isNullOrBlank() && valid==null)NotificationImageDiagnostics.record(NotificationImageDiagnostics.Stage.URL_REJECTED)
                return valid
            }
            return ChatEvent(uid,room,message,type,sender,at,kind,
                if(previews)display("conversationTitle",160) else null,
                if(previews)display("senderDisplayName",100) else null,
                if(previews)display("previewText",1000) else null,previews,data["muted"]=="true",
                image("senderAvatarUrl"),
                image("conversationAvatarUrl"))
        }
        fun restore(json:String): ChatEvent? {
            val o=JSONObject(json);return parse(o.keys().asSequence().associateWith { o.optString(it,"") },System.currentTimeMillis())
        }
    }
}
