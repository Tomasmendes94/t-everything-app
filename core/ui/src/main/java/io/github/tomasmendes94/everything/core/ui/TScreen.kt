package io.github.tomasmendes94.everything.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val SheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/** On a tablet a form or a list of settings does not get wider than this. */
val FORM_WIDTH = 640.dp

/** Whether the screen that asks is a place in the bar. Then it has no arrow back: you leave it with the bar. */
val LocalIsTab = staticCompositionLocalOf<@Composable () -> Boolean> { { false } }

/** A screen of T: a tinted top with the title and [header], and the rest on a white sheet. */
@Composable
fun TScreen(
    title: String,
    tint: Color,
    onBack: () -> Unit,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
    snackbar: SnackbarHostState? = null,
    bottomBar: @Composable () -> Unit = {},
    header: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable () -> Unit,
) = TintedPage(tint) {
    val isTab = LocalIsTab.current()
    Scaffold(
        containerColor = Color.Transparent,
        topBar = { TTopBar(title, subtitle, onBack.takeUnless { isTab }, actions) },
        snackbarHost = { snackbar?.let { SnackbarHost(it) } },
        bottomBar = bottomBar,
    ) { insets ->
        Column(Modifier.fillMaxSize().padding(top = insets.calculateTopPadding())) {
            header?.let { OnSoft { it() } }
            Surface(Modifier.fillMaxSize(), shape = SheetShape, color = MaterialTheme.colorScheme.surface) {
                Box(Modifier.padding(bottom = insets.calculateBottomPadding())) { content() }
            }
        }
    }
}

/** The tint at the top, fading into the page. */
@Composable
fun TintedPage(tint: Color, content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    Box(Modifier.fillMaxWidth().height(420.dp).background(Brush.verticalGradient(listOf(tint, MaterialTheme.colorScheme.background))))
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground, content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TTopBar(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) = CenterAlignedTopAppBar(
    title = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    },
    navigationIcon = {
        onBack?.let { IconButton(onClick = it) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } }
    },
    actions = actions,
    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
)

/** What a form or a list of settings goes in: it scrolls, and stays readable on a tablet. */
@Composable
fun SheetColumn(spacing: Dp = 12.dp, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = FORM_WIDTH).fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(spacing), content = content,
        )
    }
}
