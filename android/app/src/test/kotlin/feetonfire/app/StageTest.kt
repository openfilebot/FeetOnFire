package feetonfire.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaPlayer
import android.view.View
import feetonfire.dance.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StageTest {
    @Test @Config(sdk = [35], qualifiers = "w800dp-h360dp-land-xxhdpi")
    fun landscape() = shot("landscape", 2400, 1080)

    @Test @Config(sdk = [35], qualifiers = "w360dp-h800dp-port-xxhdpi")
    fun portrait() = shot("portrait", 1080, 2400)

    @Test @Config(sdk = [35], qualifiers = "w800dp-h450dp-land-xxhdpi")
    fun arcade() = shot("arcade",1600,900)

    @Test @Config(sdk = [35], qualifiers = "w800dp-h600dp-land-xhdpi")
    fun tablet() = shot("tablet",1600,1200)

    private fun shot(name: String, w: Int, h: Int) {
        val ctx = RuntimeEnvironment.getApplication()
        val track = Tracks(ctx).demo()
        val chart = track.song.charts.first { it.name == "Hard" }
        val run = Run(chart.steps)
        val hold = chart.steps.first { it.time > 30 && it.end > it.time }
        val now = hold.time + .12
        // Plays every arrow up to this moment, a few milliseconds off like a person would.
        val events = mutableListOf<Triple<Double, Int, Boolean>>()
        chart.steps.filter { it.kind != Kind.MINE }.forEachIndexed { i, n ->
            val at = n.time + (i % 5 - 2) * .006
            events += Triple(at, n.lane, true)
            events += Triple(if (n.end > n.time) n.end + .02 else at + .07, n.lane, false)
        }
        for ((at, lane, down) in events.sortedBy { it.first }) if (at <= now) run.input(lane, down, at)
        val floor = Floor(ctx, run, MediaPlayer(), Options(false, 0, 0, 200, 30, 90, false, false, name != "arcade"),
            1f, false, track.art(), emptyMap(), {}, {}, track.song.title,chart.name+" / "+chart.meter)
        fun set(n: String, v: Any) = Floor::class.java.getDeclaredField(n).apply { isAccessible = true }.set(floor, v)
        set("seconds", now); set("stopped", false); set("ended", true); set("anchor", android.os.SystemClock.uptimeMillis())
        floor.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        floor.layout(0, 0, w, h)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xff090f20.toInt())
        floor.draw(canvas)
        check(run.combo > 0 && !run.failed)
        check(bitmap.getPixel(w/2,h/2) != bitmap.getPixel(w/8,h/2))
        File("build/arena-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val arena = Floor::class.java.getDeclaredField("arena").apply { isAccessible=true }.get(floor) as Arena
        check(arena.pauseHit(w*.98f,h*.03f))
        for(i in 0..3) check(arena.lane(w*(.5f+(i-1.5f)*(if(w>h) minOf(.143f,196f*h/(900f*w)) else .223f)),h*.25f)==i)
        floor.freeze()
        bitmap.eraseColor(android.graphics.Color.BLACK)
        floor.draw(canvas)
        check(bitmap.getPixel(w/2,h/2) != android.graphics.Color.BLACK)
        floor.release()
    }
}
