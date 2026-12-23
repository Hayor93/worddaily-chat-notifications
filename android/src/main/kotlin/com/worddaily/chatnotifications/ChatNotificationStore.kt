package com.worddaily.chatnotifications

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Notification history only; Supabase remains the authoritative message store. */
internal class ChatNotificationStore(context:Context):SQLiteOpenHelper(context,"worddaily_chat_notifications_v1.db",null,1) {
    override fun onCreate(db:SQLiteDatabase) {
        db.execSQL("CREATE TABLE events (event_key TEXT PRIMARY KEY, account TEXT NOT NULL, room TEXT NOT NULL, sent_at INTEGER NOT NULL, payload TEXT NOT NULL)")
        db.execSQL("CREATE INDEX events_room ON events(account,room,sent_at)")
        db.execSQL("CREATE TABLE seen (event_key TEXT PRIMARY KEY, received_at INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE room_state (room TEXT PRIMARY KEY, account TEXT NOT NULL, read_at INTEGER NOT NULL DEFAULT 0, muted INTEGER NOT NULL DEFAULT 0)")
    }
    override fun onUpgrade(db:SQLiteDatabase,old:Int,new:Int) = Unit
    fun seen(event:ChatEvent,now:Long):Boolean {
        val db=writableDatabase
        db.delete("seen","received_at < ?",arrayOf((now-8*86_400_000L).toString()))
        return db.insertWithOnConflict("seen",null,ContentValues().apply{put("event_key",event.eventKey);put("received_at",now)},SQLiteDatabase.CONFLICT_IGNORE)==-1L
    }
    fun state(event:ChatEvent):Pair<Long,Boolean> = readableDatabase.rawQuery("SELECT read_at,muted FROM room_state WHERE room=?",arrayOf(event.roomKey)).use { if(it.moveToFirst()) Pair(it.getLong(0),it.getInt(1)==1) else Pair(0L,false) }
    fun insert(event:ChatEvent) {
        writableDatabase.insertWithOnConflict("events",null,ContentValues().apply{put("event_key",event.eventKey);put("account",event.accountKey);put("room",event.roomKey);put("sent_at",event.sentAt);put("payload",event.toJson().toString())},SQLiteDatabase.CONFLICT_IGNORE)
        writableDatabase.execSQL("DELETE FROM events WHERE room=? AND event_key NOT IN (SELECT event_key FROM events WHERE room=? ORDER BY sent_at DESC,event_key DESC LIMIT 25)",arrayOf(event.roomKey,event.roomKey))
    }
    fun events(account:String,room:String?=null):List<ChatEvent> = readableDatabase.rawQuery("SELECT payload FROM events WHERE account=?"+(if(room!=null)" AND room=?" else "")+" ORDER BY sent_at,event_key",if(room==null)arrayOf(account)else arrayOf(account,room)).use{ c->buildList{while(c.moveToNext())runCatching{ChatEvent.restore(c.getString(0))}.getOrNull()?.let{add(it)}} }
    fun rooms(account:String) = events(account).groupBy { it.roomKey }
    fun clearRoom(uid:String,room:String,through:Long?=null) {
        val key=ChatEvent.digest("$uid\u0000$room");val account=ChatEvent.digest(uid)
        writableDatabase.beginTransaction()
        try{
            if(through!=null){
                writableDatabase.execSQL("INSERT OR IGNORE INTO room_state(room,account) VALUES(?,?)",arrayOf(key,account))
                writableDatabase.execSQL("UPDATE room_state SET read_at=MAX(read_at,?) WHERE room=?",arrayOf<Any>(through,key))
                writableDatabase.delete("events","room=? AND sent_at<=?",arrayOf(key,through.toString()))
            }else writableDatabase.delete("events","room=?",arrayOf(key))
            writableDatabase.setTransactionSuccessful()
        }finally{writableDatabase.endTransaction()}
    }
    fun mute(uid:String,room:String,value:Boolean){
        val key=ChatEvent.digest("$uid\u0000$room");writableDatabase.execSQL("INSERT OR IGNORE INTO room_state(room,account) VALUES(?,?)",arrayOf(key,ChatEvent.digest(uid)))
        writableDatabase.execSQL("UPDATE room_state SET muted=? WHERE room=?",arrayOf<Any>(if(value)1 else 0,key))
        if(value)clearRoom(uid,room)
    }
    fun scrub(account:String){events(account).forEach{e->writableDatabase.update("events",ContentValues().apply{put("payload",e.privateCopy(false).toJson().toString())},"event_key=?",arrayOf(e.eventKey))}}
    fun clearEvents(account:String){writableDatabase.delete("events","account=?",arrayOf(account))}
    fun purge(account:String){writableDatabase.delete("events","account=?",arrayOf(account));writableDatabase.delete("room_state","account=?",arrayOf(account))}
}
