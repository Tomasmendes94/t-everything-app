package io.github.tomasmendes94.everything.layout

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** How much of a module you see on Today. */
enum class CardSize(val label: String) { FULL("Full"), LINE("One line"), NEEDED("When needed"), OFF("Off") }

data class Group(val id: String, val name: String, val modules: List<String>)

/** Where the bubble is. */
enum class BubbleWhere(val label: String) { OFF("Off"), IN_T("Inside T"), EVERYWHERE("Over other apps") }

/** A place in the bar: a module or a group of yours. */
sealed interface Tab {
    data class Module(val id: String) : Tab
    data class OfGroup(val id: String) : Tab
}

/** Something the bubble offers. Without [of] it is the module itself, else one of its shortcuts or actions. */
data class BubbleItem(val module: String, val of: String? = null)

/**
 * How you arranged T on this device. It can name modules that this version does not have, such as after going back to an
 * older one: whoever reads it skips those. Every change keeps to the same rules: a hidden module is in no bar and no bubble,
 * a module is in one group at most, and the bar has room for [MOST_TABS].
 */
data class Layout(
    /** Of the cards on Today, and of the modules everywhere else. */
    val order: List<String>,
    val sizes: Map<String, CardSize> = emptyMap(),
    /** By module, and then by the ID of the option. */
    val options: Map<String, Map<String, Int>> = emptyMap(),
    val hidden: Set<String> = emptySet(),
    val groups: List<Group> = emptyList(),
    val tabs: List<Tab> = emptyList(),
    val bubble: BubbleWhere = BubbleWhere.OFF,
    val bubbleItems: List<BubbleItem> = emptyList(),
) {
    fun size(module: String): CardSize = sizes[module] ?: CardSize.FULL

    /** What Today shows of it: nothing when it is hidden, but it remembers the size for when it is back. */
    fun shown(module: String): CardSize = if (module in hidden) CardSize.OFF else size(module)

    fun groupOf(module: String): Group? = groups.firstOrNull { module in it.modules }

    fun isFull(): Boolean = tabs.size >= MOST_TABS

    /** [modules] in your order, and those you never arranged, such as a new one, at the end. */
    fun <T> sorted(modules: List<T>, id: (T) -> String): List<T> = modules.sortedBy { order.indexOf(id(it)).let { at -> if (at < 0) Int.MAX_VALUE else at } }

    /** [ids] are the ones on the screen; the others keep their place after them. */
    fun reordered(ids: List<String>) = copy(order = ids + (order - ids.toSet()))

    fun resized(module: String, size: CardSize) = copy(sizes = sizes + (module to size))

    fun chosen(module: String, option: String, value: Int) = copy(options = options + (module to options[module].orEmpty() + (option to value)))

    fun hiding(module: String, hide: Boolean) = if (!hide) copy(hidden = hidden - module) else copy(
        hidden = hidden + module, tabs = tabs - Tab.Module(module), bubbleItems = bubbleItems.filter { it.module != module },
    )

    /** Changes nothing when the bar is full. A module in the bar is not hidden. */
    fun withTab(tab: Tab, on: Boolean): Layout = when {
        !on -> copy(tabs = tabs - tab)
        tab in tabs || isFull() -> this
        else -> copy(tabs = tabs + tab, hidden = if (tab is Tab.Module) hidden - tab.id else hidden)
    }

    /** [by] is -1 for a place earlier, 1 for a place later. */
    fun movedTab(tab: Tab, by: Int): Layout {
        val from = tabs.indexOf(tab)
        val to = from + by
        if (from < 0 || to !in tabs.indices) return this
        return copy(tabs = tabs.toMutableList().apply { add(to, removeAt(from)) })
    }

    /** Null: in no group. */
    fun grouped(module: String, group: String?) = copy(
        groups = groups.map { it.copy(modules = it.modules - module + if (it.id == group) listOf(module) else emptyList()) },
    )

    fun withGroup(name: String): Layout {
        val id = generateSequence(1) { it + 1 }.map { "g$it" }.first { id -> groups.none { it.id == id } }
        return copy(groups = groups + Group(id, name, emptyList()))
    }

    fun renamed(group: String, name: String) = copy(groups = groups.map { if (it.id == group) it.copy(name = name) else it })

    /** Its modules stay, in no group. */
    fun without(group: String) = copy(groups = groups.filter { it.id != group }, tabs = tabs - Tab.OfGroup(group))

    fun offered(item: BubbleItem, on: Boolean) = when {
        !on -> copy(bubbleItems = bubbleItems - item)
        item in bubbleItems -> this
        else -> copy(bubbleItems = bubbleItems + item, hidden = hidden - item.module)
    }

    fun toJson(): String = JSONObject()
        .put("order", JSONArray(order))
        .put("sizes", JSONObject(sizes.mapValues { it.value.name }))
        .put("options", JSONObject(options.mapValues { JSONObject(it.value) }))
        .put("hidden", JSONArray(hidden))
        .put("groups", JSONArray(groups.map { JSONObject().put("id", it.id).put("name", it.name).put("modules", JSONArray(it.modules)) }))
        .put("tabs", JSONArray(tabs.map { if (it is Tab.OfGroup) "group:${it.id}" else "module:${(it as Tab.Module).id}" }))
        .put("bubble", bubble.name)
        .put("bubbleItems", JSONArray(bubbleItems.map { listOfNotNull(it.module, it.of).joinToString("|") }))
        .toString()

    companion object {
        /** Today and All are always there, and five fit. */
        const val MOST_TABS = 3

        /** Null when it is not a layout. What only a newer version knows is left out. */
        fun from(json: String): Layout? = try {
            JSONObject(json).run {
                Layout(
                    order = strings("order"),
                    sizes = entries("sizes") { all, key -> all.optString(key).let { name -> CardSize.entries.firstOrNull { it.name == name } } },
                    options = entries("options") { all, key -> all.optJSONObject(key)?.let { chosen -> chosen.keys().asSequence().associateWith { chosen.optInt(it) } } },
                    hidden = strings("hidden").toSet(),
                    groups = getJSONArray("groups").let { all -> List(all.length()) { all.getJSONObject(it).run { Group(getString("id"), getString("name"), strings("modules")) } } },
                    tabs = strings("tabs").mapNotNull {
                        val id = it.substringAfter(':')
                        when (it.substringBefore(':')) {
                            "module" -> Tab.Module(id)
                            "group" -> Tab.OfGroup(id)
                            else -> null
                        }
                    }.take(MOST_TABS),
                    bubble = optString("bubble").let { name -> BubbleWhere.entries.firstOrNull { it.name == name } } ?: BubbleWhere.OFF,
                    bubbleItems = strings("bubbleItems").map { BubbleItem(it.substringBefore('|'), it.substringAfter('|', "").ifEmpty { null }) },
                )
            }
        } catch (_: JSONException) {
            null
        }

        private fun JSONObject.strings(name: String): List<String> = getJSONArray(name).let { all -> List(all.length(), all::getString) }

        private fun <T : Any> JSONObject.entries(name: String, read: (JSONObject, String) -> T?): Map<String, T> =
            getJSONObject(name).let { all -> all.keys().asSequence().mapNotNull { key -> read(all, key)?.let { key to it } }.toMap() }

        /** Until you arrange T yourself. */
        fun first(modules: List<String>) = Layout(
            order = modules,
            groups = listOf(Group("g1", "Reading", listOf("audiobooks", "books"))),
            tabs = listOf(Tab.Module("diet"), Tab.Module("money"), Tab.OfGroup("g1")),
            bubbleItems = listOf(BubbleItem("diet", "log"), BubbleItem("money"), BubbleItem("audiobooks", "play"), BubbleItem("passwords")),
        )
    }
}
