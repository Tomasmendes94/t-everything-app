package io.github.tomasmendes94.everything.feature.birthdays.domain

import java.text.Normalizer

object Names {
    private val MARKS = Regex("\\p{M}+")

    /** Case- and accent-insensitive form for searching and comparing ("joao" finds "João"). */
    fun fold(name: String): String = MARKS.replace(Normalizer.normalize(name.trim(), Normalizer.Form.NFD), "").lowercase()
}
