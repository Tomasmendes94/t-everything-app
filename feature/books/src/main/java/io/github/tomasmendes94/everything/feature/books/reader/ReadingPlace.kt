package io.github.tomasmendes94.everything.feature.books.reader

import kotlin.math.roundToInt
import org.json.JSONObject

internal fun percent(progress: Double) = "${(progress.coerceIn(0.0, 1.0) * 100).roundToInt()}%"

internal fun pageAt(progress: Double, count: Int) =
    1 + (progress.coerceIn(0.0, 1.0) * (count - 1)).roundToInt()

internal fun pageNumber(locator: String, count: Int): Int =
    JSONObject(locator).getInt("page").also { require(it in 1..count) }

internal fun pdfPage(number: Int, count: Int) = Page(
    locator = JSONObject().put("page", number).toString(),
    progress = if (count == 1) 1.0 else (number - 1).toDouble() / (count - 1),
    chapter = "Page $number of $count",
    resource = number.toString(),
)

internal data class Page(
    val locator: String,
    val progress: Double,
    val chapter: String,
    val resource: String,
    val offset: Double = 0.0,
)

/** Only the renderer can confirm a page. An opening request and a preloaded neighbour can't. */
internal class ReadingPlace(private val opening: Page?) {
    private var lastSave: Long? = null
    private var firstPage: Page? = null
    var remoteMoved = false
        private set
    var current: Page? = null
        private set

    // An idle reader must not undo the other device's move when Android stops it.
    fun otherDeviceMoved() {
        remoteMoved = true
    }

    fun shown(page: Page, pagesInChapter: Int? = null): Boolean {
        if (current == null && opening != null && page.resource != opening.resource) return false
        if (current == null) {
            // Readium goes to the page that offset * page count is on. After reflow the target may now
            // really be on page one, or the whole chapter may fit on that page.
            if (opening != null && opening.offset > 0 && page.offset == 0.0) {
                if (pagesInChapter == null || (pagesInChapter > 1 && opening.offset * pagesInChapter > 0.999)) return false
            }
            firstPage = page
        }
        // A different screen or type size may put the same sentence at the start of a page.
        // Keep the exact original anchor until the reader actually leaves that page.
        if (page != firstPage) firstPage = null
        val confirmed = if (opening != null && page == firstPage) opening else page
        if (current == confirmed) return false
        if (current != null) remoteMoved = false
        current = confirmed
        return true
    }

    fun waitMillis(now: Long): Long = lastSave?.let { (it + 2_000 - now).coerceAtLeast(0) } ?: 0

    fun save(now: Long, leaving: Boolean, write: (Page) -> Unit) {
        val page = current ?: return
        if (remoteMoved || (!leaving && waitMillis(now) > 0)) return
        write(page)
        lastSave = now
    }
}
