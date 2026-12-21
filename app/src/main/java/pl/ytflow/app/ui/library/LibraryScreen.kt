package pl.ytflow.app.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pl.ytflow.app.data.LocalLibraryStore
import pl.ytflow.app.data.SavedVideo
import pl.ytflow.app.data.YouTubeSearchResult
import pl.ytflow.app.ui.YtFlowStarIcon
import pl.ytflow.app.ui.components.Header
import pl.ytflow.app.ui.components.InfoCard
import pl.ytflow.app.ui.components.SearchResultCard
import pl.ytflow.app.ui.components.formatPlaybackTime
import pl.ytflow.app.ui.theme.AccentRed

@Composable
internal fun LibraryScreen(
    refreshKey: Int,
    onVideoClick: (YouTubeSearchResult) -> Unit,
    onLibraryChanged: () -> Unit
) {
    val context = LocalContext.current
    var selectedCollection by rememberSaveable { mutableStateOf("Historia") }
    var savedVideos by remember { mutableStateOf<List<SavedVideo>>(emptyList()) }

    LaunchedEffect(refreshKey, selectedCollection) {
        savedVideos = withContext(Dispatchers.IO) {
            if (selectedCollection == "Historia") {
                LocalLibraryStore.getHistory(context)
            } else {
                LocalLibraryStore.getFavorites(context)
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 22.dp)
    ) {
        item(key = "library_header") {
            Header()
            Spacer(Modifier.height(24.dp))
            Text("Biblioteka", fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { selectedCollection = "Historia" }) {
                    Text(
                        "Historia",
                        color = if (selectedCollection == "Historia") AccentRed else Color.White,
                        fontWeight = if (selectedCollection == "Historia") FontWeight.Bold else FontWeight.Normal
                    )
                }
                OutlinedButton(onClick = { selectedCollection = "Ulubione" }) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        YtFlowStarIcon(
                            filled = selectedCollection == "Ulubione",
                            tint = if (selectedCollection == "Ulubione") AccentRed else Color.White,
                            size = 14.dp
                        )
                        Text(
                            "Ulubione",
                            color = if (selectedCollection == "Ulubione") AccentRed else Color.White,
                            fontWeight = if (selectedCollection == "Ulubione") FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        if (savedVideos.isEmpty()) {
            item(key = "library_empty") {
                InfoCard(
                    title = if (selectedCollection == "Historia") "Historia jest pusta" else "Brak ulubionych",
                    body = if (selectedCollection == "Historia")
                        "Odtworzone filmy pojawią się tutaj automatycznie. YT Flow zapisuje też ostatnią pozycję odtwarzania."
                    else
                        "Na ekranie odtwarzacza użyj przycisku „Dodaj do ulubionych”, aby zachować film w tej zakładce."
                )
            }
        } else {
            if (selectedCollection == "Historia") {
                item(key = "library_clear") {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        OutlinedButton(onClick = {
                            LocalLibraryStore.clearHistory(context)
                            onLibraryChanged()
                        }) { Text("Wyczyść historię") }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
            itemsIndexed(
                items = savedVideos,
                key = { index, saved -> "${saved.video.url}#$index" }
            ) { _, saved ->
                Column {
                    SearchResultCard(result = saved.video, onClick = { onVideoClick(saved.video) })
                    if (saved.positionMs >= 10_000L) {
                        Text(
                            "Wznów od ${formatPlaybackTime(saved.positionMs)}",
                            color = AccentRed,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(start = 8.dp, top = 5.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}
