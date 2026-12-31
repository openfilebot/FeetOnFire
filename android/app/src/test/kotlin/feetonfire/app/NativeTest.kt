package feetonfire.app

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NativeTest {
    private fun View.all(): List<TextView> = when (this) {
        is TextView -> listOf(this)
        is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).all() }
        else -> emptyList()
    }
    @Test fun nativeNavigation() {
        val ctl = Robolectric.buildActivity(MainActivity::class.java).setup()
        val app = ctl.get()
        fun screen() = app.window.decorView.all()
        fun tap(label: String) {
            val button = screen().firstOrNull { it.text.toString().startsWith(label) && it.isClickable }
            check(button != null) { label + " not found: " + screen().map { it.text } }
            button.performClick()
        }
        for (i in 0..500) {
            shadowOf(Looper.getMainLooper()).idle()
            if (app.arcade) break
            Thread.sleep(10)
        }
        check(app.arcade); app.home()
        tap("Goin"); tap("♡"); tap("Beginner"); tap("Explore"); tap("Next")
        check(screen().any { it.text.startsWith("Row 2") })
        tap("‹"); tap("Practice")
        check(screen().any { it.text.startsWith("Play 75") })
        app.home(); tap("Pad check")
        tap("Right"); check(screen().any { it.text.startsWith("Step on Left") })
        for (label in listOf("Left","Down","Up","Right")) tap(label)
        tap("Free step")
        check(screen().any { it.text == "Ready" })
        app.axisStep(-1f,1f,100L)
        app.axisStep(-.5f,.5f,101L)
        check(screen().any { it.text.toString().trim() == "← ↓" })
        app.axisStep(0f,0f,102L)
        app.axisStep(0f,-1f,103L)
        check(screen().any { it.text.toString().trim() == "← ↓ ↑" })
        app.home()
        tap("Settings"); check(screen().any { it.text == "Reverse" })
        ctl.pause().stop().destroy()
    }

    @Test fun localPackRoundtrip() {
        val ctx = org.robolectric.RuntimeEnvironment.getApplication()
        val tracks = Tracks(ctx)
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            for (name in listOf("Goin' Under.ssc","Goin' Under.ogg","bg.png")) {
                zip.putNextEntry(ZipEntry("Pack/Song/"+name))
                ctx.assets.open("demo/StepMania 5/Goin' Under/"+name).use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        val first = tracks.import(output.toByteArray().inputStream()).single()
        val second = Tracks(ctx).local().single()
        check(first.id == second.id && second.song.charts.size == 5)
        check(second.audio().contentEquals(tracks.demo().audio()))
        check(runCatching { tracks.import(byteArrayOf(1,2).inputStream()) }.isFailure)
        check(tracks.local().single().id == first.id)
    }
}
