package pl.ytflow.app.ui.player

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.ytflow.app.data.YouTubeComment
import pl.ytflow.app.data.YouTubeSearchResult
import pl.ytflow.app.data.YouTubeUrlParser
import pl.ytflow.app.ui.YtFlowExpandIcon
import pl.ytflow.app.ui.YtFlowShareIcon
import pl.ytflow.app.ui.YtFlowStarIcon
import pl.ytflow.app.ui.components.InfoCard
import pl.ytflow.app.ui.components.SearchResultCard
import pl.ytflow.app.ui.components.formatPlaybackTime
import pl.ytflow.app.ui.theme.AccentRed
import pl.ytflow.app.ui.theme.MutedText
import pl.ytflow.app.ui.theme.SurfaceDark

@Composable
internal fun PlayerVideoMetadataHeader(
    video: YouTubeSearchResult,
    uiState: PlayerUiState,
    controllerError: String?,
    hasController: Boolean,
    isFavorite: Boolean,
    savedPositionAtOpen: Long,
    descriptionExpanded: Boolean,
    onToggleDescription: () -> Unit,
    onToggleFavorite: () -> Unit,
    onCopyDiagnostics: () -> Unit
) {
    val context = LocalContext.current
    val playbackInfo = uiState.playbackInfo

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        controllerError?.let { InfoCard(title = "Nie udało się uruchomić odtwarzacza", body = it) }
        if (uiState.useYouTubeEmbedFallback) {
            InfoCard(
                title = "Oficjalny odtwarzacz YouTube",
                body = "YT Flow przełączył ten film na osadzony odtwarzacz YouTube, ponieważ nie udało się pobrać lub uruchomić bezpośredniego strumienia. To rozwiązanie może być potrzebne m.in. dla części filmów oznaczonych jako treści dla dzieci. W tym trybie obowiązują funkcje i ograniczenia YouTube; własny wybór jakości i odtwarzanie w tle YT Flow nie są dostępne."
            )
            OutlinedButton(
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(video.url)))
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Otwórz film w aplikacji YouTube")
            }
        } else {
            uiState.extractionError?.let { InfoCard(title = "Nie udało się otworzyć filmu", body = it) }
            uiState.playbackError?.let { errorText ->
                InfoCard(
                    title = "Problem z odtwarzaniem",
                    body = "$errorText\n\nSpróbuj wybrać inną jakość lub otworzyć film ponownie."
                )
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(video.url)))
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Otwórz film w aplikacji YouTube")
                }
            }
        }

        if (hasController) {
            OutlinedButton(
                onClick = onCopyDiagnostics,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Kopiuj diagnostykę odtwarzania")
            }
        }

        Text(
            playbackInfo?.title ?: video.title,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 24.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        Text(playbackInfo?.uploader ?: video.uploader, color = MutedText, fontSize = 13.sp)
        val metaParts = listOfNotNull(
            playbackInfo?.viewCount?.takeIf { it.isNotBlank() },
            playbackInfo?.likeCount?.takeIf { it.isNotBlank() },
            playbackInfo?.uploadDate?.takeIf { it.isNotBlank() }
        )
        if (metaParts.isNotEmpty()) {
            Text(metaParts.joinToString("   •   "), color = MutedText, fontSize = 12.sp)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(onClick = onToggleFavorite) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    YtFlowStarIcon(
                        filled = isFavorite,
                        tint = if (isFavorite) AccentRed else Color.White,
                        size = 15.dp
                    )
                    Text(if (isFavorite) "Usuń z ulubionych" else "Dodaj do ulubionych")
                }
            }
            OutlinedButton(
                onClick = {
                    val shareTitle = playbackInfo?.title?.takeIf { it.isNotBlank() } ?: video.title
                    val cleanUrl = YouTubeUrlParser.extractVideoId(video.url)
                        ?.let(YouTubeUrlParser::canonicalWatchUrl)
                        ?: video.url
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, shareTitle)
                        putExtra(Intent.EXTRA_TEXT, "$shareTitle\n$cleanUrl")
                    }
                    runCatching {
                        context.startActivity(Intent.createChooser(shareIntent, "Udostępnij film"))
                    }
                }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    YtFlowShareIcon(tint = Color.White, size = 15.dp)
                    Text("Udostępnij")
                }
            }
            playbackInfo?.uploaderUrl?.takeIf { it.isNotBlank() }?.let { channelUrl ->
                OutlinedButton(onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(channelUrl)))
                    }
                }) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text("Otwórz kanał")
                        YtFlowExpandIcon(tint = Color.White, size = 13.dp)
                    }
                }
            }
        }

        if (savedPositionAtOpen >= 10_000L && !uiState.isRestoringCurrentItem) {
            Text(
                "Zapisano poprzednią pozycję: ${formatPlaybackTime(savedPositionAtOpen)}. Film zostanie wznowiony od tego miejsca.",
                color = MutedText,
                fontSize = 12.sp
            )
        }

        val description = playbackInfo?.description.orEmpty()
        if (description.isNotBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceDark, RoundedCornerShape(16.dp))
                    .padding(15.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Opis filmu", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text(
                    text = if (descriptionExpanded || description.length <= 420) description
                    else description.take(420).trimEnd() + "…",
                    color = MutedText,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
                if (description.length > 420) {
                    Text(
                        if (descriptionExpanded) "Zwiń opis" else "Pokaż cały opis",
                        color = AccentRed,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { onToggleDescription() }
                    )
                }
            }
        }
    }
}

