package io.github.tomasmendes94.everything.core.ui

import androidx.annotation.DrawableRes
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource

/** T's own icons: thin lines with round ends, drawn for this look. Use these and no others. */
object TIcons {
    val Add = R.drawable.t_add
    val Alarm = R.drawable.t_alarm
    val All = R.drawable.t_all
    val Arrow = R.drawable.t_arrow
    val Back = R.drawable.t_back
    val Bell = R.drawable.t_bell
    val Book = R.drawable.t_book
    val Bubble = R.drawable.t_bubble
    val Cake = R.drawable.t_cake
    val Calendar = R.drawable.t_calendar
    val CalendarAdd = R.drawable.t_calendar_add
    val Camera = R.drawable.t_camera
    val ChapterBack = R.drawable.t_chapter_back
    val ChapterNext = R.drawable.t_chapter_next
    val Check = R.drawable.t_check
    val Clock = R.drawable.t_clock
    val Close = R.drawable.t_close
    val Cloud = R.drawable.t_cloud
    val Computer = R.drawable.t_computer
    val Contents = R.drawable.t_contents
    val Copy = R.drawable.t_copy
    val Delete = R.drawable.t_delete
    val Down = R.drawable.t_down
    val Download = R.drawable.t_download
    val Drag = R.drawable.t_drag
    val Edit = R.drawable.t_edit
    val Flame = R.drawable.t_flame
    val Folder = R.drawable.t_folder
    val Go = R.drawable.t_go
    val Headphones = R.drawable.t_headphones
    val Health = R.drawable.t_health
    val Heart = R.drawable.t_heart
    val HeartFull = R.drawable.t_heart_full
    val Hide = R.drawable.t_hide
    val Key = R.drawable.t_key
    val Lock = R.drawable.t_lock
    val Map = R.drawable.t_map
    val Meal = R.drawable.t_meal
    val More = R.drawable.t_more
    val OpenOut = R.drawable.t_open_out
    val Pause = R.drawable.t_pause
    val Person = R.drawable.t_person
    val Phone = R.drawable.t_phone
    val Photo = R.drawable.t_photo
    val Place = R.drawable.t_place
    val Play = R.drawable.t_play
    val Previous = R.drawable.t_previous
    val Refresh = R.drawable.t_refresh
    val Run = R.drawable.t_run
    val Search = R.drawable.t_search
    val Send = R.drawable.t_send
    val Settings = R.drawable.t_settings
    val Show = R.drawable.t_show
    val Sleep = R.drawable.t_sleep
    val Sound = R.drawable.t_sound
    val Speed = R.drawable.t_speed
    val Steps = R.drawable.t_steps
    val Today = R.drawable.t_today
    val Type = R.drawable.t_type
    val Undo = R.drawable.t_undo
    val Up = R.drawable.t_up
    val Upload = R.drawable.t_upload
    val Wallet = R.drawable.t_wallet
    val Warning = R.drawable.t_warning
    val Weight = R.drawable.t_weight
}

/** One of the [TIcons]. [description] is null when the words next to it say the same. */
@Composable
fun TIcon(@DrawableRes icon: Int, description: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
    Icon(painterResource(icon), description, modifier, tint)
