package com.worddaily.chatnotifications

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import io.flutter.embedding.engine.plugins.FlutterPlugin
import io.flutter.embedding.engine.plugins.activity.ActivityAware
import io.flutter.embedding.engine.plugins.activity.ActivityPluginBinding
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import io.flutter.plugin.common.PluginRegistry.NewIntentListener

class WordDailyChatNotificationsPlugin:FlutterPlugin,MethodChannel.MethodCallHandler,ActivityAware,NewIntentListener,Application.ActivityLifecycleCallbacks {
 private lateinit var channel:MethodChannel
 private lateinit var engine:ChatNotificationCoordinator
 private lateinit var lifecycleStore:LifecycleStateStore
 private var activity:Activity?=null
 private var binding:ActivityPluginBinding?=null
 override fun onAttachedToEngine(b:FlutterPlugin.FlutterPluginBinding){engine=ChatNotificationCoordinator.get(b.applicationContext);lifecycleStore=LifecycleStateStore(b.applicationContext);channel=MethodChannel(b.binaryMessenger,"worddaily/chat_notifications_v1");channel.setMethodCallHandler(this)}
 override fun onDetachedFromEngine(b:FlutterPlugin.FlutterPluginBinding){channel.setMethodCallHandler(null)}
 override fun onMethodCall(call:MethodCall,result:MethodChannel.Result){
  try{
   fun str(key:String)=call.argument<String>(key)?:""
   when(call.method){
    "lifecycleRead"->result.success(lifecycleStore.read())
    "lifecycleWrite"->{lifecycleStore.write(str("state"));result.success(null)}
    "configure"->{engine.account(call.argument<String>("uid"),call.argument<Boolean>("enabled")?:true,call.argument<Boolean>("previews")?:true,call.argument<Boolean>("silent")?:false);result.success(null)}
    "receive"->{val raw=call.argument<Map<String,String>>("data")?:emptyMap();result.success(engine.receive(raw))}
    "visible"->{engine.visible(str("uid"),call.argument<String>("roomId"));result.success(null)}
    "read"->{engine.clear(str("uid"),str("roomId"),call.argument<Number>("readThroughMs")?.toLong());result.success(null)}
    "mute"->{engine.muted(str("uid"),str("roomId"),call.argument<Boolean>("muted")?:false);result.success(null)}
    "pendingTap"->result.success(engine.pending(str("uid")))
    "ackTap"->{engine.acknowledge(str("uid"),str("tapToken"));result.success(null)}
    else->result.notImplemented()
   }
  }catch(e:Exception){result.error("CHAT_NOTIFICATION_FAILED",e.javaClass.simpleName,null)}
 }
 override fun onAttachedToActivity(b:ActivityPluginBinding){binding=b;activity=b.activity;b.addOnNewIntentListener(this);b.activity.application.registerActivityLifecycleCallbacks(this);engine.acceptTap(b.activity.intent)}
 override fun onDetachedFromActivity(){detach()}
 override fun onDetachedFromActivityForConfigChanges(){detach()}
 override fun onReattachedToActivityForConfigChanges(b:ActivityPluginBinding){onAttachedToActivity(b)}
 private fun detach(){binding?.removeOnNewIntentListener(this);activity?.application?.unregisterActivityLifecycleCallbacks(this);activity=null;binding=null;engine.resumed=false}
 override fun onNewIntent(intent:Intent):Boolean {val owned=engine.acceptTap(intent);if(owned)channel.invokeMethod("tapAvailable",null);return owned}
 override fun onActivityResumed(a:Activity){if(a===activity){engine.resumed=true;channel.invokeMethod("tapAvailable",null)}}
 override fun onActivityPaused(a:Activity){if(a===activity)engine.resumed=false}
 override fun onActivityCreated(a:Activity,b:Bundle?)=Unit
 override fun onActivityStarted(a:Activity)=Unit
 override fun onActivityStopped(a:Activity)=Unit
 override fun onActivitySaveInstanceState(a:Activity,b:Bundle)=Unit
 override fun onActivityDestroyed(a:Activity)=Unit
}
