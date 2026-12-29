package io.github.tomasmendes94.everything.wear

import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import io.github.tomasmendes94.everything.core.watch.APK_ASSET
import io.github.tomasmendes94.everything.core.watch.DAY_PATH
import io.github.tomasmendes94.everything.core.watch.MONEY_PATH
import io.github.tomasmendes94.everything.core.watch.UPDATE_PATH
import io.github.tomasmendes94.everything.core.watch.VERSION_CODE
import io.github.tomasmendes94.everything.core.watch.WatchBill
import io.github.tomasmendes94.everything.core.watch.WatchDay
import io.github.tomasmendes94.everything.core.watch.WatchMeal
import io.github.tomasmendes94.everything.core.watch.WatchMoney
import io.github.tomasmendes94.everything.core.watch.mealTime
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

/** Not checks but what the phone does, for scripts/watch-test.sh, which looks at the watch after it. */
class PhoneSteps {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val arguments = InstrumentationRegistry.getArguments()
    private val data = Wearable.getDataClient(context)

    /** -e eaten 1240: figures that count everything you tapped. */
    @Test
    fun day() = runBlocking {
        val handled = context.watchT.phone.diary.value.log.associate { it.entry.id to it.entry.stage }
        val meals = listOf(
            WatchMeal("o", "Overnight oats", 420, mealTime(LocalTime.now().hour)), WatchMeal("s", "Vegetable soup with bread and cheese", 350, mealTime(LocalTime.now().hour)),
            WatchMeal("f", "Grilled fish", 510, "none"),
        )
        val day = WatchDay(LocalDate.now(), arguments.getString("eaten")!!.toInt(), 1980, true, listOf(80, 100, 300), handled, meals, System.currentTimeMillis())
        data.putDataItem(PutDataRequest.create(DAY_PATH).setData(day.toBytes()).setUrgent()).await()
        Thread.sleep(3_000)
    }

    /** -e left 41250: what is left of the month, in cents. */
    @Test
    fun money() = runBlocking {
        val today = LocalDate.now()
        val money = WatchMoney(
            YearMonth.from(today), arguments.getString("left")!!.toLong(), false, 90000, today.minusDays(1), false,
            listOf(WatchBill("Water", 2736, today.minusDays(2), true), WatchBill("Internet", 3499, today.plusDays(4), false)), System.currentTimeMillis(),
        )
        data.putDataItem(PutDataRequest.create(MONEY_PATH).setData(money.toBytes()).setUrgent()).await()
        Thread.sleep(3_000)
    }

    /** -e apk <file> -e code 2: a new version. */
    @Test
    fun update() = runBlocking {
        ParcelFileDescriptor.open(File(arguments.getString("apk")!!), ParcelFileDescriptor.MODE_READ_ONLY).use { file ->
            val request = PutDataMapRequest.create(UPDATE_PATH).apply {
                dataMap.putInt(VERSION_CODE, arguments.getString("code")!!.toInt())
                dataMap.putAsset(APK_ASSET, Asset.createFromFd(file))
            }
            data.putDataItem(request.asPutDataRequest().setUrgent()).await()
        }
        Unit
    }
}
