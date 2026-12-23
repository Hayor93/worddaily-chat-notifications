import 'dart:convert';
import 'package:flutter/services.dart';

/// Thin Android bridge. It does not register any Firebase listeners.
class WordDailyChatNotifications {
  static const channel = MethodChannel('worddaily/chat_notifications_v1');
  /// Native atomic state in noBackupFilesDir; never SharedPreferences.
  static Future<String?> readLifecycleState() => channel.invokeMethod<String>('lifecycleRead');
  static Future<void> writeLifecycleState(String state) => channel.invokeMethod('lifecycleWrite',{'state':state});
  static void installTapSignal(Future<void> Function() signal) {
    channel.setMethodCallHandler((call) async {
      if (call.method == 'tapAvailable') await signal();
    });
  }
  static Future<void> configure({required String? uid, bool enabled=true,
      bool previews=true, bool silent=false}) => channel.invokeMethod('configure',
        {'uid':uid,'enabled':enabled,'previews':previews,'silent':silent});
  static Future<String> receive(Map<String,dynamic> data) async =>
    await channel.invokeMethod<String>('receive', {'data':data.map((k,v)=>MapEntry(k,v.toString()))}) ?? 'unavailable';
  static Future<void> visible(String uid,String? room) =>
    channel.invokeMethod('visible',{'uid':uid,'roomId':room});
  static Future<void> read(String uid,String room,{int? throughMs}) =>
    channel.invokeMethod('read',{'uid':uid,'roomId':room,'readThroughMs':throughMs});
  static Future<void> mute(String uid,String room,bool muted) =>
    channel.invokeMethod('mute',{'uid':uid,'roomId':room,'muted':muted});
  static Future<Map<String,dynamic>?> pendingTap(String uid) async {
    final raw=await channel.invokeMethod<String>('pendingTap',{'uid':uid});
    if(raw==null)return null;
    final value=jsonDecode(raw);
    return value is Map?Map<String,dynamic>.from(value):null;
  }
  static Future<void> acknowledge(String uid,String token) =>
    channel.invokeMethod('ackTap',{'uid':uid,'tapToken':token});
}
