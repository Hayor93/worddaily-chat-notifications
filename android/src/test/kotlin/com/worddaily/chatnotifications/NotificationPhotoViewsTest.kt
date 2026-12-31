package com.worddaily.chatnotifications

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.view.View
import android.widget.ImageView
import android.widget.TextView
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
@Config(sdk=[28,35])
class NotificationPhotoViewsTest {
 private lateinit var context:Context
 private lateinit var engine:ChatNotificationCoordinator
 private val queued=mutableListOf<Runnable>()
 private val sender="https://storage.googleapis.com/worddaily-93695.firebasestorage.app/sender.png"
 private val group="https://storage.googleapis.com/worddaily-93695.firebasestorage.app/group.png"
 private fun payload(type:String="group",preview:Boolean=true,id:String="m")=mapOf(
  "type" to "chat_message","notificationVersion" to "1","recipientUid" to "alice","roomId" to "room",
  "messageId" to id,"senderId" to "bob","chatType" to type,"sentAtMs" to System.currentTimeMillis().toString(),
  "messageType" to "text","senderDisplayName" to "Sender","conversationTitle" to if(type=="group")"Group"else"Sender",
  "previewText" to "Hello","previewsEnabled" to preview.toString(),"senderAvatarUrl" to sender,"conversationAvatarUrl" to group)
 private fun child()=NotificationManagerCompat.from(context).activeNotifications.single{it.tag==ChatNotificationCoordinator.tag("alice","room")}.notification
 private fun flush(){while(queued.isNotEmpty())queued.removeAt(0).run()}
 private fun color(view:View,id:Int)=((view.findViewById<ImageView>(id).drawable)as BitmapDrawable).bitmap.getPixel(0,0)
 @Before fun setup(){
  context=RuntimeEnvironment.getApplication();context.deleteDatabase("worddaily_chat_notifications_v1.db")
  context.getSharedPreferences("worddaily_chat_notifications_v1",0).edit().clear().commit()
  val images=NotificationImageLoader(fetcher={url,_->Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888).apply{eraseColor(if(url==group)Color.RED else Color.BLUE)}},executor=Executor{queued.add(it)},dispatch={it()})
  engine=ChatNotificationCoordinator(context,images);engine.account("alice")
 }
 @After fun stop(){engine.close()}
 @Test fun collapsedGroupShowsOnlyGroupPhotoWithoutExpanding(){
  engine.receive(payload());flush();val n=child();val view=android.app.Notification.Builder.recoverBuilder(context,n).createContentView().apply(context,null)
  assertEquals(Color.RED,color(view,R.id.wd_conversation_avatar))
  assertEquals(View.GONE,view.findViewById<ImageView>(R.id.wd_sender_avatar).visibility)
  assertEquals("Sender: Hello",view.findViewById<TextView>(R.id.wd_chat_body).text.toString())
 }
 @Test fun expandedGroupKeepsDistinctGroupHeaderAndSenderHistory(){
  engine.receive(payload());flush();val n=child();val view=n.bigContentView.apply(context,null)
  assertEquals(Color.RED,color(view,R.id.wd_conversation_avatar))
  assertEquals(View.GONE,view.findViewById<ImageView>(R.id.wd_sender_avatar).visibility)
  val history=view.findViewById<android.widget.LinearLayout>(R.id.wd_message_history)
  assertEquals(1,history.childCount);assertEquals(Color.BLUE,color(history.getChildAt(0),R.id.wd_sender_avatar))
  assertNotNull(NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n))
 }
 @Test fun directCollapsedAndHeadsUpUseSenderPhotoAndNoGroupThumbnail(){
  engine.receive(payload(type="direct"));flush();val n=child()
  for(remote in listOf(n.contentView,n.headsUpContentView)){
   val view=remote.apply(context,null);assertEquals(Color.BLUE,color(view,R.id.wd_conversation_avatar))
   assertEquals(View.GONE,view.findViewById<ImageView>(R.id.wd_sender_avatar).visibility)
  }
 }
 @Test fun missingGroupUrlNeverLabelsSenderPortraitAsGroup(){
  engine.receive(payload()-"conversationAvatarUrl");flush();val view=child().contentView.apply(context,null)
  assertEquals(View.GONE,view.findViewById<ImageView>(R.id.wd_sender_avatar).visibility)
  assertFalse(view.findViewById<ImageView>(R.id.wd_conversation_avatar).drawable is BitmapDrawable)
 }
 @Test fun serverPrivacyOffHasNoCustomImageOrTextViews(){
  engine.receive(payload(preview=false));flush();val n=child()
  assertTrue(n.contentView==null||n.contentView.layoutId!=R.layout.wd_chat_compact)
  assertTrue(n.bigContentView==null||n.bigContentView.layoutId!=R.layout.wd_chat_expanded)
  assertNull(n.getLargeIcon());assertEquals("New message",NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)!!.messages.last().text)
 }
 @Test fun localPrivacyRevocationRemovesBothCustomLayouts(){
  engine.receive(payload());flush();engine.account("alice",allowPreviews=false);val n=child()
  assertTrue(n.contentView==null||n.contentView.layoutId!=R.layout.wd_chat_compact)
  assertTrue(n.bigContentView==null||n.bigContentView.layoutId!=R.layout.wd_chat_expanded)
 }
 @Test fun customHistoryBoundedButNativeMessageHistoryRetained(){
  for(i in 1..8)engine.receive(payload(id="m$i"));flush();val n=child();val view=n.bigContentView.apply(context,null)
  assertEquals(4,view.findViewById<android.widget.LinearLayout>(R.id.wd_message_history).childCount)
  assertEquals(8,NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)!!.messages.size)
 }
}
