package com.worddaily.chatnotifications

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import org.json.JSONObject
import org.robolectric.Shadows.shadowOf
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class ChatNotificationTest {
 private lateinit var context:Context
 private lateinit var engine:ChatNotificationCoordinator
 private val now get()=System.currentTimeMillis()
 private fun payload(room:String="room-a",id:String="m1",uid:String="alice",at:Long=now,kind:String="text",previews:Boolean=true)=mapOf(
  "type" to "chat_message","notificationVersion" to "1","recipientUid" to uid,"roomId" to room,"messageId" to id,"senderId" to "bob",
  "chatType" to "direct","sentAtMs" to at.toString(),"messageType" to kind,"previewsEnabled" to previews.toString(),"conversationTitle" to "Bob private name","senderDisplayName" to "Bob private name","previewText" to "PRIVATE CONTENT")
 private fun notifications()=NotificationManagerCompat.from(context).activeNotifications
 private fun child(room:String="room-a")=notifications().single{it.tag==ChatNotificationCoordinator.tag("alice",room)}.notification
 @Before fun setup(){context=RuntimeEnvironment.getApplication();context.deleteDatabase("worddaily_chat_notifications_v1.db");context.getSharedPreferences("worddaily_chat_notifications_v1",0).edit().clear().commit();ChatNotificationCoordinator.resetForTest();engine=ChatNotificationCoordinator.get(context);engine.account("alice")}
 @Test fun rejectsInvalidAndWrongAccount(){assertEquals("invalid",engine.receive(payload()+mapOf("notificationVersion" to "2")));assertEquals("wrong_account",engine.receive(payload(uid="carol")));assertTrue(notifications().isEmpty())}
 @Test fun rejectsMissingSenderAndFutureTimestamp(){assertEquals("invalid",engine.receive(payload()-"senderId"));assertEquals("invalid",engine.receive(payload(at=now+600_000)))}
 @Test fun conversationUpdatesOneNotificationAndDeduplicates(){val first=payload(at=now-1000);assertEquals("shown",engine.receive(first));assertEquals("duplicate",engine.receive(first));assertEquals("shown",engine.receive(payload(id="m2")));assertEquals(1,notifications().size);val style=NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(child())!!;assertEquals(2,style.messages.size);assertEquals("PRIVATE CONTENT",style.messages.last().text)}
 @Test fun differentRoomsProduceChildrenAndSilentSummary(){engine.receive(payload());engine.receive(payload(room="room-b",id="m2"));assertEquals(3,notifications().size);val summary=notifications().single{it.tag==ChatNotificationCoordinator.summary("alice")}.notification;assertTrue(summary.flags and Notification.FLAG_GROUP_SUMMARY !=0);assertEquals(child().group,summary.group)}
 @Test fun clearingOneRoomKeepsOtherAndRemovesSummary(){engine.receive(payload());engine.receive(payload(room="room-b",id="m2"));engine.clear("alice","room-a",null);assertEquals(1,notifications().size);assertEquals(ChatNotificationCoordinator.tag("alice","room-b"),notifications().single().tag)}
 @Test fun oldReadDoesNotClearNewMessage(){val at=now;engine.receive(payload(id="old",at=at-1000));engine.receive(payload(id="new",at=at));engine.clear("alice","room-a",at-1000);val style=NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(child())!!;assertEquals(1,style.messages.size);assertEquals(at,style.messages.single().timestamp)}
 @Test fun delayedReadMessageDoesNotResurrect(){val at=now;engine.receive(payload(at=at));engine.clear("alice","room-a",at);assertEquals("already_read",engine.receive(payload(id="delayed",at=at-1)));assertTrue(notifications().isEmpty())}
 @Test fun visibleOnlySuppressesWhenActivityResumed(){engine.visible("alice","room-a");engine.resumed=true;assertEquals("visible",engine.receive(payload()));assertTrue(notifications().isEmpty());engine.resumed=false;assertEquals("shown",engine.receive(payload(id="background")))}
 @Test fun localMuteAndBackendMuteAreHonored(){engine.muted("alice","room-a",true);assertEquals("muted",engine.receive(payload()));engine.muted("alice","room-a",false);assertEquals("muted",engine.receive(payload(id="m2")+mapOf("muted" to "true")));assertTrue(notifications().isEmpty())}
 @Test fun disablingPreviewsScrubsPrivateHistory(){engine.receive(payload());engine.account("alice",allowPreviews=false);val n=child();assertFalse(n.extras.toString().contains("PRIVATE CONTENT"));assertFalse(n.extras.toString().contains("Bob private name"));assertEquals(Notification.VISIBILITY_PRIVATE,n.visibility);assertNotNull(n.publicVersion);engine.account("alice",allowPreviews=true);assertFalse(child().extras.toString().contains("PRIVATE CONTENT"))}
 @Test fun payloadPrivacyOverridesGlobalPreviewSetting(){engine.receive(payload(id="previous",previews=true));engine.receive(payload(previews=false));assertFalse(child().extras.toString().contains("PRIVATE CONTENT"));assertFalse(child().extras.toString().contains("Bob private name"))}
 @Test fun absentNamesStayGenericAndMediaGetSafeLabels(){engine.receive(payload(kind="image")-"senderDisplayName"-"conversationTitle");val style=NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(child())!!;assertEquals("📷 Photo",style.messages.single().text);assertEquals("Message",style.messages.single().person!!.name)}
 @Test fun existingCallsSurviveLogout(){val calls=context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager;val channel=android.app.NotificationChannel("callkit_ongoing_channel_id","Call",NotificationManager.IMPORTANCE_LOW);calls.createNotificationChannel(channel);calls.notify(91,Notification.Builder(context,channel.id).setSmallIcon(android.R.drawable.sym_call_incoming).setContentTitle("Existing call").build());engine.receive(payload());engine.account(null);assertEquals(1,notifications().size);assertEquals(91,notifications().single().id);assertEquals("callkit_ongoing_channel_id",notifications().single().notification.channelId)}
 @Test fun accountSwitchDropsOldPushAndOldTap(){engine.receive(payload());engine.account("carol");assertTrue(notifications().isEmpty());assertEquals("wrong_account",engine.receive(payload(id="stale")));assertNull(engine.pending("alice"))}
 @Test fun dedupAndHistorySurviveProcessRecreation(){val p=payload();engine.receive(p);ChatNotificationCoordinator.resetForTest();engine=ChatNotificationCoordinator.get(context);engine.account("alice");assertEquals("duplicate",engine.receive(p));assertEquals(1,notifications().size)}
 @Test fun dismissRemovesOnlyConversationButRetainsDedup(){val p=payload();engine.receive(p);engine.receive(payload(room="room-b",id="m2"));engine.dismiss("alice","room-a");assertEquals(1,notifications().size);assertEquals("duplicate",engine.receive(p))}
 @Test fun historyIsBoundedAndOrderedByTimestamp(){val at=now;for(i in 29 downTo 0)engine.receive(payload(id="m$i",at=at-i));val messages=NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(child())!!.messages;assertEquals(25,messages.size);assertTrue(messages.zipWithNext().all{it.first.timestamp<=it.second.timestamp})}
 @Test fun chatChannelDoesNotModifyCallChannels(){val nm=context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager;assertNotNull(nm.getNotificationChannel(ChatNotificationCoordinator.CHANNEL));assertNull(nm.getNotificationChannel("callkit_incoming_channel_id_v2"));assertNull(nm.getNotificationChannel("callkit_missed_channel_id"))}
 @Test fun permissionDenialDoesNotPostOrReappearOnRetry(){val nm=context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager;shadowOf(nm).setNotificationsEnabled(false);val data=payload();assertEquals("permission_denied",engine.receive(data));assertTrue(notifications().isEmpty());shadowOf(nm).setNotificationsEnabled(true);assertEquals("duplicate",engine.receive(data))}
 @Test fun nativeTapPersistsUntilMatchingAccountAndAcknowledgment(){val payload=JSONObject().put("recipientUid","alice").put("roomId","room-a").put("messageId","m1").put("chatType","direct").put("tapToken","token");val intent=Intent(ChatNotificationCoordinator.OPEN+"fixture").putExtra(ChatNotificationCoordinator.EXTRA,payload.toString());assertTrue(engine.acceptTap(intent));assertNotNull(engine.pending("alice"));assertNull(engine.pending("carol"));ChatNotificationCoordinator.resetForTest();engine=ChatNotificationCoordinator.get(context);engine.account("alice");assertNotNull(engine.pending("alice"));engine.acknowledge("alice","wrong");assertNotNull(engine.pending("alice"));engine.acknowledge("alice","token");assertNull(engine.pending("alice"))}
 @Test fun aDisabledAccountClearsOnlyChatAndRemembersMute(){engine.muted("alice","room-b",true);engine.receive(payload());engine.account("alice",allow=false);assertTrue(notifications().isEmpty());engine.account("alice");assertEquals("muted",engine.receive(payload(room="room-b",id="m3")))}

}