internal fun LazyListScope.playerCommentsSection(
    commentsState: PlayerCommentsState,
    onRetryComments: () -> Unit,
    onLoadMoreComments: () -> Unit
) {
    item(key = "comments_header") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceDark, RoundedCornerShape(16.dp))
                .padding(horizontal = 15.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Komentarze", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            if (commentsState.totalCount >= 0) {
                Text(commentsState.totalCount.toString(), color = MutedText, fontSize = 12.sp)
            }
        }
    }

    when {
        commentsState.isLoading -> item(key = "comments_loading") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceDark, RoundedCornerShape(14.dp))
                    .padding(15.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(
                    color = AccentRed,
                    modifier = Modifier.width(20.dp).height(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text("Pobieranie komentarzy…", color = MutedText, fontSize = 13.sp)
            }
        }
        commentsState.commentsDisabled -> item(key = "comments_disabled") {
            Text(
                "Komentarze są wyłączone dla tego filmu.",
                color = MutedText,
                fontSize = 13.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceDark, RoundedCornerShape(14.dp))
                    .padding(15.dp)
            )
        }
        commentsState.error != null -> item(key = "comments_error") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceDark, RoundedCornerShape(14.dp))
                    .padding(15.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "Nie udało się pobrać komentarzy: ${commentsState.error}",
                    color = MutedText,
                    fontSize = 13.sp
                )
                OutlinedButton(onClick = onRetryComments) { Text("Spróbuj ponownie") }
            }
        }
        commentsState.comments.isEmpty() -> item(key = "comments_empty") {
            Text(
                "Nie znaleziono publicznych komentarzy.",
                color = MutedText,
                fontSize = 13.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceDark, RoundedCornerShape(14.dp))
                    .padding(15.dp)
            )
        }
        else -> itemsIndexed(
            items = commentsState.comments,
            key = { index, comment -> "${comment.id}#$index" }
        ) { _, comment ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceDark, RoundedCornerShape(14.dp))
                    .padding(horizontal = 15.dp, vertical = 10.dp)
            ) {
                CommentCard(comment)
            }
        }
    }

    if (commentsState.nextPage != null && !commentsState.commentsDisabled && commentsState.error == null) {
        item(key = "comments_load_more") {
            OutlinedButton(
                onClick = onLoadMoreComments,
                enabled = !commentsState.isLoadingMore,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (commentsState.isLoadingMore) "Pobieranie…" else "Pokaż więcej komentarzy")
            }
        }
    }
}

@Composable
private fun CommentCard(comment: YouTubeComment) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(comment.author, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            if (comment.isVerified) Text(" ✓", color = AccentRed, fontSize = 12.sp)
            if (comment.isChannelOwner) {
                Text("  Autor kanału", color = AccentRed, fontSize = 10.sp)
            }
            Spacer(Modifier.weight(1f))
            if (comment.isPinned) Text("Przypięty", color = AccentRed, fontSize = 10.sp)
        }
        if (comment.publishedText.isNotBlank()) {
            Text(comment.publishedText, color = MutedText, fontSize = 10.sp)
        }
        Text(comment.text, color = Color(0xFFE5E5E8), fontSize = 13.sp, lineHeight = 18.sp)
        if (comment.likeText.isNotBlank()) {
            Text("♡ ${comment.likeText}", color = MutedText, fontSize = 11.sp)
        }
    }
}

internal fun LazyListScope.playerRelatedVideosSection(
    relatedVideos: List<YouTubeSearchResult>,
    expanded: Boolean,
    autoplayNextEnabled: Boolean,
    onToggleExpanded: () -> Unit,
    onToggleAutoplay: (Boolean) -> Unit,
    onVideoClick: (YouTubeSearchResult) -> Unit
) {
    if (relatedVideos.isEmpty()) return

    item(key = "related_header") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceDark, RoundedCornerShape(16.dp))
                .padding(horizontal = 15.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "Następne",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (autoplayNextEnabled) "Auto: WŁ" else "Auto: WYŁ",
                color = if (autoplayNextEnabled) AccentRed else MutedText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .background(Color(0xFF282830), RoundedCornerShape(50))
                    .clickable { onToggleAutoplay(!autoplayNextEnabled) }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
    }

    val visibleVideos = if (expanded) relatedVideos else relatedVideos.take(4)
    itemsIndexed(
        items = visibleVideos,
        key = { index, item -> "related_${item.url}#$index" }
    ) { _, relatedVideo ->
        SearchResultCard(
            result = relatedVideo,
            onClick = { onVideoClick(relatedVideo) }
        )
    }

    if (relatedVideos.size > 4) {
        item(key = "related_toggle_more") {
            OutlinedButton(
                onClick = onToggleExpanded,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (expanded) "Zwiń listę proponowanych"
                    else "Pokaż więcej proponowanych (${relatedVideos.size})"
                )
            }
        }
    }
}
