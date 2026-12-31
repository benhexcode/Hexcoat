package com.Hexcode.hexchat.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Local-only storage for private-chat messages. Nothing in this table is ever
 *  uploaded anywhere; deleting a row here (and the matching row on the peer's
 *  device, via the data channel) leaves no copy anywhere. */
class MessageDatabase(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    companion object {
        private const val DB_NAME = "hexchat_messages.db"
        private const val DB_VERSION = 1
        private const val TABLE_MESSAGES = "messages"
        private const val TABLE_CHATS = "chats"
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_MESSAGES (
                id TEXT PRIMARY KEY,
                chat_id TEXT NOT NULL,
                sender TEXT NOT NULL,
                text TEXT NOT NULL,
                timestamp INTEGER NOT NULL,
                is_mine INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_CHATS (
                chat_id TEXT PRIMARY KEY,
                peer_username TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_messages_chat ON $TABLE_MESSAGES(chat_id)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE_MESSAGES")
        db.execSQL("DROP TABLE IF EXISTS $TABLE_CHATS")
        onCreate(db)
    }

    fun rememberChat(chatId: String, peerUsername: String) {
        val values = ContentValues().apply {
            put("chat_id", chatId)
            put("peer_username", peerUsername)
        }
        writableDatabase.insertWithOnConflict(
            TABLE_CHATS, null, values, SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun insertMessage(message: ChatMessage) {
        val values = ContentValues().apply {
            put("id", message.id)
            put("chat_id", message.chatId)
            put("sender", message.sender)
            put("text", message.text)
            put("timestamp", message.timestamp)
            put("is_mine", if (message.isMine) 1 else 0)
        }
        writableDatabase.insertWithOnConflict(
            TABLE_MESSAGES, null, values, SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    /** Permanently removes the message row. Called on both devices so no copy remains anywhere. */
    fun deleteMessage(messageId: String) {
        writableDatabase.delete(TABLE_MESSAGES, "id = ?", arrayOf(messageId))
    }

    fun deleteAllDataForChat(chatId: String) {
        writableDatabase.delete(TABLE_MESSAGES, "chat_id = ?", arrayOf(chatId))
        writableDatabase.delete(TABLE_CHATS, "chat_id = ?", arrayOf(chatId))
    }

    fun wipeEverything() {
        writableDatabase.delete(TABLE_MESSAGES, null, null)
        writableDatabase.delete(TABLE_CHATS, null, null)
    }

    fun getMessages(chatId: String): List<ChatMessage> {
        val result = mutableListOf<ChatMessage>()
        readableDatabase.rawQuery(
            "SELECT id, chat_id, sender, text, timestamp, is_mine FROM $TABLE_MESSAGES WHERE chat_id = ? ORDER BY timestamp ASC",
            arrayOf(chatId)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    ChatMessage(
                        id = cursor.getString(0),
                        chatId = cursor.getString(1),
                        sender = cursor.getString(2),
                        text = cursor.getString(3),
                        timestamp = cursor.getLong(4),
                        isMine = cursor.getInt(5) == 1
                    )
                )
            }
        }
        return result
    }

    fun getLastMessage(chatId: String): ChatMessage? =
        getMessages(chatId).lastOrNull()
}
