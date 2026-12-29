package io.github.tomasmendes94.everything

import android.content.Context
import io.github.tomasmendes94.everything.core.ai.Ai
import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.module.FeatureModule
import io.github.tomasmendes94.everything.feature.alerts.AlertsModule
import io.github.tomasmendes94.everything.feature.audiobooks.AudiobooksModule
import io.github.tomasmendes94.everything.feature.birthdays.BirthdaysModule
import io.github.tomasmendes94.everything.feature.books.BooksModule
import io.github.tomasmendes94.everything.feature.codes.CodesModule
import io.github.tomasmendes94.everything.feature.diet.DietModule
import io.github.tomasmendes94.everything.feature.lisbon.LisbonModule
import io.github.tomasmendes94.everything.feature.money.MoneyModule
import io.github.tomasmendes94.everything.feature.passwords.PasswordsModule
import kotlinx.coroutines.CoroutineScope

/** The only place that lists modules. Today, navigation and reminders pick them up from here. */
fun createModules(context: Context, cloud: Cloud, scope: CoroutineScope): List<FeatureModule> = listOf(
    DietModule(context, cloud, Ai(cloud), scope),
    MoneyModule(context, cloud, scope),
    PasswordsModule(context, cloud, scope),
    AudiobooksModule(context, Ai(cloud), scope),
    BooksModule(context, cloud, scope),
    BirthdaysModule(context, cloud, scope),
    LisbonModule(cloud, scope),
    AlertsModule(context, cloud, scope),
    CodesModule(context, cloud, scope),
)
