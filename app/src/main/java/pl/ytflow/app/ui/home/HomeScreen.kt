package pl.ytflow.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pl.ytflow.app.data.YouTubeSearchRepository
import pl.ytflow.app.data.YouTubeSearchResult
import pl.ytflow.app.ui.YtFlowRefreshIcon
import pl.ytflow.app.ui.components.Header
import pl.ytflow.app.ui.components.InfoCard
import pl.ytflow.app.ui.theme.AccentRed
import pl.ytflow.app.ui.theme.MutedText
import pl.ytflow.app.ui.theme.SurfaceDark

@Composable
internal fun HomeScreen(
    selectedCategory: String,
    onCategorySelected: (String) -> Unit,
    onVideoClick: (YouTubeSearchResult) -> Unit
) {
    val categories = listOf("Dla Ciebie", "Technologia", "Rozrywka", "Muzyka", "Motoryzacja", "Sport", "Nauka")
    var videos by remember { mutableStateOf<List<YouTubeSearchResult>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var refreshToken by remember { mutableStateOf(0) }

    LaunchedEffect(selectedCategory, refreshToken) {
        isLoading = true
        errorMessage = null
        videos = emptyList()
        try {
            videos = withContext(Dispatchers.IO) {
                YouTubeSearchRepository.getHomeFeed(selectedCategory)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            errorMessage = error.message?.takeIf { it.isNotBlank() }
                ?: "Nie udało się pobrać filmów. Sprawdź połączenie internetowe i spróbuj ponownie."
            videos = emptyList()
        } finally {
            isLoading = false
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 22.dp)
    ) {
        item(key = "home_header") {
            Header()
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Start", fontSize = 27.sp, fontWeight = FontWeight.Bold)
                    Text("Filmy, które warto zobaczyć", color = MutedText, fontSize = 13.sp)
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            YouTubeSearchRepository.clearHomeFeedCache(selectedCategory)
                            refreshToken++
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text("ODŚWIEŻ", color = AccentRed, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    YtFlowRefreshIcon(tint = AccentRed, size = 14.dp)
                }
            }
            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categories.forEach { category ->
                    val selected = selectedCategory == category
                    Surface(
                        modifier = Modifier.clickable {
                            if (selectedCategory != category) onCategorySelected(category)
                        },
                        color = if (selected) AccentRed else SurfaceDark,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            category,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.padding(horizontal = 15.dp, vertical = 9.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(18.dp))

            Text(
                if (selectedCategory == "Dla Ciebie") "Polecane filmy" else selectedCategory,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(4.dp))
            Text("Wybierz film, aby rozpocząć odtwarzanie.", color = MutedText, fontSize = 12.sp)
            Spacer(Modifier.height(13.dp))
        }

        if (isLoading) {
            item(key = "home_loading") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 34.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(color = AccentRed)
                    Spacer(Modifier.width(12.dp))
                    Text("Pobieranie filmów z YouTube…", color = MutedText, fontSize = 13.sp)
                }
            }
        }

        errorMessage?.let { message ->
            item(key = "home_error") {
                InfoCard(title = "Nie udało się załadować strony głównej", body = message)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        YouTubeSearchRepository.clearHomeFeedCache(selectedCategory)
                        refreshToken++
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Spróbuj ponownie") }
            }
        }

        itemsIndexed(
            items = videos,
            key = { index, video -> "${video.url}#$index" }
        ) { index, video ->
            HomeFeedVideoCard(video = video, onClick = { onVideoClick(video) })
            if (index < videos.lastIndex) Spacer(Modifier.height(18.dp))
        }

        if (!isLoading && errorMessage == null && videos.isEmpty()) {
            item(key = "home_empty") {
                Text("Nie znaleziono teraz filmów w tej kategorii.", color = MutedText, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun HomeFeedVideoCard(
    video: YouTubeSearchResult,
    onClick: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF292930))
        ) {
            if (!video.thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = video.thumbnailUrl,
                    contentDescription = "Miniatura filmu: ${video.title}",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("YT", color = AccentRed, fontWeight = FontWeight.Black, fontSize = 30.sp)
                }
            }
            if (video.duration.isNotBlank() && video.duration != "Czas nieznany") {
                Surface(
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
                    color = Color.Black.copy(alpha = 0.82f),
                    shape = RoundedCornerShape(5.dp)
                ) {
                    Text(
                        video.duration,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF303039)),
                contentAlignment = Alignment.Center
            ) {
                if (!video.uploaderThumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = video.uploaderThumbnailUrl,
                        contentDescription = "Avatar kanału ${video.uploader}",
                        modifier = Modifier.fillMaxSize().clip(CircleShape),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Text(
                        video.uploader.trim().firstOrNull()?.uppercase() ?: "Y",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    video.title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 19.sp
                )
                if (video.shortDescription.isNotBlank()) {
                    Text(
                        video.shortDescription,
                        color = MutedText,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 16.sp
                    )
                }
                Text(
                    video.uploader,
                    color = MutedText,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val viewText = video.views.removePrefix("Wyświetlenia: ")
                    .takeIf { it.isNotBlank() && it != "—" }
                val publishedText = video.publishedText.takeIf { it.isNotBlank() }
                val metadata = listOfNotNull(viewText, publishedText).joinToString("  •  ")
                if (metadata.isNotBlank()) {
                    Text(
                        metadata,
                        color = MutedText,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
