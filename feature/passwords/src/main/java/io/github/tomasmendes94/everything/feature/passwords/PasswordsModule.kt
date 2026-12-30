package io.github.tomasmendes94.everything.feature.passwords

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.module.CardSettings
import io.github.tomasmendes94.everything.core.module.FeatureModule
import io.github.tomasmendes94.everything.core.module.Place
import io.github.tomasmendes94.everything.core.module.Priority
import io.github.tomasmendes94.everything.core.module.Reminder
import io.github.tomasmendes94.everything.core.module.ReminderChannel
import io.github.tomasmendes94.everything.core.module.Shortcut
import io.github.tomasmendes94.everything.core.push.PushReceiver
import io.github.tomasmendes94.everything.core.reminders.reminders
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.ui.Tone
import io.github.tomasmendes94.everything.core.vault.Vault
import io.github.tomasmendes94.everything.feature.passwords.autofill.Autofill
import io.github.tomasmendes94.everything.feature.passwords.domain.day
import io.github.tomasmendes94.everything.feature.passwords.passkeys.Passkeys
import io.github.tomasmendes94.everything.feature.passwords.pc.AgentPcScreen
import io.github.tomasmendes94.everything.feature.passwords.pc.AgentSettings
import io.github.tomasmendes94.everything.feature.passwords.pc.Agents
import io.github.tomasmendes94.everything.feature.passwords.pc.AskedScreen
import io.github.tomasmendes94.everything.feature.passwords.pc.Question
import io.github.tomasmendes94.everything.feature.passwords.pc.SendScreen
import io.github.tomasmendes94.everything.feature.passwords.pc.Share
import io.github.tomasmendes94.everything.feature.passwords.ui.BackupScreen
import io.github.tomasmendes94.everything.feature.passwords.ui.EditScreen
import io.github.tomasmendes94.everything.feature.passwords.ui.HomeScreen
import io.github.tomasmendes94.everything.feature.passwords.ui.ImportScreen
import io.github.tomasmendes94.everything.feature.passwords.ui.LoginScreen
import io.github.tomasmendes94.everything.feature.passwords.ui.MasterPasswordScreen
import io.github.tomasmendes94.everything.feature.passwords.ui.NewCodeScreen
import io.github.tomasmendes94.everything.feature.passwords.ui.PasswordSettingsScreen
import io.github.tomasmendes94.everything.feature.passwords.ui.TakeOutScreen
import io.github.tomasmendes94.everything.feature.passwords.ui.ThisTime
import io.github.tomasmendes94.everything.feature.passwords.ui.TodayPasswords
import io.github.tomasmendes94.everything.feature.passwords.ui.VaultGate
import io.github.tomasmendes94.everything.feature.passwords.ui.date
import io.github.tomasmendes94.everything.feature.passwords.ui.passwordsLine
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch

/** T as the password manager. The vault is made here, once, and stays open or locked for all of T. */
class PasswordsModule(private val context: Context, cloud: Cloud, private val scope: CoroutineScope) : FeatureModule, PushReceiver {
    override val id = "passwords"
    override val title = "Passwords"

    private val account = cloud.account
    val vault = Vault(context.applicationContext, cloud, scope)
    private val thisTime = ThisTime(vault.state, scope)
    internal val autofill = Autofill(vault, scope)
    internal val passkeys = Passkeys(scope)
    private val share = Share(cloud)
    private val agents = Agents(context.applicationContext, cloud, scope)
    private val memory = Memory(context.applicationContext, vault, scope)

    init {
        current = this
    }

    /** For a screen of T on top of another app. */
    @Composable
    internal fun Gate(onBack: () -> Unit, content: @Composable () -> Unit) = VaultGate(vault, account, thisTime, onBack, content)

    /** After a passkey was made: another app is on the screen by then. */
    internal fun syncSoon() {
        scope.launch { vault.syncNow(10.seconds) }
    }

    override val place = Place(TIcons.Key, Tone.Navy, HOME)

