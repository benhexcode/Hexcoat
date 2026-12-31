package com.Hexcode.hexchat.firebase

import android.util.Log
import com.Hexcode.hexchat.data.ChatRequestStatus
import com.Hexcode.hexchat.data.PrivateChat
import com.Hexcode.hexchat.data.PublicMessage
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.UUID

/** A Firestore write/read used only for signaling or presence (never for
 *  message or file content) should never be able to crash the app: a denied
 *  permission, a dropped connection or a stale document is just a connection
 *  that doesn't happen this time, not a reason to bring the whole app down.
 *  This swallows the failure (logging it) instead of letting it propagate
 *  as an uncaught exception on whatever coroutine called it. */
private suspend fun safeFirestoreCall(what: String, block: suspend () -> Unit) {
    try {
        block()
    } catch (e: Exception) {
        Log.w("HexchatFirebase", "$what failed, ignoring: ${e.message}")
    }
}

/** Everything that talks to Firebase. Firestore is used only for:
 *   1) the public chat's small text messages (openly visible, by design),
 *   2) a tiny "who's online right now" presence list, and
 *   3) the handful of coordination documents (SDP offer/answer, ICE
 *      candidates) two phones exchange to find each other and open a direct
 *      WebRTC connection.
 *  Private messages and every depo file travel only over that direct
 *  connection, device to device - never through this file, never stored
 *  anywhere on a server. */
class FirebaseRepository {

    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()

    suspend fun ensureSignedIn() {
        if (auth.currentUser == null) {
            auth.signInAnonymously().await()
        }
    }

    // ---------- Public chat (the only thing that is genuinely server-stored) ----------

    private val publicMessagesRef = db.collection("public_chat")

