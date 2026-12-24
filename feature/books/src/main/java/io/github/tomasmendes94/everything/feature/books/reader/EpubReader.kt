@file:OptIn(org.readium.r2.shared.ExperimentalReadiumApi::class)

package io.github.tomasmendes94.everything.feature.books.reader

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.commitNow
import androidx.lifecycle.lifecycleScope
import io.github.tomasmendes94.everything.feature.books.R
import io.github.tomasmendes94.everything.feature.books.store.BookException
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.readium.r2.navigator.HyperlinkNavigator
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.epub.EpubPreferencesSerializer
import org.readium.r2.navigator.input.InputListener
import org.readium.r2.navigator.input.TapEvent
import org.readium.r2.navigator.preferences.ColumnCount
import org.readium.r2.navigator.util.DirectionalNavigationAdapter
import org.readium.r2.shared.publication.Layout
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.locateProgression
import org.readium.r2.shared.util.AbsoluteUrl

internal class EpubReader(
    private val activity: FragmentActivity,
    val book: Publication,
    private val starts: List<Double>,
    private val shown: (Page, Int?) -> Unit,
    private val toggleBars: () -> Unit,
    private val beforeLink: () -> Unit,
) : EpubNavigatorFragment.Listener, EpubNavigatorFragment.PaginationListener {
    private lateinit var navigator: EpubNavigatorFragment
    private val settings = activity.getSharedPreferences("book_reader", Context.MODE_PRIVATE)
    private val serializer = EpubPreferencesSerializer()
    var preferences by mutableStateOf(
        settings.getString("preferences", null)?.let(serializer::deserialize) ?: EpubPreferences(),
    )
        private set

    private fun forScreen() = with(activity.resources.configuration) {
        val spread = screenWidthDp >= 840 && screenWidthDp > screenHeightDp && preferences.scroll != true
        preferences.copy(columnCount = if (spread) ColumnCount.TWO else ColumnCount.ONE)
    }

    fun configure(value: EpubPreferences) {
        preferences = value
        settings.edit { putString("preferences", serializer.serialize(value)) }
        navigator.submitPreferences(forScreen())
    }

    fun restore(json: String): Locator {
        val locator = Locator.fromJSON(JSONObject(json))
        if (locator == null || book.readingOrder.none { it.url().isEquivalent(locator.href) }) {
            throw BookException("T couldn't find your reading place in this copy.")
        }
        return locator
    }

    fun attach(opening: Locator?) {
        val manager = activity.supportFragmentManager
        val fixed = book.metadata.layout == Layout.FIXED
        // Fixed pages need only their resource. Omit the position from the seed so
        // currentLocator emits again when Readium resolves that exact page.
        val initial = if (fixed) opening?.copy(locations = Locator.Locations()) else opening
        manager.fragmentFactory = EpubNavigatorFactory(book).createFragmentFactory(
            initialLocator = initial, initialPreferences = forScreen(), listener = this, paginationListener = this,
        )
        manager.commitNow {
            setReorderingAllowed(true)
            add(R.id.book_navigator, EpubNavigatorFragment::class.java, null)
        }
        navigator = manager.findFragmentById(R.id.book_navigator) as EpubNavigatorFragment
        navigator.addInputListener(DirectionalNavigationAdapter(navigator, animatedTransition = true))
        navigator.addInputListener(object : InputListener {
            override fun onTap(event: TapEvent): Boolean {
                toggleBars()
                return true
            }
        })
        if (fixed) {
            // Fixed-layout books do not send onPageChanged. Skip the unrendered seed.
            activity.lifecycleScope.launch { navigator.currentLocator.drop(1).collect { shown(page(it), 1) } }
        }
    }

    // Readium calls this after loading the requested resource and applying the locator.
    override fun onPageChanged(pageIndex: Int, totalPages: Int, locator: Locator) = shown(page(locator), totalPages)

    /** The first name the contents give each file of the book, by its place in the book. */
    private val chapters: List<Pair<Int, String>> = buildList<Pair<Int, String>> {
        fun add(links: List<Link>) {
            for (link in links) {
                val index = book.readingOrder.indexOfFirst { it.url().isEquivalent(link.url().removeFragment()) }
                val title = link.title?.trim()
                if (index >= 0 && !title.isNullOrEmpty() && none { it.first == index }) add(index to title)
                add(link.children)
            }
        }
        add(book.tableOfContents)
    }.sortedBy { it.first }

    fun page(locator: Locator): Page {
        val index = book.readingOrder.indexOfFirst { it.url().isEquivalent(locator.href) }
        val offset = locator.locations.progression ?: 0.0
        // Readium positions are coarse in a long chapter. Interpolate within the resource
        // so the slider and a jump through it use the same scale.
        val start = starts.getOrNull(index) ?: locator.locations.totalProgression ?: 0.0
        val end = starts.getOrNull(index + 1) ?: 1.0
        val progress = start + (end - start) * offset
        return Page(
            locator.toJSON().toString(), progress, chapters.lastOrNull { it.first <= index }?.second ?: locator.title.orEmpty(),
            locator.href.toString(), offset,
        )
    }

    fun go(locator: Locator) = navigator.go(locator)

    suspend fun seek(progress: Double) {
        book.locateProgression(progress)?.let { go(it) }
    }

    override fun shouldFollowInternalLink(link: Link, context: HyperlinkNavigator.LinkContext?): Boolean {
        beforeLink()
        return true
    }

    override fun onExternalLinkActivated(url: AbsoluteUrl) {
        val uri = url.toString().toUri()
        if (uri.scheme != "http" && uri.scheme != "https") return
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(activity, "No browser is available.", Toast.LENGTH_SHORT).show()
        }
    }
}
