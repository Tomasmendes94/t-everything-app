package io.github.tomasmendes94.everything.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import io.github.tomasmendes94.everything.TApp
import io.github.tomasmendes94.everything.core.ui.FORM_WIDTH
import io.github.tomasmendes94.everything.core.ui.SheetShape
import io.github.tomasmendes94.everything.core.ui.TTopBar
import io.github.tomasmendes94.everything.core.ui.Tint
import io.github.tomasmendes94.everything.core.ui.TintedPage
import io.github.tomasmendes94.everything.update.UpdateState
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun TodayScreen(nav: NavController, app: TApp) {
    val updater = app.updater
    val email by app.cloud.account.email.collectAsStateWithLifecycle()
    val update by updater.state.collectAsStateWithLifecycle()
    val mayInstall = rememberMayInstall(updater)
    val white = MaterialTheme.colorScheme.surface
    // The sheet goes on to the bottom of the screen when there is little in it.
    var sheetTop by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    TintedPage(Tint.App) {
        BoxWithConstraints(Modifier.fillMaxSize().drawBehind { if (sheetTop < size.height) drawRect(white, Offset(0f, sheetTop + 40.dp.toPx())) }) {
            val wide = maxWidth >= 700.dp
            Column(Modifier.statusBarsPadding().fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                TTopBar(
                    "Today", LocalDate.now().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)),
                    actions = {
                        IconButton(onClick = { nav.navigate("settings") { launchSingleTop = true } }) {
                            Icon(Icons.Default.Settings, contentDescription = "Settings")
                        }
                    },
                )
                if (email != null) Column(Modifier.widthIn(max = FORM_WIDTH).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 18.dp)) {
                    app.modules.forEach { it.TodayTop(nav) }
                }
                Surface(Modifier.fillMaxWidth().onGloballyPositioned { sheetTop = it.positionInRoot().y }, shape = SheetShape, color = white) {
                    Column(Modifier.navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        if (!mayInstall) InstallPermissionCard()
                        if (update is UpdateState.Available || update is UpdateState.Installing) UpdateCard(update, onInstall = updater::installInBackground)
                        if (email == null) {
                            SignInCard(app.cloud.account)
                            app.modules.filter { it.worksSignedOut }.forEach { Column { it.TodayCard(nav) } }
                        } else if (wide) {
                            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                                // Two columns, filled left to right: the first module and the third on the left.
                                app.modules.withIndex().groupBy({ it.index % 2 }, { it.value }).values.forEach { column ->
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) { column.forEach { Column { it.TodayCard(nav) } } }
                                }
                            }
                        } else {
                            app.modules.forEach { Column { it.TodayCard(nav) } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateCard(state: UpdateState, onInstall: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(updateText(state), modifier = Modifier.weight(1f))
            if (state is UpdateState.Available) Button(onClick = onInstall) { Text("Update now") }
        }
    }
}
