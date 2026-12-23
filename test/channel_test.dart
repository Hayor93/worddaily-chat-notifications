import 'dart:convert';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:worddaily_chat_notifications/worddaily_chat_notifications.dart';
void main(){
 TestWidgetsFlutterBinding.ensureInitialized();final calls=<MethodCall>[];
 setUp((){calls.clear();TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(WordDailyChatNotifications.channel,(c)async{calls.add(c);if(c.method=='receive')return 'shown';if(c.method=='pendingTap')return jsonEncode({'recipientUid':'alice','roomId':'room','tapToken':'token'});return null;});});
 test('account configuration, privacy and room read use one explicit native channel',()async{await WordDailyChatNotifications.configure(uid:'alice',previews:false);await WordDailyChatNotifications.visible('alice','room');await WordDailyChatNotifications.read('alice','room',throughMs:100);expect(calls.map((e)=>e.method),['configure','visible','read']);expect(calls[0].arguments['previews'],false);expect(calls[2].arguments['readThroughMs'],100);});
 test('logout is scoped and never asks native to cancel all notifications',()async{await WordDailyChatNotifications.configure(uid:null);expect(calls.single.method,'configure');expect(calls.single.arguments['uid'],isNull);});
 test('payload values are strings and exact server identity is preserved',()async{expect(await WordDailyChatNotifications.receive({'recipientUid':'alice','roomId':'room','messageId':'m','sentAtMs':123}),'shown');expect(calls.single.arguments['data']['sentAtMs'],'123');});
 test('tap remains pending until explicit acknowledgment',()async{final tap=await WordDailyChatNotifications.pendingTap('alice');expect(tap!['roomId'],'room');expect(calls.length,1);await WordDailyChatNotifications.acknowledge('alice',tap['tapToken']);expect(calls.last.method,'ackTap');});
 test('lifecycle storage uses existing native channel without registering a listener',()async{
   await WordDailyChatNotifications.writeLifecycleState('{"schema":1}');
   expect(calls.single.method,'lifecycleWrite');expect(calls.single.arguments['state'],'{"schema":1}');
   expect(await WordDailyChatNotifications.readLifecycleState(),isNull);expect(calls.last.method,'lifecycleRead');
 });
}
