package com.example.qevin.data.call

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.view.View
import com.example.qevin.core.call.CallVideoViews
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
import android.media.AudioDeviceCallback
import android.os.Handler
import android.os.Looper
import android.media.AudioAttributes
import android.media.AudioFocusRequest

@Singleton
class WebRtcVoiceEngine @Inject constructor(
    @ApplicationContext private val context: Context
) : VoiceEngine, CallVideoViews {

    private val audio = context.getSystemService(AudioManager::class.java)
    private val _state = MutableStateFlow(MediaState.IDLE)
    override val state: StateFlow<MediaState> = _state.asStateFlow()

    private val _speakerOn = MutableStateFlow(false)
    override val speakerOn: StateFlow<Boolean> = _speakerOn.asStateFlow()

    private var videoCall = false
    /** Null until the person taps the speaker button. */
    private var speakerChoice: Boolean? = null

    // In order of preference.
    private val headsetTypes = listOf(
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_HEARING_AID
    )

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            // A newly connected headset takes over.
            if (added.any { it.isSink && it.type in headsetTypes }) speakerChoice = null
            applyRoute()
        }

        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = applyRoute()
    }

    private var muted = false
    @Volatile
    private var interrupted = false
    private var remoteAudio: AudioTrack? = null

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            // Only temporary interruptions. Playing music must not silence a call.
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> setInterrupted(true)
            AudioManager.AUDIOFOCUS_GAIN -> setInterrupted(false)
        }
    }

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        .setOnAudioFocusChangeListener(focusListener, Handler(Looper.getMainLooper()))
        .build()

    private fun setInterrupted(value: Boolean) {
        if (factory == null || interrupted == value) return
        interrupted = value
        applyMic()
        val remote = synchronized(lock) { remoteAudio }
        remote?.setEnabled(!value)
        if (!value) {
            audio.mode = AudioManager.MODE_IN_COMMUNICATION
            applyRoute()
        }
    }

    private fun applyMic() {
        track?.setEnabled(!muted && !interrupted)
    }

    // Kept for the life of the app, so views and calls can be released in any order.
    private val egl by lazy { EglBase.create() }

    private var factory: PeerConnectionFactory? = null
    private var connection: PeerConnection? = null
    private var source: AudioSource? = null
    private var track: AudioTrack? = null
    private var candidates = Channel<IceData>(Channel.UNLIMITED)

    /** Changes whenever a call starts or closes. */
    private var generation = 0

    private val pendingCandidates = mutableListOf<IceCandidate>()
    private var remoteDescriptionSet = false

    private var camera: CameraVideoCapturer? = null
    private var helper: SurfaceTextureHelper? = null
    private var videoSource: VideoSource? = null
    private var cameraEnabled = true
    private var visible = false
    private var capturing = false
    private var frontCamera = true

    private val lock = Any()
    private var videoTrack: VideoTrack? = null
    private var remoteTrack: VideoTrack? = null
    private var localView: SurfaceViewRenderer? = null
    private var remoteView: SurfaceViewRenderer? = null



    private fun initializeOnce() {
        synchronized(WebRtcVoiceEngine::class.java) {
            if (initialized) return
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(context)
                    .createInitializationOptions()
            )
            // Set only after success, so a failed attempt is tried again.
            initialized = true
        }
    }

    override fun start(video: Boolean) {
        close()
        val callGeneration = synchronized(lock) {
            pendingCandidates.clear()
            remoteDescriptionSet = false
            ++generation
        }
        val callCandidates = Channel<IceData>(Channel.UNLIMITED)
        candidates = callCandidates
        initializeOnce()
        val newFactory = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
            .createPeerConnectionFactory()
        factory = newFactory

        val config = PeerConnection.RTCConfiguration(
            listOf(
                PeerConnection.IceServer.builder("stun:stun.l.google.com:19302")
                    .createIceServer()
            )
        )
        config.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN

        connection = checkNotNull(
            newFactory.createPeerConnection(config, createObserver(callGeneration, callCandidates))
        )
        source = newFactory.createAudioSource(MediaConstraints())
        track = newFactory.createAudioTrack("audio", source)
        connection?.addTrack(track, listOf("call"))

        if (video) startVideo(newFactory)

        audio.mode = AudioManager.MODE_IN_COMMUNICATION
        videoCall = video
        speakerChoice = null
        audio.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
        //---
        muted = false
        interrupted = false
        audio.requestAudioFocus(focusRequest)

        applyRoute()
        _state.value = MediaState.CONNECTING
    }

    private fun startVideo(factory: PeerConnectionFactory) {
        val enumerator = Camera2Enumerator(context)
        val names = enumerator.deviceNames
        val name = names.firstOrNull(enumerator::isFrontFacing) ?: names.firstOrNull() ?: return
        frontCamera = enumerator.isFrontFacing(name)

        val capturer = enumerator.createCapturer(name, null)
        val newHelper = SurfaceTextureHelper.create("capture", egl.eglBaseContext)
        val newSource = factory.createVideoSource(false)
        capturer.initialize(newHelper, context, newSource.capturerObserver)
        val newTrack = factory.createVideoTrack("video", newSource)

        camera = capturer
        helper = newHelper
        videoSource = newSource
        cameraEnabled = true
        synchronized(lock) {
            videoTrack = newTrack
            localView?.let {
                it.setMirror(frontCamera)
                newTrack.addSink(it)
            }
        }
        connection?.addTrack(newTrack, listOf("call"))
        updateCamera()
    }

    // The camera runs only when switched on and the call is on screen.
    private fun updateCamera() {
        val capturer = camera ?: return
        val run = cameraEnabled && visible
        videoTrack?.setEnabled(run)
        if (run && !capturing) {
            capturer.startCapture(CAPTURE_WIDTH, CAPTURE_HEIGHT, CAPTURE_FPS)
            capturing = true
        } else if (!run && capturing) {
            runCatching { capturer.stopCapture() }
            capturing = false
        }
    }

    override fun setCameraEnabled(enabled: Boolean) {
        cameraEnabled = enabled
        updateCamera()
    }

    override fun setVideoVisible(visible: Boolean) {
        this.visible = visible
        updateCamera()
    }

    override fun switchCamera() {
        camera?.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
            override fun onCameraSwitchDone(isFrontCamera: Boolean) {
                frontCamera = isFrontCamera
                localView?.let { view -> view.post { view.setMirror(isFrontCamera) } }
            }

            override fun onCameraSwitchError(error: String?) = Unit
        })
    }

    override fun createView(context: Context, local: Boolean): View {
        val view = SurfaceViewRenderer(context)
       // view.init(egl.eglBaseContext, null)
        view.init(egl.eglBaseContext, object : RendererCommon.RendererEvents {
            override fun onFirstFrameRendered() = Unit
            override fun onFrameResolutionChanged(width: Int, height: Int, rotation: Int) {
                val side = if (local) "local" else "remote"
                android.util.Log.w("QEVIN_TEST", "$side: ${width}x$height")
            }
        })
        view.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
        synchronized(lock) {
            if (local) {
                view.setZOrderMediaOverlay(true)
                view.setMirror(frontCamera)
                localView = view
                videoTrack?.addSink(view)
            } else {
                view.keepScreenOn = true
                remoteView = view
                remoteTrack?.addSink(view)
            }
        }
        return view
    }

    override fun releaseView(view: View) {
        val renderer = view as SurfaceViewRenderer
        synchronized(lock) {
            if (renderer === localView) {
                videoTrack?.removeSink(renderer)
                localView = null
            }
            if (renderer === remoteView) {
                remoteTrack?.removeSink(renderer)
                remoteView = null
            }
        }
        renderer.release()
    }

    override suspend fun createOffer(): String {
        val pc = checkNotNull(connection)
        val description = create { pc.createOffer(it, MediaConstraints()) }
        set { pc.setLocalDescription(it, description) }
        return description.description
    }

    override suspend fun createRestartOffer(): String {
        val pc = checkNotNull(connection)
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true"))
        }
        val description = create { pc.createOffer(it, constraints) }
        set { pc.setLocalDescription(it, description) }
        return description.description
    }

    override suspend fun createAnswer(offer: String): String {
        val pc = checkNotNull(connection)
        set {
            pc.setRemoteDescription(it, SessionDescription(SessionDescription.Type.OFFER, offer))
        }
        flushCandidates(pc)
        val description = create { pc.createAnswer(it, MediaConstraints()) }
        set { pc.setLocalDescription(it, description) }
        return description.description
    }

    override suspend fun acceptAnswer(answer: String) {
        val pc = checkNotNull(connection)
        set {
            pc.setRemoteDescription(it, SessionDescription(SessionDescription.Type.ANSWER, answer))
        }
        flushCandidates(pc)
    }

    override fun addRemoteCandidate(ice: IceData) {
        val candidate = IceCandidate(ice.sdpMid, ice.sdpMLineIndex, ice.candidate)
        val pc = synchronized(lock) {
            val current = connection ?: return
            // Kept for the whole call, for use after a restart.
            pendingCandidates.add(candidate)
            if (!remoteDescriptionSet) return
            current
        }
        pc.addIceCandidate(candidate)
    }

    private fun flushCandidates(pc: PeerConnection) {
        val saved = synchronized(lock) {
            if (connection !== pc) return
            remoteDescriptionSet = true
            pendingCandidates.toList()
        }
        saved.forEach { pc.addIceCandidate(it) }
    }

    override fun localCandidates(): Flow<IceData> = candidates.receiveAsFlow()



    override fun setMuted(muted: Boolean) {
        this.muted = muted
        applyMic()
    }

    override fun setSpeaker(on: Boolean) {
        speakerChoice = on
        applyRoute()
    }

    private fun applyRoute() {
        if (factory == null) return
        val devices = audio.availableCommunicationDevices
        val headset = headsetTypes.firstNotNullOfOrNull { type ->
            devices.firstOrNull { it.type == type }
        }
        val speaker = speakerChoice ?: (videoCall && headset == null)
        val target = if (speaker) {
            devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        } else {
            headset ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
        }
        // A device can disappear between listing and selecting it.
        target?.let { runCatching { audio.setCommunicationDevice(it) } }
        _speakerOn.value = speaker
    }

    override fun close() {
        if (factory == null) return
        candidates.close()

        // Detach views first. The lock is released before anything is disposed.
        val oldVideo: VideoTrack?
        synchronized(lock) {
            generation++
            pendingCandidates.clear()
            remoteDescriptionSet = false
            oldVideo = videoTrack
            localView?.let { oldVideo?.removeSink(it) }
            remoteView?.let {
                remoteTrack?.removeSink(it)
                it.clearImage()
            }
            videoTrack = null
            remoteTrack = null
            remoteAudio = null
        }
        if (capturing) runCatching { camera?.stopCapture() }
        capturing = false
        camera?.dispose()
        connection?.dispose()
        oldVideo?.dispose()
        videoSource?.dispose()
        helper?.dispose()
        track?.dispose()
        source?.dispose()
        factory?.dispose()

        camera = null
        videoSource = null
        helper = null
        connection = null
        track = null
        source = null
        factory = null
        audio.unregisterAudioDeviceCallback(deviceCallback)
        audio.abandonAudioFocusRequest(focusRequest)
        interrupted = false
        audio.clearCommunicationDevice()
        _speakerOn.value = false
        audio.mode = AudioManager.MODE_NORMAL
        _state.value = MediaState.IDLE
    }

    private fun createObserver(
        callGeneration: Int,
        callCandidates: Channel<IceData>
    ): PeerConnection.Observer = object : PeerConnection.Observer {
        override fun onIceCandidate(candidate: IceCandidate) {
            // This channel is closed with its call, so late candidates are dropped.
            callCandidates.trySend(
                IceData(candidate.sdp, candidate.sdpMid, candidate.sdpMLineIndex)
            )
        }

        override fun onTrack(transceiver: RtpTransceiver) {
            val incoming = transceiver.receiver.track() ?: return
            synchronized(lock) {
                if (callGeneration != generation) return
                if (incoming is VideoTrack) {
                    remoteTrack = incoming
                    remoteView?.let { incoming.addSink(it) }
                } else if (incoming is AudioTrack) {
                    remoteAudio = incoming
                }
            }
            if (incoming is AudioTrack) incoming.setEnabled(!interrupted)
        }

        override fun onConnectionChange(newState: PeerConnection.PeerConnectionState) {
            synchronized(lock) {
                if (callGeneration != generation) return
                when (newState) {
                    PeerConnection.PeerConnectionState.CONNECTED ->
                        _state.value = MediaState.CONNECTED
                    PeerConnection.PeerConnectionState.FAILED ->
                        _state.value = MediaState.FAILED
                    PeerConnection.PeerConnectionState.DISCONNECTED ->
                        _state.value = MediaState.RECONNECTING
                    else -> Unit
                }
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


    private companion object {
        const val CAPTURE_WIDTH = 960
        const val CAPTURE_HEIGHT = 540
        const val CAPTURE_FPS = 30

        var initialized = false
    }
}