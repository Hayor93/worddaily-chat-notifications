package com.worddaily.chatnotifications

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.junit.Assert.*
import org.junit.Before
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.Executor

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class NotificationVisualsTest {
 private lateinit var context:Context
 private lateinit var images:NotificationImageLoader
 private lateinit var engine:ChatNotificationCoordinator
 private val queued=mutableListOf<Runnable>()
 private var fetches=0
 private val avatar="https://firebasestorage.googleapis.com/v0/b/worddaily-93695.firebasestorage.app/o/sender.png?alt=media"
 private val group="https://storage.googleapis.com/worddaily-93695.firebasestorage.app/group.png"
 private fun image()=Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888).apply{eraseColor(Color.BLUE)}
 private fun payload(id:String="message",room:String="room",privacy:Boolean=true)=mapOf(
  "type" to "chat_message","notificationVersion" to "1","recipientUid" to "alice","roomId" to room,
  "messageId" to id,"senderId" to "bob","chatType" to "group","sentAtMs" to System.currentTimeMillis().toString(),
  "messageType" to "text","senderDisplayName" to "Real sender","conversationTitle" to "Actual group",
  "previewText" to "Approved content","previewsEnabled" to privacy.toString(),
  "senderAvatarUrl" to avatar,"conversationAvatarUrl" to group)
 private fun active()=NotificationManagerCompat.from(context).activeNotifications
 private fun child(room:String="room")=active().single{it.tag==ChatNotificationCoordinator.tag("alice",room)}.notification
 private fun flush(){while(queued.isNotEmpty())queued.removeAt(0).run()}
 @Before fun setup(){context=RuntimeEnvironment.getApplication();context.deleteDatabase("worddaily_chat_notifications_v1.db");context.getSharedPreferences("worddaily_chat_notifications_v1",0).edit().clear().commit();queued.clear();fetches=0;images=NotificationImageLoader(fetcher={_,_->fetches++;image()},executor=Executor{queued.add(it)},dispatch={it()});engine=ChatNotificationCoordinator(context,images);engine.account("alice")}
 @After fun stop(){engine.close()}
 @Test fun avatarAndGroupPictureUpdateExistingNotificationSilently(){
  assertEquals("shown",engine.receive(payload()));assertEquals(0,fetches)
  assertNull(NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(child())!!.messages.single().person!!.icon)
  flush();val notification=child();val style=NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)!!
  assertNotNull(style.messages.single().person!!.icon);assertNotNull(notification.getLargeIcon());assertEquals(1,active().size)
  assertTrue(notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0);assertEquals(2,fetches)
 }
 @Test fun localPrivacyOffNeverDownloadsOrShowsImages(){engine.account("alice",allowPreviews=false);engine.receive(payload());flush();assertEquals(0,fetches);assertNull(child().getLargeIcon());val person=NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(child())!!.messages.single().person!!;assertNull(person.icon);assertEquals("Message",person.name)}
 @Test fun serverPrivacyOffDiscardsUrlsAndNeverDownloads(){engine.receive(payload(privacy=false));flush();assertEquals(0,fetches);val event=ChatEvent.parse(payload(privacy=false),System.currentTimeMillis())!!;assertNull(event.senderAvatarUrl);assertNull(event.conversationAvatarUrl);assertNull(event.privateCopy(false).senderName)}
 @Test fun privacyRevocationFencesAlreadyQueuedImages(){engine.receive(payload());engine.account("alice",allowPreviews=false);flush();assertEquals(0,fetches);assertNull(child().getLargeIcon())}
 @Test fun logoutAndAccountSwitchFenceQueuedImages(){engine.receive(payload());engine.account("carol");flush();assertEquals(0,fetches);assertTrue(active().isEmpty());assertNull(images.get("alice",avatar))}
 @Test fun dismissalCannotBeResurrectedByImageCompletion(){engine.receive(payload());engine.dismiss("alice","room");flush();assertTrue(active().isEmpty())}
 @Test fun readCannotBeResurrectedByImageCompletion(){engine.receive(payload());engine.clear("alice","room",null);flush();assertTrue(active().isEmpty())}
 @Test fun osRemovedNotificationCannotBeResurrectedBeforeDeleteReceiver(){engine.receive(payload());NotificationManagerCompat.from(context).cancel(ChatNotificationCoordinator.tag("alice","room"),0);flush();assertTrue(active().isEmpty())}
 @Test fun sameUrlDownloadsOnceAndCacheRemainsAccountScoped(){engine.receive(payload());engine.receive(payload(id="two",room="other"));assertEquals(2,queued.size);flush();assertEquals(2,fetches);assertNotNull(images.get("alice",avatar));assertNull(images.get("carol",avatar))}
 @Test fun optionalUrlsAreBackwardCompatibleAndPrivacyScrubRemovesThem(){val p=payload()-"senderAvatarUrl"-"conversationAvatarUrl";assertNotNull(ChatEvent.parse(p,System.currentTimeMillis()));val e=ChatEvent.parse(payload(),System.currentTimeMillis())!!;assertEquals(avatar,e.senderAvatarUrl);assertEquals(avatar,ChatEvent.restore(e.toJson().toString())!!.senderAvatarUrl);val scrub=e.privateCopy(false).toJson().toString();assertFalse(scrub.contains("senderAvatarUrl"));assertFalse(scrub.contains("conversationAvatarUrl"))}
 @Test fun urlsRejectUntrustedHostsCredentialsRedirectTargetsAndNonHttps(){for(url in listOf("http://storage.googleapis.com/a.png","https://evil.example/a.png","https://storage.googleapis.com.evil.example/a.png","https://user:password@storage.googleapis.com/a.png","https://storage.googleapis.com:444/a.png","file:///etc/passwd","https://127.0.0.1/a.png","https://storage.googleapis.com/a.png#fragment")){assertNull(url,NotificationImageLoader.validUrl(url))};assertEquals(group,NotificationImageLoader.validUrl(group))}
 @Test fun oversizedOrMalformedImageDataFailsWithoutBreakingText(){assertNull(NotificationImageLoader.decode(ByteArray(1024*1024+1)));assertNull(NotificationImageLoader.decode(byteArrayOf(1,2,3)))}
 @Test fun mediaSymbolsKeepReadableLabels(){val labels=mapOf("image" to "📷 Photo","video" to "🎬 Video","audio" to "🎤 Audio message","pdf" to "📄 PDF","file" to "📎 File","attachment" to "📎 File","verse" to "📖 Bible verse");for((kind,label)in labels){val event=ChatEvent.parse(payload()+mapOf("messageType" to kind),System.currentTimeMillis())!!;assertEquals(label,event.label())}}
 @Test fun wordDailySmallIconIsSharedByChildSummaryAndPublicVersion(){engine.receive(payload());engine.receive(payload(id="two",room="other"));for(n in active()){assertEquals(R.drawable.ic_worddaily_chat_notification,n.notification.smallIcon.resId);n.notification.publicVersion?.let{assertEquals(R.drawable.ic_worddaily_chat_notification,it.smallIcon.resId);assertNull(it.getLargeIcon())}}}
}
