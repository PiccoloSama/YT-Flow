package pl.ytflow.app.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.Page
import pl.ytflow.app.data.YouTubeSearchRepository
import pl.ytflow.app.data.YouTubeSearchResult
import pl.ytflow.app.ui.YtFlowSearchIcon
import pl.ytflow.app.ui.components.Header
import pl.ytflow.app.ui.components.InfoCard
import pl.ytflow.app.ui.components.SearchResultCard
import pl.ytflow.app.ui.theme.AccentRed
import pl.ytflow.app.ui.theme.MutedText
import pl.ytflow.app.ui.theme.SurfaceDark

/** Preserves search query, results and pagination cursor across bottom-tab switches. */
internal class SearchUiState {
    var query by mutableStateOf("")
    var results by mutableStateOf<List<YouTubeSearchResult>>(emptyList())
    var nextPage by mutableStateOf<Page?>(null)
    var isLoading by mutableStateOf(false)
    var hasSearched by mutableStateOf(false)
    var errorMessage by mutableStateOf<String?>(null)
    var suggestions by mutableStateOf<List<String>>(emptyList())
}

@Composable
internal fun SearchScreen(
    state: SearchUiState,
    onVideoClick: (YouTubeSearchResult) -> Unit
) {
    val scope = rememberCoroutineScope()

    LaunchedEffect(state.query, state.hasSearched) {
        val currentQuery = state.query.trim()
        if (state.hasSearched || currentQuery.length < 2) {
            state.suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(300)
        try {
            val found = withContext(Dispatchers.IO) {
                YouTubeSearchRepository.getSearchSuggestions(currentQuery)
            }
            if (state.query.trim() == currentQuery && !state.hasSearched) state.suggestions = found
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            state.suggestions = emptyList()
        }
    }

    fun search(searchText: String = state.query) {
        val searchQuery = searchText.trim()
        if (searchQuery.isEmpty() || state.isLoading) return

        state.query = searchQuery
        state.suggestions = emptyList()
        state.isLoading = true
        state.hasSearched = true
        state.errorMessage = null
        state.results = emptyList()
        state.nextPage = null
        scope.launch {
            try {
                val found = withContext(Dispatchers.IO) {
                    YouTubeSearchRepository.searchVideosPage(searchQuery)
                }
                state.results = found.results
                state.nextPage = found.nextPage
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                state.errorMessage = error.message?.takeIf { it.isNotBlank() }
                    ?: "Nie udało się pobrać wyników. Sprawdź połączenie internetowe i spróbuj ponownie."
            } finally {
                state.isLoading = false
            }
        }
    }

    fun loadMoreResults() {
        val page = state.nextPage ?: return
        if (state.isLoading || state.query.isBlank()) return
        state.isLoading = true
        state.errorMessage = null
        scope.launch {
            try {
                val more = withContext(Dispatchers.IO) {
                    YouTubeSearchRepository.searchVideosPage(state.query, page)
                }
                val knownUrls = state.results.mapTo(mutableSetOf()) { it.url }
                state.results = state.results + more.results.filterNot { it.url in knownUrls }
                state.nextPage = more.nextPage
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                state.errorMessage = error.message?.takeIf { it.isNotBlank() }
                    ?: "Nie udało się pobrać kolejnej strony wyników. Spróbuj ponownie."
            } finally {
                state.isLoading = false
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 22.dp)
    ) {
        item(key = "search_header") {
            Header()
            Spacer(Modifier.height(24.dp))
            Text("Szukaj", fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text("Wpisz tytuł, wykonawcę lub temat filmu.", color = MutedText)
            Spacer(Modifier.height(16.dp))

            OutlinedTextField(
                value = state.query,
                onValueChange = {
                    state.query = it
                    state.hasSearched = false
                    state.errorMessage = null
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !state.isLoading,
                label = { Text("Czego szukamy?") },
                placeholder = { Text("Wpisz szukaną frazę…") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() })
            )
            if (state.suggestions.isNotEmpty() && !state.isLoading) {
                Spacer(Modifier.height(5.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = SurfaceDark,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        state.suggestions.forEach { suggestion ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { search(suggestion) }
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                YtFlowSearchIcon(tint = MutedText, size = 16.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    suggestion,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { search() },
                enabled = state.query.isNotBlank() && !state.isLoading,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = AccentRed)
            ) {
                Text(if (state.isLoading) "Szukam…" else "Szukaj na YouTube")
            }
            Spacer(Modifier.height(18.dp))
        }

        if (state.isLoading && state.results.isEmpty()) {
            item(key = "search_loading_initial") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(color = AccentRed)
                    Spacer(Modifier.width(12.dp))
                    Text("Pobieranie wyników…", color = MutedText)
                }
            }
        }

        state.errorMessage?.let { message ->
            item(key = "search_error") {
                InfoCard(title = "Nie udało się wyszukać", body = message)
                Spacer(Modifier.height(10.dp))
            }
        }

        if (!state.isLoading && state.hasSearched && state.errorMessage == null && state.results.isEmpty()) {
            item(key = "search_empty") {
                Text("Brak wyników dla tej frazy.", color = MutedText)
            }
        }

        if (state.results.isNotEmpty()) {
            item(key = "search_count") {
                Text("Wyniki: ${state.results.size}", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Spacer(Modifier.height(10.dp))
            }
            itemsIndexed(
                items = state.results,
                key = { index, result -> "${result.url}#$index" }
            ) { _, result ->
                SearchResultCard(result = result, onClick = { onVideoClick(result) })
                Spacer(Modifier.height(10.dp))
            }
            item(key = "search_footer") {
                if (state.isLoading) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(color = AccentRed)
                        Spacer(Modifier.width(12.dp))
                        Text("Pobieranie kolejnych wyników…", color = MutedText)
                    }
                }
                if (state.nextPage != null) {
                    OutlinedButton(
                        onClick = { loadMoreResults() },
                        enabled = !state.isLoading,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (state.isLoading) "Ładowanie…" else "Pokaż więcej wyników")
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Text(
                    "Dotknij wybranego filmu, aby pobrać strumień i rozpocząć odtwarzanie.",
                    color = MutedText,
                    fontSize = 12.sp
                )
            }
        }
    }
}