    fun observePublicMessages(): Flow<List<PublicMessage>> = callbackFlow {
        val registration = publicMessagesRef
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, _ ->
                val messages = snapshot?.documents?.mapNotNull { doc ->
                    val username = doc.getString("username") ?: return@mapNotNull null
                    val text = doc.getString("text") ?: return@mapNotNull null
                    val timestamp = doc.getLong("timestamp") ?: 0L
                    PublicMessage(doc.id, username, text, timestamp)
                } ?: emptyList()
                trySend(messages)
            }
        awaitClose { registration.remove() }
    }

    suspend fun sendPublicMessage(username: String, text: String) {
        val data = mapOf(
            "username" to username,
            "text" to text,
            "timestamp" to System.currentTimeMillis()
        )
        publicMessagesRef.add(data).await()
    }

    // ---------- "Who's in the Genel tab right now" presence ----------
    // Only a username and a heartbeat timestamp - used purely so two online
    // phones can discover each other and connect directly. Removed the moment
    // you leave the tab or close the app.

    private val presenceRef = db.collection("public_presence")
    private val presenceStaleMs = 45_000L

    suspend fun heartbeatPresence(username: String) = safeFirestoreCall("heartbeatPresence") {
        presenceRef.document(username).set(
            mapOf("lastSeen" to System.currentTimeMillis()),
            SetOptions.merge()
        ).await()
    }

    suspend fun leavePresence(username: String) = safeFirestoreCall("leavePresence") {
        presenceRef.document(username).delete().await()
    }

    /** Other usernames currently online in the Genel tab (self excluded, stale entries dropped). */
    fun observeOnlinePeers(myUsername: String): Flow<List<String>> = callbackFlow {
        val registration = presenceRef.addSnapshotListener { snapshot, _ ->
            val now = System.currentTimeMillis()
            val peers = snapshot?.documents?.mapNotNull { doc ->
                val lastSeen = doc.getLong("lastSeen") ?: return@mapNotNull null
                if (doc.id != myUsername && now - lastSeen < presenceStaleMs) doc.id else null
            } ?: emptyList()
            trySend(peers)
        }
        awaitClose { registration.remove() }
    }

    // ---------- Private chat requests ----------

    private val chatsRef = db.collection("chats")

    private fun pairId(a: String, b: String) = listOf(a, b).sorted().joinToString("__")

    /** Sends a request to start a private chat. Nothing happens until the other
     *  person explicitly accepts it. */
    suspend fun sendChatRequest(myUsername: String, peerUsername: String): String {
        val chatId = "${pairId(myUsername, peerUsername)}__${UUID.randomUUID().toString().take(8)}"
        chatsRef.document(chatId).set(
            mapOf(
                "participants" to listOf(myUsername, peerUsername),
                "initiator" to myUsername,
                "receiver" to peerUsername,
                "status" to ChatRequestStatus.PENDING.name,
                "createdAt" to System.currentTimeMillis()
            )
        ).await()
        return chatId
    }

    suspend fun respondToChatRequest(chatId: String, accept: Boolean) {
        chatsRef.document(chatId).update(
            "status",
            if (accept) ChatRequestStatus.ACCEPTED.name else ChatRequestStatus.DECLINED.name
        ).await()
    }

    /** All chats (pending, accepted or declined) that involve this username. */
    fun observeMyChats(myUsername: String): Flow<List<PrivateChat>> = callbackFlow {
        val registration = chatsRef
            .whereArrayContains("participants", myUsername)
            .addSnapshotListener { snapshot, _ ->
                val chats = snapshot?.documents?.mapNotNull { doc ->
                    val participants = doc.get("participants") as? List<*> ?: return@mapNotNull null
                    val initiator = doc.getString("initiator") ?: return@mapNotNull null
                    val statusStr = doc.getString("status") ?: return@mapNotNull null
                    val peer = participants.map { it.toString() }.firstOrNull { it != myUsername }
                        ?: return@mapNotNull null
                    PrivateChat(
                        chatId = doc.id,
                        peerUsername = peer,
                        status = ChatRequestStatus.valueOf(statusStr),
                        iInitiated = initiator == myUsername
                    )
                } ?: emptyList()
                trySend(chats)
            }
        awaitClose { registration.remove() }
    }

    /** A chat is deleted from Firestore entirely once both sides are done with it;
     *  it only ever held the request/acceptance state, never message content. */
    suspend fun deleteChatRequestRecord(chatId: String) {
        chatsRef.document(chatId).delete().await()
        chatsRef.document(chatId).collection("signal").get().await().documents.forEach {
            it.reference.delete()
        }
    }

    // ---------- WebRTC signaling - shared plumbing ----------
    // Used two ways: (a) one-to-one private chats, under /chats/{chatId}; and
    // (b) the public depo mesh, one small room per pair of currently-online
    // usernames under /public_mesh/{pairId}. Either way this never carries
    // message or file content - only the handshake needed to open a direct
    // connection.

    private fun signalDoc(root: DocumentReference) = root.collection("signal").document("sdp")
    private fun candidatesCollection(root: DocumentReference, who: String) =
        signalDoc(root).collection(who)

    private suspend fun sendOfferTo(root: DocumentReference, sdp: String) = safeFirestoreCall("sendOffer") {
        signalDoc(root).set(mapOf("offer" to sdp), SetOptions.merge()).await()
    }

    private suspend fun sendAnswerTo(root: DocumentReference, sdp: String) = safeFirestoreCall("sendAnswer") {
        signalDoc(root).set(mapOf("answer" to sdp), SetOptions.merge()).await()
    }

    private fun observeSignalOf(root: DocumentReference, onOffer: (String) -> Unit, onAnswer: (String) -> Unit): ListenerRegistration {
        return signalDoc(root).addSnapshotListener { snapshot, _ ->
            val offer = snapshot?.getString("offer")
            val answer = snapshot?.getString("answer")
            if (offer != null) onOffer(offer)
            if (answer != null) onAnswer(answer)
        }
    }

    private suspend fun addIceCandidateTo(root: DocumentReference, who: String, candidate: String) =
        safeFirestoreCall("addIceCandidate") {
            candidatesCollection(root, who).add(mapOf("candidate" to candidate)).await()
        }

    private fun observeIceCandidatesOf(root: DocumentReference, who: String, onCandidate: (String) -> Unit): ListenerRegistration {
        return candidatesCollection(root, who).addSnapshotListener { snapshot, _ ->
            snapshot?.documentChanges?.forEach { change ->
                if (change.type == com.google.firebase.firestore.DocumentChange.Type.ADDED) {
                    change.document.getString("candidate")?.let(onCandidate)
                }
            }
        }
    }

    // -- private-chat signaling --
    suspend fun sendOffer(chatId: String, sdp: String) = sendOfferTo(chatsRef.document(chatId), sdp)
    suspend fun sendAnswer(chatId: String, sdp: String) = sendAnswerTo(chatsRef.document(chatId), sdp)
    fun observeSignal(chatId: String, onOffer: (String) -> Unit, onAnswer: (String) -> Unit) =
        observeSignalOf(chatsRef.document(chatId), onOffer, onAnswer)
    suspend fun addIceCandidate(chatId: String, who: String, candidate: String) =
        addIceCandidateTo(chatsRef.document(chatId), who, candidate)
    fun observeIceCandidates(chatId: String, who: String, onCandidate: (String) -> Unit) =
        observeIceCandidatesOf(chatsRef.document(chatId), who, onCandidate)

    // -- public-mesh signaling (one small room per currently-online pair) --
    private val publicMeshRef = db.collection("public_mesh")

    fun meshRoomId(a: String, b: String) = pairId(a, b)
    suspend fun sendMeshOffer(pairId: String, sdp: String) = sendOfferTo(publicMeshRef.document(pairId), sdp)
    suspend fun sendMeshAnswer(pairId: String, sdp: String) = sendAnswerTo(publicMeshRef.document(pairId), sdp)
    fun observeMeshSignal(pairId: String, onOffer: (String) -> Unit, onAnswer: (String) -> Unit) =
        observeSignalOf(publicMeshRef.document(pairId), onOffer, onAnswer)
    suspend fun addMeshIceCandidate(pairId: String, who: String, candidate: String) =
        addIceCandidateTo(publicMeshRef.document(pairId), who, candidate)
    fun observeMeshIceCandidates(pairId: String, who: String, onCandidate: (String) -> Unit) =
        observeIceCandidatesOf(publicMeshRef.document(pairId), who, onCandidate)

    /** Call when a mesh link closes so the tiny handshake room doesn't linger. */
    suspend fun clearMeshRoom(pairId: String) = safeFirestoreCall("clearMeshRoom") {
        val sdpDoc = publicMeshRef.document(pairId).collection("signal").document("sdp")
        sdpDoc.collection("caller").get().await().documents.forEach { it.reference.delete() }
        sdpDoc.collection("callee").get().await().documents.forEach { it.reference.delete() }
        sdpDoc.delete().await()
        publicMeshRef.document(pairId).delete().await()
    }
}
