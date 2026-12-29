package io.github.tomasmendes94.everything

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import io.github.tomasmendes94.everything.core.module.FeatureModule

private const val ROUTE = "shortcut_route"

/** Holding T's icon shows them, and each can be dragged to the home screen. */
fun publishShortcuts(context: Context, modules: List<FeatureModule>) {
    val shortcuts = modules.flatMap { module ->
        module.shortcuts.map {
            ShortcutInfoCompat.Builder(context, "${module.id}|${it.id}")
                .setShortLabel(it.label)
                .setIcon(IconCompat.createWithResource(context, it.icon))
                .setIntent(routeIntent(context, it.route))
                .build()
        }
    }
    ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
}

/** Opens T on the screen [route]. */
fun routeIntent(context: Context, route: String): Intent =
    Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra(ROUTE, route)

/** The screen a tapped shortcut asks for, if [intent] comes from one. */
fun shortcutRoute(intent: Intent?): String? = intent?.getStringExtra(ROUTE)