    override fun NavGraphBuilder.screens(nav: NavController) {
        val back: () -> Unit = { nav.popBackStack() }
        // Only IDs go into a route: Android writes the routes to disk.
        fun screen(route: String, content: @Composable (NavBackStackEntry) -> Unit) = composable(route) { entry ->
            VaultGate(vault, account, thisTime, back) { content(entry) }
        }
        screen(HOME) {
            HomeScreen(
                vault, memory,
                onLogin = { nav.navigate("passwords/login/$it") }, onNew = { nav.navigate(NEW) }, onPc = { nav.navigate(TO_PC) },
                onImport = { nav.navigate(IMPORT) }, onBackup = { nav.navigate(BACKUP) }, onSettings = { nav.navigate(SETTINGS) }, onBack = back,
            )
        }
        screen(LOGIN) { entry -> entry.login?.let { LoginScreen(vault, it, onEdit = { nav.navigate("passwords/edit/$it") }, onPc = { nav.navigate("passwords/to-pc/$it") }, onBack = back) } }
        screen(EDIT) { entry -> EditScreen(vault, entry.login, back) }
        screen(NEW) { EditScreen(vault, null, back) }
        screen(SETTINGS) {
            PasswordSettingsScreen(
                vault, onPassword = { nav.navigate(PASSWORD) }, onCode = { nav.navigate(CODE) }, onTakeOut = { nav.navigate(TAKE_OUT) },
                onBackup = { nav.navigate(BACKUP) }, onImport = { nav.navigate(IMPORT) },
                agents = { AgentSettings(agents, onSetUp = { nav.navigate(AGENT_PC) }) },
                onLock = {
                    vault.lock()
                    nav.popBackStack("today", inclusive = false)
                },
                onBack = back,
            )
        }
        screen(PASSWORD) { MasterPasswordScreen(vault, back) }
        screen(CODE) { NewCodeScreen(vault, back) }
        screen(TAKE_OUT) { TakeOutScreen(vault, account, back) }
        screen(BACKUP) { BackupScreen(vault, back) }
        screen(IMPORT) { ImportScreen(vault, back) }
        screen(AGENT_PC) { AgentPcScreen(agents, back) }
        screen(ASKED) { AskedScreen(vault, autofill, share, agents, onSettle = { nav.navigate("passwords/login/$it") }, onBack = back) }
        listOf(TO_PC, ONE_TO_PC).forEach { route ->
            screen(route) { entry -> SendScreen(vault, autofill, share, entry.login, onSettle = { nav.navigate("passwords/login/$it") }, onBack = back) }
        }
    }

    private val NavBackStackEntry.login get() = arguments?.getString("id")

    @Composable
    override fun line(card: CardSettings) = passwordsLine(vault, memory, BACKUP)

    @Composable
    override fun TodayCard(nav: NavController, card: CardSettings) = TodayPasswords(vault, memory, onOpen = { nav.navigate(HOME) }, onBackup = { nav.navigate(BACKUP) })

    /** The vault is on the device itself, and you may need it to sign in to Google. */
    override val worksSignedOut = true

    /** Also works while signed out, see MainActivity. */
    override val shortcuts = listOf(Shortcut("open", title, R.drawable.shortcut_passwords, HOME))

    override suspend fun reminders(from: LocalDate, to: LocalDate): List<Reminder> {
        val zone = ZoneId.systemDefault()
        val times = memory.times.value
        val text = if (times.lastBackup == 0L) "There is no backup yet." else "The last backup is from ${date(times.lastBackup)}."
        return listOfNotNull(agents.question.value?.reminder(zone)) + times.reminders(from, to, zone).map { day ->
            // The due day is part of the ID: after a backup it is another one.
            Reminder(
                "backup-${times.lastBackup.day(zone)}-$day", day.atTime(10, 0), day.plusDays(14).atTime(10, 0), "Back up your passwords", text,
                ReminderChannel("password_backup", "Password backup", "When it is time for a new backup file", Priority.NORMAL), BACKUP,
            )
        }
    }

    override val remindersChanged = merge(memory.times.map { }, agents.question.map { })

    private fun Question.reminder(zone: ZoneId): Reminder {
        fun time(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone).toLocalDateTime()
        // The clock of the PC can be ahead, and then it would come too late.
        return Reminder(
            "asked-${code.id}", minOf(time(at), LocalDateTime.now()), time(until), if (asker == null) "$source asks for “$wanted”" else "$source asks for a login",
            "For ${use ?: wanted}. Tap to choose, approve or refuse.",
            ReminderChannel("logins_for_agents", "Logins for agents", "When an agent on your PC asks for a login", Priority.HIGH), ASKED,
        )
    }

    /** A question of an agent, through backend/agent. */
    override suspend fun pushed(data: Map<String, String>) {
        val question = agents.received(data) ?: return
        context.reminders.showNow(id, listOf(question.reminder(ZoneId.systemDefault())))
    }

    override fun addressChanged() = agents.addressChanged()

    override suspend fun refresh() = agents.register()

    companion object {
        @Volatile private var current: PasswordsModule? = null

        /** For the autofill service, which Android makes. T makes its modules when it starts, so before that. */
        internal fun current(): PasswordsModule = checkNotNull(current)

        private const val HOME = "passwords/home"
        private const val LOGIN = "passwords/login/{id}"
        private const val EDIT = "passwords/edit/{id}"
        private const val NEW = "passwords/new"
        private const val SETTINGS = "passwords/settings"
        private const val PASSWORD = "passwords/master-password"
        private const val CODE = "passwords/recovery-code"
        private const val TAKE_OUT = "passwords/take-out"
        private const val BACKUP = "passwords/backup"
        private const val IMPORT = "passwords/import"
        private const val AGENT_PC = "passwords/agent-pc"
        private const val ASKED = "passwords/asked"
        private const val TO_PC = "passwords/to-pc"
        private const val ONE_TO_PC = "passwords/to-pc/{id}"
    }
}
