package feetonfire.app

import android.content.Context
import android.graphics.*
import android.media.MediaPlayer
import android.os.SystemClock
import android.view.*
import feetonfire.dance.*
import kotlin.math.*

data class Options(
    val reverse: Boolean, val offset: Int, val lead: Int, val speed: Int, val dim: Int,
    val volume: Int, val noFail: Boolean, val auto: Boolean, val pad: Boolean
)

class Floor(context: Context, val run: Run, private val music: MediaPlayer, private val options: Options,
    private val rate: Float, private val practice: Boolean, private val picture: Bitmap?, private val gear: Map<String,Bitmap>,
    private val pause: () -> Unit, private val finish: () -> Unit, title: String, difficulty: String) : View(context) {
    private val arena = Arena(run,options,picture,gear,title,difficulty,practice,rate)
    private val fingers = mutableMapOf<Int,Int>()
    private val keys = mutableSetOf<Int>()
    private val first = run.notes.first().time
    private val cue = if (practice) first - 2.5 * rate else min(-1.0, first - 2.5 * rate)
    private var startAt = 0L
    private var anchor = 0L
    private var seconds = cue
    private var playing = false
    private var ended = false
    private var stopped = true
    private var pending = false
    private var done = false
    init {
        keepScreenOn = true
        isFocusableInTouchMode = true
        music.setVolume(options.volume / 100f, options.volume / 100f)
        music.setOnCompletionListener { ended = true }
        music.setOnSeekCompleteListener { pending = false; if (!stopped) begin() }
        if (cue > 0) {
            pending = true
            music.seekTo((cue * 1000).toLong(), MediaPlayer.SEEK_CLOSEST)
        }
    }
    fun resumeGame() {
        if (done || !stopped) return
        stopped = false
        if (!pending) begin()
        postInvalidateOnAnimation()
    }
    private fun begin() {
        anchor = SystemClock.uptimeMillis()
        startAt = anchor + (max(0.0, -seconds) * 1000 / rate).roundToLong()
        if (seconds >= 0 && !ended) play()
    }
    private fun play() {
        music.playbackParams = music.playbackParams.setSpeed(rate).setPitch(1f)
        music.start()
        playing = true
    }
    private fun time(at: Long): Double {
        if (stopped || pending) return seconds
        val now = SystemClock.uptimeMillis()
        if (!playing && !ended && now >= startAt) play()
        if (playing && !ended) {
            val stamp = music.timestamp
            seconds = if (stamp != null && stamp.mediaClockRate > 0f)
                stamp.anchorMediaTimeUs / 1e6 + (System.nanoTime() - stamp.anchorSystemNanoTime) / 1e9 * stamp.mediaClockRate
            else music.currentPosition / 1000.0
        } else seconds += (now - anchor) * rate / 1000.0
        anchor = now
        return seconds + (at - now + options.offset) * rate / 1000.0
    }
    fun freeze() {
        if (stopped) return
        time(SystemClock.uptimeMillis())
        stopped = true
        if (playing && !ended) music.pause()
        playing = false
        fingers.clear(); keys.clear()
        for (lane in 0..3) run.input(lane,false,seconds)
    }
    fun release() { stopped = true; done = true; music.release(); arena.release(); picture?.recycle() }
    fun key(lane: Int, down: Boolean, at: Long) {
        if (stopped || pending) return
        if (down) keys.add(lane) else keys.remove(lane)
        run.input(lane, lane in keys || lane in fingers.values, time(at))
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (stopped || pending) return true
        val index = e.actionIndex
        val id = e.getPointerId(index)
        val now = time(e.eventTime)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val px = e.getX(index); val py = e.getY(index)
                if (arena.pauseHit(px,py) || (px > width - 48*resources.displayMetrics.density && py < 48*resources.displayMetrics.density)) { pause(); return true }
                val lane = arena.lane(px,py)
                fingers[id] = lane
                run.input(lane,true,now)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> fingers.remove(id)?.let {
                if (it !in keys && it !in fingers.values) run.input(it,false,now)
            }
            MotionEvent.ACTION_CANCEL -> { fingers.clear(); for (i in 0..3) if (i !in keys) run.input(i,false,now) }
        }
        return true
    }
    override fun onDraw(c: Canvas) {
        if (done) return
        val t = time(SystemClock.uptimeMillis())
        if (!stopped && !pending) run.advance(t - .016)
        arena.draw(c,width,height,t)
        if (stopped || pending) return
        if (run.complete(t)) post { if (!stopped && !done) { done = true; finish() } }
        else postInvalidateOnAnimation()
    }
}
