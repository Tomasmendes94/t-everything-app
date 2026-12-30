package io.github.tomasmendes94.everything.feature.audiobooks

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import io.github.tomasmendes94.everything.core.ai.Ai
import io.github.tomasmendes94.everything.core.module.Action
import io.github.tomasmendes94.everything.core.module.CardOption
import io.github.tomasmendes94.everything.core.module.CardSettings
import io.github.tomasmendes94.everything.core.module.FeatureModule
import io.github.tomasmendes94.everything.core.module.Place
import io.github.tomasmendes94.everything.core.module.Reminder
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.feature.audiobooks.library.FolderLibrary
import io.github.tomasmendes94.everything.feature.audiobooks.organise.OrganiseScreen
import io.github.tomasmendes94.everything.feature.audiobooks.organise.Organiser
import io.github.tomasmendes94.everything.feature.audiobooks.player.BooksScreen
import io.github.tomasmendes94.everything.feature.audiobooks.player.Player
import io.github.tomasmendes94.everything.feature.audiobooks.player.PlayerScreen
import io.github.tomasmendes94.everything.feature.audiobooks.player.TodayAudiobook
import io.github.tomasmendes94.everything.feature.audiobooks.player.audiobookLine
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The audiobooks in a folder on this device, where you are in each, and what you heard. Nothing of it is synced. */
class AudiobooksModule(context: Context, ai: Ai, private val scope: CoroutineScope) : FeatureModule {
    override val id = "audiobooks"
    override val title = "Audiobooks"

    private val library = FolderLibrary(context.applicationContext, scope)
    private val organiser = Organiser(context.applicationContext, library, ai)
    val player = Player(context.applicationContext, library, scope)

    init {
        // Loose parts that became one book keep their places.
        scope.launch {
            library.joined.collect { all ->
                all.forEach {
                    player.joined(it.into, it.parts)
                    library.carriedOver(it)
                }
            }
        }
    }

    override val place = Place(TIcons.Headphones, Tone.Good, BOOKS)
    override val cardInGroup get() = true
    override val cardOptions = listOf(COVER)
    override val actions = listOf(Action("play", "Play or pause audiobook", TIcons.Play) { player.toggleLast() })

    override fun NavGraphBuilder.screens(nav: NavController) {
        composable(BOOKS) {
            val choose = rememberLauncherForActivityResult(OpenDocumentTree()) { folder: Uri? ->
                if (folder != null) scope.launch { library.chooseFolder(folder) }
            }
            BooksScreen(
                library, player,
                onChooseFolder = { choose.launch(null) },
                onOrganise = { nav.navigate(ORGANISE) },
                onOpen = { nav.navigate(player(it)) },
                onBack = { nav.popBackStack() },
            )
        }
        composable(PLAYER) { entry ->
            PlayerScreen(library, player, requireNotNull(entry.arguments?.getString("id")), onBack = { nav.popBackStack() })
        }
        composable(ORGANISE) { OrganiseScreen(organiser, beforeMoving = player::stop, onBack = { nav.popBackStack() }) }
    }

    @Composable
    override fun line(card: CardSettings) = audiobookLine(library, player, ::player)

    @Composable
    override fun TodayCard(nav: NavController, card: CardSettings) =
        TodayAudiobook(library, player, card[COVER], onOpenAll = { nav.navigate(BOOKS) }, onOpen = { nav.navigate(player(it)) })

    /** You may have copied books into the folder since. */
    override suspend fun refresh() {
        scope.launch { library.rescan() }
    }

    override suspend fun reminders(from: LocalDate, to: LocalDate): List<Reminder> = emptyList()
}

private val COVER = CardOption.Switch("cover", "Cover")

private const val BOOKS = "audiobooks/books"
private const val PLAYER = "audiobooks/player/{id}"
private const val ORGANISE = "audiobooks/organise"
private fun player(id: String) = "audiobooks/player/$id"
