package com.Hexcode.hexchat.data

/** A single chat message. Private-chat messages never leave the two devices involved:
 *  they travel over the WebRTC data channel and are stored only in the local database. */
data class ChatMessage(
    val id: String,
    val chatId: String,
    val sender: String,
    val text: String,
    val timestamp: Long,
    val isMine: Boolean
)

enum class ChatRequestStatus { PENDING, ACCEPTED, DECLINED }

/** Metadata about a private chat. The two usernames and the accept/decline status
 *  live in Firestore so both phones can find each other; message bodies do not. */
data class PrivateChat(
    val chatId: String,
    val peerUsername: String,
    val status: ChatRequestStatus,
    val iInitiated: Boolean,
    val lastMessagePreview: String = "",
    val lastMessageAt: Long = 0L
)

data class PublicMessage(
    val id: String,
    val username: String,
    val text: String,
    val timestamp: Long
)

/** A file shared in the live public depo. Nothing here is ever written to a
 *  server: it only exists in the memory of devices that were online (in the
 *  Genel tab) at the moment it was sent. [localUri] points at the copy that
 *  actually sits on this device - either the file the user picked themselves,
 *  or the copy just received and saved locally. */
data class DepoFile(
    val id: String,
    val fileName: String,
    val sender: String,
    val sizeBytes: Long,
    val timestamp: Long,
    val isMine: Boolean,
    val localUri: String?
)
