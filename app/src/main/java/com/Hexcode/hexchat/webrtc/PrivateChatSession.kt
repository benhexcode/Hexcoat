package com.Hexcode.hexchat.webrtc

import android.content.Context
import com.Hexcode.hexchat.data.ChatMessage
import com.Hexcode.hexchat.data.MessageDatabase
import com.Hexcode.hexchat.firebase.FirebaseRepository
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.webrtc.IceCandidate
import org.webrtc.SessionDescription
import java.util.UUID

enum class ConnectionState { CONNECTING, CONNECTED, DISCONNECTED }

/** Ties the signaling (Firestore, connection setup only) and the data channel
 *  (WebRTC, the actual message traffic) together into one private 1:1 session.
 *  Everything exchanged after "connected" goes peer-to-peer and is written only
 *  to the local database - see MessageDatabase. */
class PrivateChatSession(
    context: Context,
    private val chatId: String,
    private val myUsername: String,
    private val peerUsername: String,
    private val iAmCaller: Boolean,
    private val repository: FirebaseRepository,
    private val database: MessageDatabase,
    private val scope: CoroutineScope,
    private val onMessage: (ChatMessage) -> Unit,
    private val onMessageDeleted: (String) -> Unit,
    private val onStateChanged: (ConnectionState) -> Unit
) {
    private var signalListener: ListenerRegistration? = null
    private var callerCandListener: ListenerRegistration? = null
    private var calleeCandListener: ListenerRegistration? = null
    private var remoteSdpApplied = false

    private val client = WebRtcClient(context, iAmCaller, object : WebRtcClient.Listener {
        override fun onLocalIceCandidate(candidate: IceCandidate) {
            scope.launch(Dispatchers.IO) {
                val json = JSONObject().apply {
                    put("sdpMid", candidate.sdpMid)
                    put("sdpMLineIndex", candidate.sdpMLineIndex)
                    put("sdp", candidate.sdp)
                }
                repository.addIceCandidate(chatId, if (iAmCaller) "caller" else "callee", json.toString())
            }
        }

        override fun onLocalSdp(sdp: SessionDescription) {
            scope.launch(Dispatchers.IO) {
                if (iAmCaller) repository.sendOffer(chatId, sdp.description)
                else repository.sendAnswer(chatId, sdp.description)
            }
        }

        override fun onMessageReceived(text: String) {
            handleIncoming(text)
        }

        override fun onConnected() {
            onStateChanged(ConnectionState.CONNECTED)
        }

        override fun onDisconnected() {
            onStateChanged(ConnectionState.DISCONNECTED)
        }
    })

    fun start() {
        onStateChanged(ConnectionState.CONNECTING)
        database.rememberChat(chatId, peerUsername)

        signalListener = repository.observeSignal(
            chatId,
            onOffer = { offerSdp ->
                if (!iAmCaller && !remoteSdpApplied) {
                    remoteSdpApplied = true
                    client.setRemoteOffer(offerSdp)
                    client.createAnswer()
                }
            },
            onAnswer = { answerSdp ->
                if (iAmCaller && !remoteSdpApplied) {
                    remoteSdpApplied = true
                    client.setRemoteAnswer(answerSdp)
                }
            }
        )

        val remoteWho = if (iAmCaller) "callee" else "caller"
        val reg = repository.observeIceCandidates(chatId, remoteWho) { candidateJson ->
            val obj = JSONObject(candidateJson)
            val candidate = IceCandidate(
                obj.getString("sdpMid"),
                obj.getInt("sdpMLineIndex"),
                obj.getString("sdp")
            )
            client.addRemoteIceCandidate(candidate)
        }
        if (iAmCaller) callerCandListener = reg else calleeCandListener = reg

        if (iAmCaller) {
            client.createOffer()
        }
    }

    private fun handleIncoming(raw: String) {
        // Runs on WebRTC's own callback thread, outside any coroutine, so a
        // malformed message must never throw past this point.
        try {
            handleIncomingUnsafe(raw)
        } catch (e: Exception) {
            android.util.Log.w("HexchatChat", "Bad chat message, ignoring: ${e.message}")
        }
    }

    private fun handleIncomingUnsafe(raw: String) {
        val obj = JSONObject(raw)
        when (obj.optString("type")) {
            "msg" -> {
                val message = ChatMessage(
                    id = obj.getString("id"),
                    chatId = chatId,
                    sender = obj.getString("sender"),
                    text = obj.getString("text"),
                    timestamp = obj.getLong("ts"),
                    isMine = false
                )
                database.insertMessage(message)
                onMessage(message)
            }
            "delete" -> {
                val id = obj.getString("id")
                database.deleteMessage(id)
                onMessageDeleted(id)
            }
        }
    }

    fun sendText(text: String) {
        val id = UUID.randomUUID().toString()
        val timestamp = System.currentTimeMillis()
        val message = ChatMessage(id, chatId, myUsername, text, timestamp, isMine = true)
        database.insertMessage(message)
        onMessage(message)
        val json = JSONObject().apply {
            put("type", "msg")
            put("id", id)
            put("sender", myUsername)
            put("text", text)
            put("ts", timestamp)
        }
        client.sendText(json.toString())
    }

    /** Deletes a message on this device and tells the peer to delete it too -
     *  mutual, immediate, and nothing was ever stored anywhere else to begin with. */
    fun deleteMessage(messageId: String) {
        database.deleteMessage(messageId)
        onMessageDeleted(messageId)
        val json = JSONObject().apply {
            put("type", "delete")
            put("id", messageId)
        }
        client.sendText(json.toString())
    }

    fun stop() {
        signalListener?.remove()
        callerCandListener?.remove()
        calleeCandListener?.remove()
        client.close()
    }
}
