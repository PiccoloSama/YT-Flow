package pl.ytflow.app.ui.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.session.MediaController
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import pl.ytflow.app.data.YouTubeSearchResult
import pl.ytflow.app.ui.YtFlowCloseIcon
import pl.ytflow.app.ui.YtFlowExpandIcon
import pl.ytflow.app.ui.YtFlowPauseIcon
import pl.ytflow.app.ui.YtFlowPlayIcon
import pl.ytflow.app.ui.theme.AccentRed
import pl.ytflow.app.ui.theme.MutedText
import kotlin.math.roundToInt

@Composable
internal fun MiniPlayerWindow(
    video: YouTubeSearchResult,
    controller: MediaController,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onExpand: () -> Unit,
    onTogglePlayback: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val miniPlayerView = remember(video.url) { mutableStateOf<PlayerView?>(null) }

    DisposableEffect(controller, video.url) {
        onDispose {
            miniPlayerView.value?.player = null
            miniPlayerView.value = null
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val cardWidth = minOf(232.dp, (maxWidth - 24.dp).coerceAtLeast(150.dp))
        val videoHeight = cardWidth * (9f / 16f)
        val cardHeight = videoHeight + 48.dp + 3.dp
        val maxLeftPx = with(density) { (maxWidth - cardWidth - 24.dp).coerceAtLeast(0.dp).toPx() }
        val maxUpPx = with(density) { (maxHeight - cardHeight - 24.dp).coerceAtLeast(0.dp).toPx() }
        var dragX by remember(video.url) { mutableStateOf(0f) }
        var dragY by remember(video.url) { mutableStateOf(0f) }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp)
                .offset { IntOffset(dragX.roundToInt(), dragY.roundToInt()) }
                .width(cardWidth)
                .pointerInput(maxLeftPx, maxUpPx) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        dragX = (dragX + dragAmount.x).coerceIn(-maxLeftPx, 0f)
                        dragY = (dragY + dragAmount.y).coerceIn(-maxUpPx, 0f)
                    }
                },
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF202027),
            shadowElevation = 18.dp,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
        ) {
            Column {
                // The mini window keeps showing the actual playing frame, not just a static
                // thumbnail. The thumbnail remains underneath as the PlayerView artwork.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(Color.Black)
                        .clickable(onClick = onExpand)
                ) {
                    if (!video.thumbnailUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = video.thumbnailUrl,
                            contentDescription = "Miniatura filmu ${video.title}",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }
                    AndroidView(
                        factory = { viewContext ->
                            PlayerView(viewContext).apply {
                                useController = false
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                                setKeepContentOnPlayerReset(true)
                                setUseArtwork(true)
                                setPlayer(controller)
                                miniPlayerView.value = this
                            }
                        },
                        update = { playerView ->
                            if (playerView.player !== controller) playerView.setPlayer(controller)
                            playerView.useController = false
                            miniPlayerView.value = playerView
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.62f))
                            .clickable(onClick = onExpand),
                        contentAlignment = Alignment.Center
                    ) {
                        YtFlowExpandIcon(tint = Color.White, size = 15.dp)
                    }
                }

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                ) {
                    drawRect(Color(0xFF45454E))
                    val fraction = if (durationMs > 0L) {
                        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    if (fraction > 0f) {
                        drawRect(AccentRed, size = androidx.compose.ui.geometry.Size(size.width * fraction, size.height))
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(start = 9.dp, end = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            video.title,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable(onClick = onExpand)
                        )
                        Text(
                            video.uploader,
                            color = MutedText,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF35353D))
                            .clickable(onClick = onTogglePlayback),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isPlaying) {
                            YtFlowPauseIcon(tint = Color.White, size = 16.dp)
                        } else {
                            YtFlowPlayIcon(tint = Color.White, size = 16.dp)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onClose),
                        contentAlignment = Alignment.Center
                    ) {
                        YtFlowCloseIcon(tint = MutedText, size = 16.dp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun PipVideoSurface(
    controller: MediaController?,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (controller != null) {
            AndroidView(
                factory = { viewContext ->
                    PlayerView(viewContext).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setPlayer(controller)
                        setBackgroundColor(android.graphics.Color.BLACK)
                    }
                },
                update = { playerView ->
                    playerView.useController = false
                    playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    if (playerView.player !== controller) playerView.setPlayer(controller)
                },
                onRelease = { playerView -> playerView.setPlayer(null) },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
