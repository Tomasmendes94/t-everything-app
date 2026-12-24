package io.github.tomasmendes94.everything.feature.audiobooks.library

/** "Track 2" before "Track 10", whatever the case. Folder by folder, so that a longer folder name does not get in between. */
internal val naturalOrder: Comparator<String> = Comparator { a, b ->
    val left = a.split('/')
    val right = b.split('/')
    left.zip(right).firstNotNullOfOrNull { (one, other) -> compareNames(one, other).takeIf { it != 0 } } ?: left.size.compareTo(right.size)
}

private fun compareNames(a: String, b: String): Int {
    var i = 0
    var j = 0
    while (i < a.length && j < b.length) {
        if (a[i] in '0'..'9' && b[j] in '0'..'9') {
            val one = a.drop(i).takeWhile { it in '0'..'9' }
            val other = b.drop(j).takeWhile { it in '0'..'9' }
            i += one.length
            j += other.length
            compareNumbers(one.trimStart('0'), other.trimStart('0')).let { if (it != 0) return it }
        } else {
            a[i++].lowercaseChar().compareTo(b[j++].lowercaseChar()).let { if (it != 0) return it }
        }
    }
    val rest = (a.length - i).compareTo(b.length - j)
    return if (rest != 0) rest else a.compareTo(b)
}

/** Text, because a number in a name can be longer than a Long. */
private fun compareNumbers(a: String, b: String) = if (a.length != b.length) a.length.compareTo(b.length) else a.compareTo(b)

internal fun fileName(path: String) = path.substringAfterLast('/')

/** "" for what is directly in the audiobook folder. */
internal fun parentOf(path: String) = path.substringBeforeLast('/', "")

internal fun join(folder: String, name: String) = if (folder.isEmpty()) name else "$folder/$name"

/** Android's storage takes "Dune" and "dune" for the same name. */
internal fun key(path: String) = path.lowercase()

private val playable = setOf("mp3", "m4a", "m4b", "aac", "ogg", "opus", "flac", "wav")
private val notPlayable = setOf("wma", "m3u", "m3u8", "pls", "mid", "midi", "aax", "aa")

internal fun isAudio(name: String, mime: String?): Boolean {
    val extension = name.substringAfterLast('.', "").lowercase()
    if (extension in playable) return true
    if (extension in notPlayable || mime == null || !mime.startsWith("audio/")) return false
    return listOf("mpegurl", "wma", "scpls", "midi").none { it in mime }
}

private val image = setOf("jpg", "jpeg", "png", "webp")

internal fun isImage(name: String) = name.substringAfterLast('.', "").lowercase() in image

private val part = Regex("""[(\[]?(?:cd|dis[ck]|disco|part|parte)[\s._-]*(\d{1,3})[)\]]?""", RegexOption.IGNORE_CASE)

/** 2 for "CD2", "Disc 2" and "Dune - Part 2" in the folder "Dune"; null for a folder that is not a piece of the one around it. */
internal fun partNumber(folder: String, around: String? = null): Int? {
    val name = folder.trim()
    val rest = if (!around.isNullOrBlank() && name.startsWith(around, ignoreCase = true)) name.drop(around.length).trimStart(' ', '-', '_', ',', '.') else name
    return part.matchEntire(rest)?.groupValues?.get(1)?.toInt()
}

/** The number in front of a file: "01 - ". This is also how T numbers files. */
internal val numbering = Regex("""^(\d+) - (?=.)""")

private val leadingNumber = Regex("""^(?:0\d{1,2}[\s._)-]+|\d{1,3}\s*[-.)]\s*)(?=.*\p{L})""")

/** A file name as you would write it: "03_-_the_storm.mp3" is "the storm". */
internal fun tidyName(file: String): String {
    val bare = file.substringBeforeLast('.', file).replace('_', ' ')
    val spaced = if (' ' in bare.trim()) bare else bare.replace('.', ' ')
    val tidy = spaced.replace(Regex("""\s+"""), " ").trim()
    return tidy.replace(leadingNumber, "").trim().ifEmpty { tidy }.ifEmpty { file }
}
