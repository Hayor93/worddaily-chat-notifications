package com.worddaily.chatnotifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.graphics.drawable.IconCompat
import org.json.JSONObject

/** Invoked by the existing Flutter FCM dispatcher. Never receives FCM itself. */
internal class ChatNotificationCoordinator internal constructor(private val context:Context, private val images:NotificationImageLoader = NotificationImageLoader()) {
    private val prefs=context.getSharedPreferences("worddaily_chat_notifications_v1",Context.MODE_PRIVATE)
    private val store=ChatNotificationStore(context)
    private val manager=NotificationManagerCompat.from(context)
    @Volatile var resumed=false
    @Volatile private var visibleRoom:String?=null
    private val uid get()=prefs.getString("uid",null)
    private val enabled get()=prefs.getBoolean("enabled",true)
    private val previews get()=prefs.getBoolean("previews",true)
    private val silent get()=prefs.getBoolean("silent",false)
    init { if(Build.VERSION.SDK_INT>=26) manager.createNotificationChannel(NotificationChannel(CHANNEL,"Chat messages",NotificationManager.IMPORTANCE_HIGH).apply { description="Personal and study-group messages"; lockscreenVisibility=android.app.Notification.VISIBILITY_PRIVATE }) }
    @Synchronized fun account(owner:String?,allow:Boolean=true,allowPreviews:Boolean=true,muteSounds:Boolean=false) {
        val old=uid
        if(old!=owner || !allow || !allowPreviews)images.clear()
        if(old!=owner){if(old!=null){cancelAccount(old);store.purge(ChatEvent.digest(old))};prefs.edit().remove("pendingTap").commit();visibleRoom=null}
        prefs.edit().putString("uid",owner).putBoolean("enabled",allow).putBoolean("previews",allowPreviews).putBoolean("silent",muteSounds).commit()
        if(owner==null)return
        if(!allow){cancelAccount(owner);store.clearEvents(ChatEvent.digest(owner));return}
        if(!allowPreviews)store.scrub(ChatEvent.digest(owner))
        renderAll(null)
    }
    @Synchronized fun visible(owner:String,room:String?) { if(owner==uid)visibleRoom=room }
    @Synchronized fun receive(data:Map<String,String>,now:Long=System.currentTimeMillis()):String {
        val event=ChatEvent.parse(data,now)?:return "invalid"
        if(event.uid!=uid)return "wrong_account"
        if(store.seen(event,now))return "duplicate"
        val (readAt,muted)=store.state(event)
        if(event.sentAt<=readAt)return "already_read"
        if(muted||event.muted)return "muted"
        if(!enabled)return "disabled"
        if(resumed && visibleRoom==event.room){clear(event.uid,event.room,event.sentAt);return "visible"}
        if(!manager.areNotificationsEnabled())return "permission_denied"
        if(!event.previews){images.clear();store.scrub(event.accountKey)}
        store.insert(event.privateCopy(previews))
        // Bound visible conversations; retain dedup tombstones for the FCM TTL window.
        val rooms=store.rooms(event.accountKey)
        if(rooms.size>50) rooms.entries.sortedBy { it.value.last().sentAt }.take(rooms.size-50).forEach{(_,history)->store.clearRoom(event.uid,history.first().room);manager.cancel(tag(event.uid,history.first().room),0)}
        renderAll(event.eventKey)
        return "shown"
    }
    @Synchronized fun clear(owner:String,room:String,through:Long?) {
        if(owner!=uid)return
        val newest=store.events(ChatEvent.digest(owner),ChatEvent.digest("$owner\u0000$room")).maxOfOrNull { it.sentAt }?:0L
        val cutoff=through?.takeIf{it>=0 && it<=System.currentTimeMillis()+300_000}
        store.clearRoom(owner,room,cutoff?:newest)
        manager.cancel(tag(owner,room),0);renderAll(null)
    }
    @Synchronized fun muted(owner:String,room:String,value:Boolean){if(owner!=uid)return;store.mute(owner,room,value);if(value)manager.cancel(tag(owner,room),0);renderAll(null)}
    @Synchronized fun dismiss(owner:String,room:String){if(owner!=uid)return;store.clearRoom(owner,room);manager.cancel(tag(owner,room),0);renderAll(null)}
    @Synchronized fun acceptTap(intent:Intent):Boolean {
        if(intent.action?.startsWith(OPEN)!=true)return false
        val raw=intent.getStringExtra(EXTRA)?:return true
        val obj=runCatching{JSONObject(raw)}.getOrNull()?:return true
        if(obj.optString("recipientUid")!=uid)return true
        prefs.edit().putString("pendingTap",obj.toString()).commit()
        return true
    }
    @Synchronized fun pending(owner:String):String? = if(owner==uid)prefs.getString("pendingTap",null)else null
    @Synchronized fun acknowledge(owner:String,token:String){if(owner!=uid)return;val old=prefs.getString("pendingTap",null)?:return;if(JSONObject(old).optString("tapToken")==token)prefs.edit().remove("pendingTap").commit()}
    private fun tap(event:ChatEvent):PendingIntent? {
        val launch=context.packageManager.getLaunchIntentForPackage(context.packageName)?:return null
        val payload=JSONObject().put("type","chat_message").put("notificationVersion","1").put("recipientUid",event.uid).put("roomId",event.room).put("messageId",event.message).put("chatType",event.chatType).put("tapToken",event.eventKey)
        launch.action=OPEN+event.roomKey
        launch.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        launch.putExtra(EXTRA,payload.toString())
        return PendingIntent.getActivity(context,0,launch,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
    private fun delete(event:ChatEvent):PendingIntent = PendingIntent.getBroadcast(context,0,Intent(context,ChatNotificationDismissReceiver::class.java).apply{action=DISMISS+event.roomKey;putExtra("uid",event.uid);putExtra("room",event.room)},PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun renderAll(alert:String?,imagesOnly:Boolean=false) {
        val owner=uid?:return
        if(!enabled||!manager.areNotificationsEnabled())return
        val account=ChatEvent.digest(owner);val rooms=store.rooms(account);val group=PREFIX+account
        for((_,history) in rooms){
            val latest=history.last();val show=previews && latest.previews
            // A late image is never allowed to create/revive a notification.
            if(imagesOnly && manager.activeNotifications.none{it.tag==tag(owner,latest.room)&&it.id==0})continue
            val imageUrls=linkedSetOf<String>()
            val title=if(show)latest.title?:latest.senderName?:"Messages"else "WordDaily"
            val style=NotificationCompat.MessagingStyle(Person.Builder().setName("You").setKey(account).build()).setGroupConversation(latest.chatType=="group")
            if(latest.chatType=="group")style.setConversationTitle(title)
            for(original in history){
                val e=original.privateCopy(show)
                val sender=Person.Builder().setKey(ChatEvent.digest(e.sender))
                    .setName(if(e.previews)e.senderName?:"Message"else "Message")
                if(e.previews)e.senderAvatarUrl?.let{url->
                    images.get(owner,url)?.let{sender.setIcon(IconCompat.createWithBitmap(it))}
                    imageUrls.add(url)
                }
                style.addMessage(if(e.previews)e.label()else "New message",e.sentAt,sender.build())
            }
            val public=NotificationCompat.Builder(context,CHANNEL).setSmallIcon(R.drawable.ic_worddaily_chat_notification).setContentTitle("WordDaily").setContentText("New messages").build()
            val builder=NotificationCompat.Builder(context,CHANNEL).setSmallIcon(R.drawable.ic_worddaily_chat_notification)
                .setContentTitle(title).setContentText(if(show)latest.label()else "New message").setStyle(style)
                .setWhen(latest.sentAt).setShowWhen(true).setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setGroup(group).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN).setAutoCancel(false)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(public).setDeleteIntent(delete(latest))
                .setOnlyAlertOnce(alert==null).setSilent(silent||alert!=latest.eventKey)
            if(show){
                if(history.any{it.senderAvatarUrl==null})NotificationImageDiagnostics.record(NotificationImageDiagnostics.Stage.MISSING_SENDER_METADATA)
                if(latest.chatType=="group" && latest.conversationAvatarUrl==null)NotificationImageDiagnostics.record(NotificationImageDiagnostics.Stage.MISSING_GROUP_METADATA)
                val url=if(latest.chatType=="group")latest.conversationAvatarUrl else latest.senderAvatarUrl
                url?.let{imageUrls.add(it);images.get(owner,it)?.let{bitmap->builder.setLargeIcon(bitmap)}}
            }
            if(show){
                val image: (String?) -> android.graphics.Bitmap? = { url -> images.get(owner,url) }
                builder.setCustomContentView(NotificationPhotoViews.compact(context,latest,image))
                    .setCustomHeadsUpContentView(NotificationPhotoViews.compact(context,latest,image))
                    .setCustomBigContentView(NotificationPhotoViews.expanded(context,history.map{it.privateCopy(show)},image))
            }
            tap(latest)?.let{builder.setContentIntent(it)}
            runCatching{manager.notify(tag(owner,latest.room),0,builder.build())}
            if(show)for(url in imageUrls)images.request(owner,url){
                synchronized(this){if(uid==owner && enabled && previews)renderAll(null,true)}
            }
        }
        if(rooms.size<2){manager.cancel(summary(owner),0);return}
        if(imagesOnly && manager.activeNotifications.none{it.tag==summary(owner)&&it.id==0})return
        val builder=NotificationCompat.Builder(context,CHANNEL).setSmallIcon(R.drawable.ic_worddaily_chat_notification)
            .setContentTitle("WordDaily").setContentText("New messages in ${rooms.size} conversations")
            .setGroup(group).setGroupSummary(true).setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setSilent(true).setOnlyAlertOnce(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        runCatching{manager.notify(summary(owner),0,builder.build())}
    }
    private fun cancelAccount(owner:String) {
        val prefix=PREFIX+ChatEvent.digest(owner)+"."
        // Restrict cancellation by our own tags; CallKit's IDs/channels are never touched.
        manager.activeNotifications.filter { it.tag?.startsWith(prefix)==true }.forEach{manager.cancel(it.tag,it.id)}
    }
    internal fun close(){images.close();store.close()}
    companion object {
        const val CHANNEL="worddaily_chat_messages_v1"
        const val PREFIX="wd.chat.v1."
        const val OPEN="com.worddaily.chat.OPEN."
        const val DISMISS="com.worddaily.chat.DISMISS."
        const val EXTRA="worddaily_chat_tap_v1"
        fun tag(uid:String,room:String)=PREFIX+ChatEvent.digest(uid)+"."+ChatEvent.digest("$uid\u0000$room")
        fun summary(uid:String)=PREFIX+ChatEvent.digest(uid)+".summary"
        @Volatile private var instance:ChatNotificationCoordinator?=null
        fun get(context:Context):ChatNotificationCoordinator=instance?:synchronized(this){instance?:ChatNotificationCoordinator(context.applicationContext).also{instance=it}}
        internal fun resetForTest(){instance?.close();instance=null}
    }
}
