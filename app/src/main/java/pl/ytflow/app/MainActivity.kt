package pl.ytflow.app

import android.Manifest
import android.app.PictureInPictureParams
import android.app.PictureInPictureUiState
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.media3.session.MediaController
import pl.ytflow.app.data.YouTubeUrlParser
import pl.ytflow.app.playback.PlaybackService
import pl.ytflow.app.ui.YtFlowApp
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    @Volatile private var pipPlaybackActive = false
    private val pipPresentationState = mutableStateOf(false)
    @Volatile private var enteredPipMode = false
    @Volatile private var pipMediaController: MediaController? = null
    private var pipDismissCheck: Runnable? = null

    private fun stopPlaybackAfterPipDismissal() {
        val activeController = pipMediaController ?: return
        runCatching {
            // Dismissing the system PiP window means the user has closed playback,
            // not merely hidden the Activity. Stop and clear the service-owned item
            // so its foreground MediaSession cannot continue playing audio behind the UI.
            activeController.pause()
            activeController.stop()
            activeController.clearMediaItems()
        }.onFailure { error ->
            Log.w("YTFlowPiP", "Could not stop playback after PiP dismissal", error)
        }
    }
    // Keep the system PiP window matched to the actual decoded video, not a fixed 16:9 box.
    @Volatile private var pipAspectRatio = Rational(16, 9)

    private fun updatePipAspectRatio(videoSize: androidx.media3.common.VideoSize?) {
        if (videoSize == null || videoSize.width <= 0 || videoSize.height <= 0) return
        val pixelRatio = videoSize.pixelWidthHeightRatio.toDouble()
        if (!pixelRatio.isFinite() || pixelRatio <= 0.0) return

        val encodedRatio = videoSize.width.toDouble() * pixelRatio / videoSize.height.toDouble()
        val displayRatio = if (videoSize.unappliedRotationDegrees == 90 ||
            videoSize.unappliedRotationDegrees == 270
        ) 1.0 / encodedRatio else encodedRatio
        if (!displayRatio.isFinite() || displayRatio <= 0.0) return

        // Android PiP accepts aspect ratios only between 1:2.39 and 2.39:1.
        val safeRatio = displayRatio.coerceIn(1.0 / 2.39, 2.39)
        val denominator = 10_000
        val numerator = (safeRatio * denominator).roundToInt().coerceAtLeast(1)
        pipAspectRatio = Rational(numerator, denominator)
    }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val openPlayerRequest = androidx.compose.runtime.mutableIntStateOf(0)
    private val incomingVideoUrlState = mutableStateOf<String?>(null)
    private val incomingVideoRequest = androidx.compose.runtime.mutableIntStateOf(0)

    private fun handleIncomingIntent(targetIntent: Intent?) {
        if (targetIntent == null) return
        when (targetIntent.action) {
            PlaybackService.ACTION_OPEN_PLAYER -> {
                openPlayerRequest.intValue++
            }
            Intent.ACTION_VIEW -> {
                val parsed = YouTubeUrlParser.extractVideoUrlFromText(targetIntent.dataString)
                if (parsed != null) {
                    incomingVideoUrlState.value = parsed
                    incomingVideoRequest.intValue++
                }
            }
            Intent.ACTION_SEND -> {
                val sharedText = targetIntent.getStringExtra(Intent.EXTRA_TEXT)
                    ?: targetIntent.getStringExtra(Intent.EXTRA_SUBJECT)
                val parsed = YouTubeUrlParser.extractVideoUrlFromText(sharedText)
                if (parsed != null) {
                    incomingVideoUrlState.value = parsed
                    incomingVideoRequest.intValue++
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            YtFlowApp(
                openPlayerRequest = openPlayerRequest.intValue,
                incomingVideoUrl = incomingVideoUrlState.value,
                incomingVideoRequest = incomingVideoRequest.intValue,
                isInPictureInPictureMode = pipPresentationState.value,
                onMediaControllerChanged = { pipMediaController = it },
                onPipPlaybackStateChanged = { active, videoSize ->
                    pipPlaybackActive = active
                    updatePipAspectRatio(videoSize)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && active) {
                        val params = PictureInPictureParams.Builder()
                            .setAspectRatio(pipAspectRatio)
                            .apply {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setAutoEnterEnabled(true)
                            }
                            .build()
                        setPictureInPictureParams(params)
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        setPictureInPictureParams(
                            PictureInPictureParams.Builder().setAutoEnterEnabled(false).build()
                        )
                    }
                }
            )
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && pipPlaybackActive &&
            !isInPictureInPictureMode
        ) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(pipAspectRatio)
                .build()
            enterPictureInPictureMode(params)
        }
    }


    override fun onPictureInPictureUiStateChanged(pipState: PictureInPictureUiState) {
        super.onPictureInPictureUiStateChanged(pipState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && pipState.isTransitioningToPip()) {
            enteredPipMode = true
            pipPresentationState.value = true
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pipPresentationState.value = isInPictureInPictureMode
        if (isInPictureInPictureMode) {
            enteredPipMode = true
            pipDismissCheck?.let(window.decorView::removeCallbacks)
            pipDismissCheck = null
        } else if (enteredPipMode && !isChangingConfigurations) {
            // Android can dismiss the PiP Activity without delivering the onStop
            // sequence we normally rely on. Do not stop immediately here because
            // the same callback is also sent when the user expands PiP back into
            // the app. Give that transition time to regain window focus first.
            val check = Runnable {
                if (!isInPictureInPictureMode && !window.decorView.hasWindowFocus() &&
                    !isChangingConfigurations
                ) {
                    enteredPipMode = false
                    pipPresentationState.value = false
                    stopPlaybackAfterPipDismissal()
                }
                pipDismissCheck = null
            }
            pipDismissCheck?.let(window.decorView::removeCallbacks)
            pipDismissCheck = check
            window.decorView.postDelayed(check, 700L)
        }
    }

    override fun onResume() {
        super.onResume()
        // Do not clear enteredPipMode here: Android may resume the Activity as part
        // of dismissing PiP. Window focus is the reliable signal that the user
        // actually expanded the PiP window back into this Activity.
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Expanding PiP restores this Activity's focus. Closing PiP leaves focus
        // with the launcher/underlying app, so the stop-on-dismiss path stays armed.
        if (hasFocus && !isInPictureInPictureMode) {
            enteredPipMode = false
            pipDismissCheck?.let(window.decorView::removeCallbacks)
            pipDismissCheck = null
        }
    }

    override fun onStop() {
        super.onStop()
        if (enteredPipMode && !isInPictureInPictureMode && !isChangingConfigurations) {
            enteredPipMode = false
            pipPresentationState.value = false
            stopPlaybackAfterPipDismissal()
        }
    }

    override fun onDestroy() {
        pipDismissCheck?.let(window.decorView::removeCallbacks)
        pipDismissCheck = null
        // Fallback for devices that destroy the PiP Activity without a useful onStop path.
        if (enteredPipMode && !isInPictureInPictureMode && !isChangingConfigurations) {
            enteredPipMode = false
            stopPlaybackAfterPipDismissal()
        }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }
}
