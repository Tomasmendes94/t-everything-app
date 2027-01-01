package io.github.tomasmendes94.everything.feature.lisbon

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.tomasmendes94.everything.core.map.MapStop
import io.github.tomasmendes94.everything.core.map.StopMap
import io.github.tomasmendes94.everything.core.ui.GUTTER
import io.github.tomasmendes94.everything.core.ui.Go
import io.github.tomasmendes94.everything.core.ui.TRow
import io.github.tomasmendes94.everything.core.ui.TwoLines
import java.time.LocalDate

/** A stop for each tip. The ones in [chosen] are shown below it; a tap there opens the page. */
@Composable
internal fun TipMap(tips: List<Tip>, today: LocalDate, chosen: List<String>, onChoose: (List<String>) -> Unit) {
    val placed = tips.filter { it.spot != null }
    val context = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        StopMap(
            placed.mapNotNull { tip -> tip.spot?.let { MapStop(tip.id, it.lat, it.lng, tip.title, tip.kind.icon, isNear = it.isNear) } }, chosen,
            description = "Mapa com ${placed.size} sugestões",
            note = when {
                tips.isEmpty() -> "Não há sugestões aqui."
                placed.size < tips.size -> (tips.size - placed.size).let { if (it == 1) "1 sugestão sem lugar no mapa" else "$it sugestões sem lugar no mapa" }
                else -> null
            },
            offline = "O mapa precisa de internet.", onChoose, Modifier.weight(1f).fillMaxWidth(),
        )
        val below = placed.filter { it.id in chosen }
        Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()).padding(horizontal = GUTTER)) {
            below.forEachIndexed { index, tip ->
                TRow({ openPage(context, tip) }, line = index > 0) {
                    Picture(tip, 52.dp)
                    val where = tip.whereText() ?: tip.area
                    TwoLines(tip.title, listOfNotNull(tip.whenText(today), where, "local aproximado".takeIf { tip.spot?.isNear == true }).joinToString(" · "))
                    Go()
                }
            }
        }
    }
}
