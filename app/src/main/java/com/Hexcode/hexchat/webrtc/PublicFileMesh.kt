package com.Hexcode.hexchat.webrtc

import android.content.Context
import android.os.Environment
import android.util.Base64
import com.Hexcode.hexchat.data.DepoFile
import com.Hexcode.hexchat.firebase.FirebaseRepository
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.webrtc.IceCandidate
import org.webrtc.SessionDescription
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private const val CHUNK_SIZE = 16 * 1024 // raw bytes per chunk, before base64

/** Keeps a live, fully peer-to-peer "room" for the public depo: while this
 *  device's Genel tab is open, it connects directly to every other phone
 *  that also has it open right now, and can broadcast a file to all of them
 *  at once. Nothing - not the file, not even its name - is ever written to
 *  Firestore or any other server; Firestore is used only to discover who is
 *  currently online and to exchange the handful of WebRTC connection-setup
 *  messages (SDP/ICE). A phone that opens the app later will not see a file
 *  sent before it joined: there is no server copy to catch up from. */
class PublicFileMesh(
    private val context: Context,
    private val myUsername: String,
    private val repository: FirebaseRepository,
    private val scope: CoroutineScope,
    private val onFileReceived: (DepoFile) -> Unit,
    private val onPeerCountChanged: (Int) -> Unit
) {
    // ConcurrentHashMap: mesh links can be added/removed from the presence
    // collector while a broadcast is iterating them from another dispatcher,
    // and chunks can arrive on WebRTC's own callback thread.
    private val links = ConcurrentHashMap<String, MeshLink>()
    private var presenceListenerJob: kotlinx.coroutines.Job? = null
    private var heartbeatJob: kotlinx.coroutines.Job? = null
    private val incoming = ConcurrentHashMap<String, IncomingFile>()

    private class IncomingFile(val name: String, val sender: String, val total: Int, val totalSize: Long) {
        val chunks = ConcurrentHashMap<Int, ByteArray>()
    }

    private inner class MeshLink(val peerUsername: String) {
        val pairId = repository.meshRoomId(myUsername, peerUsername)
        val iAmCaller = myUsername < peerUsername
        private var signalReg: ListenerRegistration? = null
        private var iceReg: ListenerRegistration? = null
        private var remoteSdpApplied = false

        val client = WebRtcClient(context, iAmCaller, object : WebRtcClient.Listener {
            override fun onLocalIceCandidate(candidate: IceCandidate) {
                scope.launch(Dispatchers.IO) {
                    val json = JSONObject().apply {
                        put("sdpMid", candidate.sdpMid)
                        put("sdpMLineIndex", candidate.sdpMLineIndex)
                        put("sdp", candidate.sdp)
                    }
                    repository.addMeshIceCandidate(pairId, if (iAmCaller) "caller" else "callee", json.toString())
                }
            }

            override fun onLocalSdp(sdp: SessionDescription) {
                scope.launch(Dispatchers.IO) {
                    if (iAmCaller) repository.sendMeshOffer(pairId, sdp.description)
                    else repository.sendMeshAnswer(pairId, sdp.description)
                }
            }

            override fun onMessageReceived(text: String) = handleIncoming(text)
            override fun onConnected() {}
            override fun onDisconnected() {}
        })

        fun start() {
            // A pair of usernames always maps to the same room id, so a room
            // from a previous session (now disconnected) could still have an
            // old offer/answer sitting in it. The caller side always wipes it
            // first so a fresh connection never reads stale signaling data.
            if (iAmCaller) {
                scope.launch(Dispatchers.IO) {
                    repository.clearMeshRoom(pairId)
                    withContext(Dispatchers.Main) { registerAndMaybeOffer() }
                }
            } else {
                registerAndMaybeOffer()
            }
        }

        private fun registerAndMaybeOffer() {
            signalReg = repository.observeMeshSignal(
                pairId,
                onOffer = { offer ->
                    if (!iAmCaller && !remoteSdpApplied) {
                        remoteSdpApplied = true
                        client.setRemoteOffer(offer)
                        client.createAnswer()
                    }
                },
                onAnswer = { answer ->
                    if (iAmCaller && !remoteSdpApplied) {
                        remoteSdpApplied = true
                        client.setRemoteAnswer(answer)
                    }
                }
            )
            val remoteWho = if (iAmCaller) "callee" else "caller"
            iceReg = repository.observeMeshIceCandidates(pairId, remoteWho) { candidateJson ->
                val obj = JSONObject(candidateJson)
                client.addRemoteIceCandidate(
                    IceCandidate(obj.getString("sdpMid"), obj.getInt("sdpMLineIndex"), obj.getString("sdp"))
                )
            }
            if (iAmCaller) client.createOffer()
        }

        fun close() {
            signalReg?.remove()
            iceReg?.remove()
            client.close()
            scope.launch(Dispatchers.IO) { repository.clearMeshRoom(pairId) }
        }
    }

    fun start() {
        heartbeatJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                repository.heartbeatPresence(myUsername)
                delay(20_000)
            }
        }
        presenceListenerJob = scope.launch(Dispatchers.Main) {
            repository.observeOnlinePeers(myUsername).collect { onlinePeers ->
                val wanted = onlinePeers.toSet()
                // Drop links to peers who went offline.
                links.keys.filterNot { it in wanted }.forEach { gone ->
                    links.remove(gone)?.close()
                }
                // Open links to newly-online peers.
                wanted.filterNot { links.containsKey(it) }.forEach { peer ->
                    val link = MeshLink(peer)
                    links[peer] = link
                    link.start()
                }
                onPeerCountChanged(links.size)
            }
        }
    }

    private fun handleIncoming(raw: String) {
        // Runs on WebRTC's own callback thread, outside any coroutine, so a
        // malformed or unexpected message must never be allowed to throw
        // past this point - that would crash the whole app, not just this link.
        try {
            handleIncomingUnsafe(raw)
        } catch (e: Exception) {
            android.util.Log.w("HexchatDepo", "Bad depo message, ignoring: ${e.message}")
        }
    }

    private fun handleIncomingUnsafe(raw: String) {
        val obj = JSONObject(raw)
        if (obj.optString("type") != "depo-chunk") return
        val fileId = obj.getString("id")
        val index = obj.getInt("index")
        val total = obj.getInt("total")
        val bytes = Base64.decode(obj.getString("data"), Base64.NO_WRAP)

        val incomingFile = incoming.getOrPut(fileId) {
            IncomingFile(obj.getString("name"), obj.getString("sender"), total, obj.getLong("size"))
        }
        incomingFile.chunks[index] = bytes

        if (incomingFile.chunks.size == incomingFile.total) {
            incoming.remove(fileId)
            scope.launch(Dispatchers.IO) {
                val full = ByteArray(incomingFile.totalSize.toInt())
                var offset = 0
                for (i in 0 until incomingFile.total) {
                    val chunk = incomingFile.chunks[i] ?: continue
                    chunk.copyInto(full, offset)
                    offset += chunk.size
                }
                val savedPath = saveToDownloads(incomingFile.name, full)
                withContext(Dispatchers.Main) {
                    onFileReceived(
                        DepoFile(
                            id = fileId,
                            fileName = incomingFile.name,
                            sender = incomingFile.sender,
                            sizeBytes = incomingFile.totalSize,
                            timestamp = System.currentTimeMillis(),
                            isMine = false,
                            localUri = savedPath
                        )
                    )
                }
            }
        }
    }

    private fun saveToDownloads(fileName: String, bytes: ByteArray): String {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        if (!dir.exists()) dir.mkdirs()
        var target = File(dir, fileName)
        if (target.exists()) {
            val dot = fileName.lastIndexOf('.')
            val stamp = System.currentTimeMillis()
            target = if (dot > 0) {
                File(dir, "${fileName.substring(0, dot)}_$stamp${fileName.substring(dot)}")
            } else {
                File(dir, "${fileName}_$stamp")
            }
        }
        target.writeBytes(bytes)
        return target.absolutePath
    }

    /** Sends the file directly to every peer currently connected in the mesh.
     *  Returns a DepoFile the caller can add to its own local list right away. */
    fun broadcastFile(fileName: String, bytes: ByteArray): DepoFile {
        val fileId = UUID.randomUUID().toString()
        val total = ((bytes.size + CHUNK_SIZE - 1) / CHUNK_SIZE).coerceAtLeast(1)
        scope.launch(Dispatchers.IO) {
            for (i in 0 until total) {
                val start = i * CHUNK_SIZE
                val end = minOf(start + CHUNK_SIZE, bytes.size)
                val chunk = bytes.copyOfRange(start, end)
                val json = JSONObject().apply {
                    put("type", "depo-chunk")
                    put("id", fileId)
                    put("sender", myUsername)
                    put("name", fileName)
                    put("index", i)
                    put("total", total)
                    put("size", bytes.size)
                    put("data", Base64.encodeToString(chunk, Base64.NO_WRAP))
                }
                val text = json.toString()
                links.values.forEach { it.client.sendText(text) }
            }
        }
        return DepoFile(
            id = fileId,
            fileName = fileName,
            sender = myUsername,
            sizeBytes = bytes.size.toLong(),
            timestamp = System.currentTimeMillis(),
            isMine = true,
            localUri = null
        )
    }

    fun stop() {
        heartbeatJob?.cancel()
        presenceListenerJob?.cancel()
        links.values.forEach { it.close() }
        links.clear()
        scope.launch(Dispatchers.IO) { repository.leavePresence(myUsername) }
    }
}
