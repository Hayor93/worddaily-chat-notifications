package com.worddaily.chatnotifications
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
/** Private delete-intent receiver only. It is not an FCM service or message receiver. */
class ChatNotificationDismissReceiver:BroadcastReceiver(){
 override fun onReceive(context:Context,intent:Intent){
  if(intent.action?.startsWith(ChatNotificationCoordinator.DISMISS)!=true)return
  val uid=intent.getStringExtra("uid")?:return;val room=intent.getStringExtra("room")?:return
  ChatNotificationCoordinator.get(context).dismiss(uid,room)
 }
}
