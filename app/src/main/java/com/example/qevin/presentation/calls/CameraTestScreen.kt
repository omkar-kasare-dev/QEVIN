package com.example.qevin.presentation.calls

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import com.example.qevin.core.designsystem.color.QevinColors
import org.webrtc.Camera2Enumerator
import org.webrtc.EglBase
import org.webrtc.PeerConnectionFactory
import org.webrtc.SurfaceTextureHelper
import org.webrtc.SurfaceViewRenderer

const val CAMERA_TEST_ROUTE = "camera_test"

/** Owns the camera and everything that must be released with it. */
private class CameraSession(context: Context) {
    private val app = context.applicationContext

    init {
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(app)
                .createInitializationOptions()
        )
    }

    private val egl = EglBase.create()
    private val factory = PeerConnectionFactory.builder().createPeerConnectionFactory()
    private val enumerator = Camera2Enumerator(app)
    private val capturer = enumerator.deviceNames
        .let { names -> names.firstOrNull(enumerator::isFrontFacing) ?: names.firstOrNull() }
        ?.let { enumerator.createCapturer(it, null) }
    private val helper = SurfaceTextureHelper.create("capture", egl.eglBaseContext)
    private val source = factory.createVideoSource(false)
    private val track = factory.createVideoTrack("local", source)

    val view = SurfaceViewRenderer(context).apply {
        init(egl.eglBaseContext, null)
        setMirror(true)
    }

    init {
        track.addSink(view)
        capturer?.initialize(helper, app, source.capturerObserver)
        capturer?.startCapture(1280, 720, 30)
    }

    fun release() {
        runCatching { capturer?.stopCapture() }
        capturer?.dispose()
        track.removeSink(view)
        track.dispose()
        source.dispose()
        helper.dispose()
        view.release()
        factory.dispose()
        egl.release()
    }
}

@Composable
fun CameraTestScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted = it }

    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(Manifest.permission.CAMERA)
    }

    var session by remember { mutableStateOf<CameraSession?>(null) }

    // The camera runs only while this screen is visible.
    LifecycleStartEffect(granted) {
        val started = if (granted) CameraSession(context) else null
        session = started
        onStopOrDispose {
            session = null
            started?.release()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(QevinColors.Background)
    ) {
        session?.let { current ->
            AndroidView(factory = { current.view }, modifier = Modifier.fillMaxSize())
        }
        if (!granted) {
            Text(
                "Camera access is needed. Allow it in phone settings.",
                color = QevinColors.TextPrimary,
                modifier = Modifier.align(Alignment.Center).padding(24.dp)
            )
        }
        Button(
            onClick = onClose,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(24.dp)
        ) { Text("Close") }
    }
}