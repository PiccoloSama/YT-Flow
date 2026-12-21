package pl.ytflow.app.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.ytflow.app.ui.components.Header
import pl.ytflow.app.ui.components.InfoCard

@Composable
internal fun SettingsScreen() {
    val context = LocalContext.current
    val versionName = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty().ifBlank { "—" }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 22.dp)
    ) {
        item(key = "settings_content") {
            Header()
            Spacer(Modifier.height(24.dp))
            Text("Ustawienia", fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            InfoCard(
                title = "YT Flow $versionName",
                body = "Dziękujemy za korzystanie z aplikacji."
            )
            Spacer(Modifier.height(12.dp))
            InfoCard(
                title = "Twoje dane",
                body = "Historia, ulubione i ostatnia pozycja odtwarzania są przechowywane lokalnie na urządzeniu. Nie są wysyłane do żadnego zewnętrznego serwera."
            )
            Spacer(Modifier.height(12.dp))
            InfoCard(
                title = "Informacja o źródle danych",
                body = "To nieoficjalna integracja z publicznymi danymi YouTube. Zmiany po stronie YouTube mogą czasowo zakłócić wyszukiwanie lub odtwarzanie."
            )
        }
    }
}
