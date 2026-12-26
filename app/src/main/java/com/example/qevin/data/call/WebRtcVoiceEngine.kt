package com.example.qevin.data.call


import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import com.example.qevin.domain.repository.IceData
import com.example.qevin.domain.repository.MediaState
import com.example.qevin.domain.repository.VoiceEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import org.webrtc.*
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Singleton
class WebRtcVoiceEngine @Inject constructor(
    @ApplicationContext private val context: Context
) : VoiceEngine {

    private val audio = context.getSystemService(AudioManager::class.java)
    private val _state = MutableStateFlow(MediaState.IDLE)
    override val state: StateFlow<MediaState> = _state.asStateFlow()

    private var factory: PeerConnectionFactory? = null
    private var connection: PeerConnection? = null
    private var source: AudioSource? = null
    private var track: AudioTrack? = null
    private var candidates = Channel<IceData>(Channel.UNLIMITED)

    override fun start() {
        close()
        candidates = Channel(Channel.UNLIMITED)
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(context)
                .createInitializationOptions()
        )
        val newFactory = PeerConnectionFactory.builder().createPeerConnectionFactory()
        factory = newFactory

        val config = PeerConnection.RTCConfiguration(
            listOf(
                PeerConnection.IceServer.builder("stun:stun.l.google.com:19302")
                    .createIceServer()
            )
        )
        config.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN

        connection = checkNotNull(newFactory.createPeerConnection(config, observer))
        source = newFactory.createAudioSource(MediaConstraints())
        track = newFactory.createAudioTrack("audio", source)
        connection?.addTrack(track, listOf("call"))

        audio.mode = AudioManager.MODE_IN_COMMUNICATION
        _state.value = MediaState.CONNECTING
    }

    override suspend fun createOffer(): String {
        val pc = checkNotNull(connection)
        val description = create { pc.createOffer(it, MediaConstraints()) }
        set { pc.setLocalDescription(it, description) }
        return description.description
    }

    override suspend fun createAnswer(offer: String): String {
        val pc = checkNotNull(connection)
        set {
            pc.setRemoteDescription(it, SessionDescription(SessionDescription.Type.OFFER, offer))
        }
        val description = create { pc.createAnswer(it, MediaConstraints()) }
        set { pc.setLocalDescription(it, description) }
        return description.description
    }

    override suspend fun acceptAnswer(answer: String) {
        val pc = checkNotNull(connection)
        set {
            pc.setRemoteDescription(it, SessionDescription(SessionDescription.Type.ANSWER, answer))
        }
    }

    override fun localCandidates(): Flow<IceData> = candidates.receiveAsFlow()

    override fun addRemoteCandidate(ice: IceData) {
        connection?.addIceCandidate(IceCandidate(ice.sdpMid, ice.sdpMLineIndex, ice.candidate))
    }

    override fun setMuted(muted: Boolean) {
        track?.setEnabled(!muted)
    }

    override fun setSpeaker(on: Boolean) {
        if (on) {
            audio.availableCommunicationDevices
                .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                ?.let { audio.setCommunicationDevice(it) }
        } else {
            audio.clearCommunicationDevice()
        }
    }

    override fun close() {
        if (factory == null) return
        candidates.close()
        connection?.dispose()
        track?.dispose()
        source?.dispose()
        factory?.dispose()
        connection = null
        track = null
        source = null
        factory = null
        audio.clearCommunicationDevice()
        audio.mode = AudioManager.MODE_NORMAL
        _state.value = MediaState.IDLE
    }

    private val observer = object : PeerConnection.Observer {
        override fun onIceCandidate(candidate: IceCandidate) {
            candidates.trySend(
                IceData(candidate.sdp, candidate.sdpMid, candidate.sdpMLineIndex)
            )
        }

        override fun onConnectionChange(newState: PeerConnection.PeerConnectionState) {
            when (newState) {
                PeerConnection.PeerConnectionState.CONNECTED ->
                    _state.value = MediaState.CONNECTED
                PeerConnection.PeerConnectionState.FAILED ->
                    _state.value = MediaState.FAILED
                else -> Unit
            }
        }

        override fun onSignalingChange(state: PeerConnection.SignalingState) = Unit
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) = Unit
        override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) = Unit
        override fun onIceCandidatesRemoved(removed: Array<out IceCandidate>) = Unit
        override fun onAddStream(stream: MediaStream) = Unit
        override fun onRemoveStream(stream: MediaStream) = Unit
        override fun onDataChannel(channel: DataChannel) = Unit
        override fun onRenegotiationNeeded() = Unit
    }

    private suspend fun create(block: (SdpObserver) -> Unit): SessionDescription =
        suspendCancellableCoroutine { continuation ->
            block(object : SdpObserver {
                override fun onCreateSuccess(description: SessionDescription) =
                    continuation.resume(description)
                override fun onCreateFailure(error: String?) =
                    continuation.resumeWithException(IllegalStateException("SDP create"))
                override fun onSetSuccess() = Unit
                override fun onSetFailure(error: String?) = Unit
            })
        }

    private suspend fun set(block: (SdpObserver) -> Unit): Unit =
        suspendCancellableCoroutine { continuation ->
            block(object : SdpObserver {
                override fun onSetSuccess() = continuation.resume(Unit)
                override fun onSetFailure(error: String?) =
                    continuation.resumeWithException(IllegalStateException("SDP set"))
                override fun onCreateSuccess(description: SessionDescription) = Unit
                override fun onCreateFailure(error: String?) = Unit
            })
        }
}