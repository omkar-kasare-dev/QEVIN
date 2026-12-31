package com.example.qevin.presentation.call

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.qevin.core.call.CallVideoViews
import com.example.qevin.domain.model.ConversationIds
import com.example.qevin.domain.repository.*
import com.google.firebase.firestore.FirebaseFirestoreException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlinx.coroutines.coroutineScope
import android.os.SystemClock

data class DialRequest(val conversationId: String, val video: Boolean)
data class CallUi(val call: CallSession, val incoming: Boolean, val name: String)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CallViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val calls: CallSignalingRepository,
    private val profiles: ProfileRepository,
    private val engine: VoiceEngine,
    private val alerts: CallAlerts,
    val videoViews: CallVideoViews
) : ViewModel() {

    private val activeId = MutableStateFlow<String?>(null)

    /** Calls closed on this phone, even if the server doesn't know yet. */
    private val dismissed = MutableStateFlow(emptySet<String>())
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val events = _events.asSharedFlow()

    /** A chat the person wants to call, waiting for microphone permission. */
    private val _dialRequest = MutableStateFlow<DialRequest?>(null)
    val dialRequest = _dialRequest.asStateFlow()
    private val _cameraOn = MutableStateFlow(true)
    val cameraOn = _cameraOn.asStateFlow()

    private val _muted = MutableStateFlow(false)
    val muted = _muted.asStateFlow()
    val speaker = engine.speakerOn
    val media = engine.state

    private val _duration = MutableStateFlow(0L)
    val duration = _duration.asStateFlow()
    private var timerJob: Job? = null

    val signedIn = auth.currentUser
        .map { it != null }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private var setupJob: Job? = null
    private var sendJob: Job? = null
    private var receiveJob: Job? = null

    private var restartJob: Job? = null
    private var timeoutJob: Job? = null
    private var busy = false
    private var answerApplied = false
    /** A hung-up call the server hasn't confirmed yet. */
    private var hasConnected = false
    private var unsavedEnd: String? = null

    val state: StateFlow<CallUi?> = auth.currentUser
        .map { it?.id }
        .distinctUntilChanged()
        .flatMapLatest { uid ->
            if (uid == null) {
                activeId.value = null
                _dialRequest.value = null
                release()
                flowOf(null)
            } else {
                observeFor(uid)
            }
        }
        // Eager: hang-ups are noticed even while the screen is locked.
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)


    init {
        viewModelScope.launch { state.collect { it?.let(::applyAnswer) } }
        viewModelScope.launch {
            engine.state
                .onEach {
                    if (it == MediaState.CONNECTED) {
                        hasConnected = true
                        startTimer()
                    }
                }
                .map { it == MediaState.RECONNECTING || it == MediaState.FAILED }
                .distinctUntilChanged()
                .collectLatest { broken ->
                    // A recovery cancels the wait below.
                    if (!broken) return@collectLatest
                    val dropped = hasConnected
                    if (dropped) delay(RECONNECT_GRACE_MS)
                    val id = activeId.value ?: return@collectLatest
                    _events.tryEmit(
                        if (dropped) "The connection was lost."
                        else "Couldn't connect the call on this network."
                    )
                    hangUp(id)
                }
        }

        viewModelScope.launch {
            state.collect { ui ->
                val phase = when {
                    ui == null -> CallPhase.NONE
                    ui.call.status == "accepted" -> CallPhase.ACTIVE
                    ui.incoming -> CallPhase.INCOMING
                    else -> CallPhase.OUTGOING
                }
                alerts.show(phase, ui?.name.orEmpty(), ui?.call?.video == true)
            }
        }
        viewModelScope.launch {
            alerts.hangUpRequests.collect { activeId.value?.let(::hangUp) }
        }

        viewModelScope.launch {
            alerts.declineRequests.collect {
                val ui = state.value ?: return@collect
                if (ui.incoming && ui.call.status == "ringing") decline(ui.call.id)
            }
        }
    }



    private fun observeFor(uid: String): Flow<CallUi?> {
        val active = activeId.flatMapLatest { id ->
            if (id == null) flowOf(null) else calls.observe(id).onEach { call ->
                if (call == null || call.status == "ended" || call.status == "declined") {
                    activeId.value = null
                    release()
                    _events.tryEmit(
                        if (call?.status == "declined") "Call declined." else "Call ended."
                    )
                }
            }.map { call -> call?.takeIf { it.status == "ringing" || it.status == "accepted" } }
        }

        return combine(active, incomingCalls(uid), dismissed) { current, incoming, hidden ->
            current?.takeIf { (it.callerId == uid || it.calleeId == uid) && it.id !in hidden }
                ?: incoming?.takeIf { it.id !in hidden }
        }
            .flatMapLatest { call ->
                if (call == null) {
                    flowOf(null)
                } else {
                    val incoming = call.calleeId == uid
                    val other = if (incoming) call.callerId else call.calleeId
                    profiles.observeParticipantProfiles(setOf(other))
                        .map { it[other]?.displayName.orEmpty() }
                        .onStart { emit("") }
                        .map { CallUi(call, incoming, it.ifBlank { "QEVIN user" }) }
                }
            }
            .retryWhen { cause, attempt ->
                log("Listener", cause)
                // The last call state stays on screen while waiting.
                delay(((attempt + 1) * 2_000L).coerceAtMost(30_000L))
                true
            }
    }

    // A ringing call expires even if the caller's phone never says so.
    private fun incomingCalls(uid: String): Flow<CallSession?> =
        calls.observeIncoming(uid).transformLatest { call ->
            emit(call)
            if (call != null) {
                val left = (call.createdAt + 60_000L - calls.serverNow())
                    .coerceIn(5_000L, 60_000L)
                delay(left)
                // Not if it was answered on this phone.
                if (activeId.value != call.id) {
                    emit(null)
                    update(call.id, "ended")
                }
            }
        }

    fun startCall(conversationId: String, video: Boolean = false) {

        if (!busy && activeId.value == null) {
            _dialRequest.value = DialRequest(conversationId, video)
        }
    }

    fun toggleCamera() {
        _cameraOn.value = !_cameraOn.value
        engine.setCameraEnabled(_cameraOn.value)
    }

    fun switchCamera() = engine.switchCamera()

    fun setVideoVisible(visible: Boolean) = engine.setVideoVisible(visible)

    private fun startMedia(video: Boolean) = engine.start(video)

    fun cancelDial() {
        _dialRequest.value = null
    }

    fun dial() {
        // Takes the request and clears it, so it can only be used once.
        val request = _dialRequest.getAndUpdate { null } ?: return
        if (busy || activeId.value != null) return
        busy = true

        setupJob = viewModelScope.launch {
            try {
                val uid = auth.currentUser.first()?.id ?: return@launch
                val other = ConversationIds.otherParticipant(request.conversationId, uid)
                if (other == null) {
                    _events.tryEmit("Calls work in one-to-one chats only.")
                    return@launch
                }
                startMedia(request.video)
                val offer = engine.createOffer()
                val id = calls.start(uid, other, offer, request.video)
                activeId.value = id
                sendCandidates(id, uid)

                timeoutJob = viewModelScope.launch {
                    delay(45_000L)
                    // No server read, so this can't fail when the network does.
                    if (activeId.value == id && !answerApplied) hangUp(id)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("Start", e)
                release()
                val refused = (e as? FirebaseFirestoreException)?.code ==
                        FirebaseFirestoreException.Code.PERMISSION_DENIED
                _events.tryEmit(
                    if (refused) "You can't call right now. Send a message first, or wait 30 seconds."
                    else "Couldn't start the call."
                )
            } finally {
                busy = false
            }
        }
    }

    fun accept() {
        val call = state.value?.call ?: return
        val offer = call.offer ?: return
        if (busy) return
        busy = true
        activeId.value = call.id

        setupJob = viewModelScope.launch {
            try {
                startMedia(call.video)
                calls.accept(call.id, engine.createAnswer(offer))
                sendCandidates(call.id, call.calleeId)
                receiveJob = viewModelScope.launch { receiveCandidates(call.id, call.calleeId) }
                restartJob = viewModelScope.launch { answerRestarts(call.id) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: CallNotRingingException) {
                activeId.value = null
                release()
                _events.tryEmit("This call is no longer available.")
            }catch (e: Exception) {
                log("Answer", e)
                _events.tryEmit("Couldn't answer the call.")
                hangUp(call.id)
            } finally {
                busy = false
            }
        }
    }

    // Caller side: connect once the other person has answered.
    private fun applyAnswer(ui: CallUi) {
        val answer = ui.call.answer ?: return
        if (ui.incoming || ui.call.status != "accepted" || answerApplied) return
        if (ui.call.id != activeId.value) return
        answerApplied = true
        timeoutJob?.cancel()

        receiveJob = viewModelScope.launch {
            try {
                engine.acceptAnswer(answer)
                restartJob = viewModelScope.launch { offerRestarts(ui.call.id) }
                receiveCandidates(ui.call.id, ui.call.callerId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("Connect", e)
                hangUp(ui.call.id)
            }
        }
    }

    private fun sendCandidates(callId: String, myUid: String) {
        sendJob = viewModelScope.launch {
            engine.localCandidates().collect { ice ->
                try {
                    calls.addCandidate(callId, myUid, ice)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    log("Candidate", e)
                }
            }
        }
    }

    private suspend fun receiveCandidates(callId: String, myUid: String) {
        calls.observeCandidates(callId, myUid)
            .catch { log("Candidates", it) }
            .collect(engine::addRemoteCandidate)
    }

    // Caller side: offer a new route while the connection is broken.
    private suspend fun offerRestarts(callId: String): Unit = coroutineScope {
        var attempt = 0
        var applied = 0

        launch {
            calls.observeRestart(callId)
                .catch { log("Restart", it) }
                .collect { restart ->
                    val answer = restart?.answer ?: return@collect
                    if (restart.attempt != attempt || attempt == applied) return@collect
                    applied = attempt
                    try {
                        engine.acceptAnswer(answer)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        log("Restart answer", e)
                    }
                }
        }

        engine.state
            .map { it == MediaState.RECONNECTING || it == MediaState.FAILED }
            .distinctUntilChanged()
            .collectLatest { broken ->
                if (!broken || !hasConnected) return@collectLatest
                // A short drop may recover by itself.
                delay(2_000L)
                while (true) {
                    try {
                        attempt = calls.offerRestart(callId, engine.createRestartOffer())
                        Log.w("QEVIN_CALL", "Restart sent")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        log("Restart offer", e)
                    }
                    delay(6_000L)
                }
            }
    }

    // Callee side: answer each new offer.
    private suspend fun answerRestarts(callId: String) {
        calls.observeRestart(callId)
            .catch { log("Restart", it) }
            .filterNotNull()
            .distinctUntilChangedBy { it.attempt }
            .collectLatest { restart ->
                if (restart.answer != null) return@collectLatest
                try {
                    calls.answerRestart(callId, restart.attempt, engine.createAnswer(restart.offer))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    log("Restart answer", e)
                }
            }
    }

    fun toggleMute() {
        _muted.value = !_muted.value
        engine.setMuted(_muted.value)
    }

    fun toggleSpeaker() = engine.setSpeaker(!speaker.value)

    fun decline(callId: String) {
        dismissed.value = dismissed.value + callId
        update(callId, "declined")
    }

    fun hangUp(callId: String) {
        unsavedEnd = callId
        dismissed.value = dismissed.value + callId
        if (activeId.value == callId) activeId.value = null
        release()
        _events.tryEmit("Call ended.")
        update(callId, "ended")
    }

    private fun startTimer() {
        if (timerJob?.isActive == true) return
        // Not affected by changes to the phone's clock.
        val startedAt = SystemClock.elapsedRealtime()
        timerJob = viewModelScope.launch {
            while (true) {
                _duration.value = (SystemClock.elapsedRealtime() - startedAt) / 1_000L
                delay(1_000L)
            }
        }
    }

    private fun release() {
        setupJob?.cancel()
        sendJob?.cancel()
        receiveJob?.cancel()
        timeoutJob?.cancel()
        restartJob?.cancel()
        engine.close()
        answerApplied = false
        hasConnected = false
        busy = false
        _muted.value = false
        _cameraOn.value = true
        timerJob?.cancel()
        _duration.value = 0L
    }

    private fun update(callId: String, status: String) {
        viewModelScope.launch {
            val waits = listOf(2_000L, 5_000L, 10_000L, 20_000L, 30_000L)
            for (attempt in 0..waits.size) {
                try {
                    calls.setStatus(callId, status)
                    if (unsavedEnd == callId) unsavedEnd = null
                    return@launch
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    log("Update", e)
                    val refused = (e as? FirebaseFirestoreException)?.code ==
                            FirebaseFirestoreException.Code.PERMISSION_DENIED
                    if (refused) {
                        _events.tryEmit("Couldn't update the call.")
                        return@launch
                    }
                    if (attempt == 0) {
                        _events.tryEmit("No connection. The other person may not see this yet.")
                    }
                    if (attempt < waits.size) delay(waits[attempt])
                }
            }
        }
    }

    private fun log(step: String, e: Throwable) {
        val reason = (e as? FirebaseFirestoreException)?.code?.name ?: e.javaClass.simpleName
        Log.w("QEVIN_CALL", "$step failed: $reason")
    }

    override fun onCleared() {
        (activeId.value ?: unsavedEnd)?.let(calls::finishInBackground)
        release()
        alerts.show(CallPhase.NONE, "")
    }

    private companion object {
        const val RECONNECT_GRACE_MS = 20_000L
    }
}