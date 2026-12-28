package io.github.tomasmendes94.everything.feature.passwords.backup

import io.github.tomasmendes94.everything.core.vault.Login

/** What an import would do. Nothing is overwritten by this: the screen asks. */
class ImportPlan(
    val new: List<Login>,
    /** A login of the vault has everything that these have. */
    val alreadyThere: List<Login>,
    /** A login earlier in the file has everything that these have. */
    val twice: List<Login>,
    /** Same place and username, and something that the one in the vault does not have. */
    val different: List<Different>,
) {
    class Different(val inVault: Login, val read: Login)

    companion object {
        fun of(vault: List<Login>, read: List<Login>): ImportPlan {
            class Known {
                private val byPlace = HashMap<Pair<String, String>, MutableList<Login>>()
                fun add(login: Login) = places(login).forEach { byPlace.getOrPut(it to login.username) { mutableListOf() } += login }
                fun like(login: Login) = places(login).flatMap { byPlace[it to login.username].orEmpty() }
            }
            val inVault = Known().apply { vault.forEach(::add) }
            val inFile = Known()

            val new = mutableListOf<Login>()
            val there = mutableListOf<Login>()
            val twice = mutableListOf<Login>()
            val different = mutableListOf<Different>()
            for (login in read) {
                val same = inVault.like(login)
                when {
                    same.any { it.covers(login) } -> there += login
                    inFile.like(login).any { it.covers(login) } -> twice += login
                    else -> {
                        inFile.add(login)
                        // Two accounts on one site without a username: the title says which is which.
                        val closest = same.firstOrNull { it.title.trim().equals(login.title.trim(), ignoreCase = true) } ?: same.firstOrNull { it.password == login.password } ?: same.firstOrNull()
                        if (closest == null) new += login else different += Different(closest, login)
                    }
                }
            }
            return ImportPlan(new, there, twice, different)
        }

        /** Without [other], of the same place and username, nothing is lost. Only its title may be another one. */
        private fun Login.covers(other: Login): Boolean = password == other.password &&
            sites.map(::host).containsAll(other.sites.map(::host).filter { it.isNotEmpty() }) &&
            apps.containsAll(other.apps) &&
            passkeys.map { it.credentialId }.containsAll(other.passkeys.map { it.credentialId }) &&
            other.note.trim() in note &&
            extra.entries.containsAll(other.extra.entries) &&
            (oldPasswords.map { it.password } + password).containsAll(other.oldPasswords.map { it.password }) &&
            (neverToPc || !other.neverToPc)

        /** Where a login belongs: the hosts of its sites, else its apps, else its title. */
        private fun places(login: Login): List<String> {
            val sites = login.sites.map(::host).filter { it.isNotEmpty() }
            if (sites.isNotEmpty()) return sites.distinct()
            val apps = login.apps.map { it.packageName } +
                login.extra.filterKeys { APP.matches(it) }.values
            if (apps.isNotEmpty()) return apps.map { "app:$it" }.distinct()
            return listOf("title:${login.title.lowercase()}")
        }

        private fun host(site: String) = site.trim().substringAfter("://")
            .takeWhile { it != '/' && it != '?' && it != '#' }
            .substringAfterLast('@')
            .lowercase()
            .removeSuffix(":443")
            .removeSuffix(".")
            .removePrefix("www.")

        private val APP = Regex("AndroidApp(_\\d+)?")
    }
}
