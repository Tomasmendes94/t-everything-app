package io.github.tomasmendes94.everything.feature.audiobooks.library

/** A file or a folder in the audiobook folder. [path] is relative to it, and "" for the folder itself. */
internal data class Entry(
    val path: String, val uri: String, val folder: Boolean = false, val audio: Boolean = false, val size: Long = 0, val modified: Long = 0,
) {
    val name get() = fileName(path)
}

/** What T reads from an audio file. [track] is as it was in the file: "3/12". */
internal data class FileInfo(
    val durationMs: Long,
    val title: String? = null,
    val album: String? = null,
    val artist: String? = null,
    val albumArtist: String? = null,
    val track: String? = null,
    val disc: String? = null,
    val chapters: List<Chapter> = emptyList(),
    /** Whether it has a cover inside. */
    val picture: Boolean = false,
) {
    val trackNumber get() = number(track)
    val discNumber get() = number(disc)

    private fun number(tag: String?) = tag?.substringBefore('/')?.trim()?.toIntOrNull()?.takeIf { it > 0 }
}

/** The files of one book, in playing order. [folder] is null for a file directly in the audiobook folder. */
internal class Group(val folder: String?, val files: List<Entry>)

/** The folder that is the book this file belongs to; folders like "CD1" are part of the one around them. */
internal fun bookFolder(file: String): String? {
    var folder = parentOf(file)
    if (folder.isEmpty()) return null
    while (parentOf(folder).isNotEmpty() && partNumber(fileName(folder), fileName(parentOf(folder))) != null) folder = parentOf(folder)
    return folder
}

internal fun groupBooks(files: List<Entry>, info: (Entry) -> FileInfo): List<Group> {
    val (loose, inFolders) = files.sortedWith(compareBy(naturalOrder) { it.path }).partition { bookFolder(it.path) == null }
    return loose.map { Group(null, listOf(it)) } +
        inFolders.groupBy { bookFolder(it.path) }.map { (folder, own) -> Group(folder, playingOrder(own, Entry::path, info)) }
}

/**
 * The order of the names, or that of the track numbers when every file has its own. Names that count from 1 to the
 * last one win from the tags: that is how the organiser puts right a book with wrong tags.
 */
internal fun <T> playingOrder(files: List<T>, path: (T) -> String, info: (T) -> FileInfo): List<T> {
    val byName = files.sortedWith(compareBy(naturalOrder, path))
    val numbers = byName.map { numbering.find(fileName(path(it)))?.groupValues?.get(1)?.toIntOrNull() }
    if (numbers == (1..files.size).toList()) return byName
    val places = files.map { file ->
        val track = info(file).trackNumber ?: return byName
        (info(file).discNumber ?: partNumber(fileName(parentOf(path(file)))) ?: 0) to track
    }
    if (places.toSet().size < files.size) return byName
    return files.zip(places).sortedWith(compareBy({ it.second.first }, { it.second.second })).map { it.first }
}

/** What you or the AI called a book when it was organised. */
internal data class Named(val title: String, val author: String?)

internal fun bookOf(id: String, group: Group, named: Named?, cover: String?, info: (Entry) -> FileInfo): Audiobook {
    val infos = group.files.map(info)
    val single = group.files.singleOrNull()
    val title = named?.title ?: agreed(infos.map { it.album }) ?: group.folder?.let(::fileName)
        ?: infos.first().title ?: tidyName(single!!.name)
    val author = if (named != null) named.author else infos.firstNotNullOfOrNull { it.albumArtist } ?: infos.firstNotNullOfOrNull { it.artist }
    val files = group.files.zip(infos) { file, read -> AudioFile(file.path, file.uri, file.size, read.durationMs, read.title) }
    return Audiobook(id, title, author, files, chaptersOf(files, infos), cover)
}

/** The tag, when every file has the same one. */
private fun agreed(tags: List<String?>): String? = tags.first()?.takeIf { first -> tags.all { it.equals(first, ignoreCase = true) } }

private fun chaptersOf(files: List<AudioFile>, infos: List<FileInfo>): List<Chapter> {
    if (files.size == 1) return infos.first().chapters.fromTheStart()
    // Title tags that all say the same are the title of the book, not of the part.
    val useTitles = agreed(infos.map { it.title }) == null
    var start = 0L
    return files.zip(infos).flatMap { (file, info) ->
        val own = info.chapters.filter { it.startMs < info.durationMs }.fromTheStart()
            .ifEmpty { listOf(Chapter(info.title?.takeIf { useTitles } ?: tidyName(fileName(file.path)), 0)) }
        own.map { it.copy(startMs = start + it.startMs) }.also { start += info.durationMs }
    }
}

/** A few seconds of silence before the first chapter are part of it. */
private fun List<Chapter>.fromTheStart() = mapIndexed { index, chapter -> if (index == 0) chapter.copy(startMs = 0) else chapter }

/** Of the [images] next to a book, the likeliest cover first. For a loose file only one with the same name. */
internal fun coverImages(group: Group, images: List<Entry>): List<Entry> {
    if (group.folder == null) {
        val name = key(group.files.single().path).substringBeforeLast('.')
        return images.filter { key(it.path).substringBeforeLast('.') == name }
    }
    val likely = listOf("cover", "folder", "front")
    return images.sortedWith(
        compareBy<Entry> { image -> likely.indexOfFirst { it in key(image.name) }.let { if (it < 0) likely.size else it } }.thenBy(naturalOrder) { it.path },
    )
}
