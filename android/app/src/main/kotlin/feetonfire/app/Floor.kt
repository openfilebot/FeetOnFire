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
    private val pause: () -> Unit, private val finish: () -> Unit) : View(context) {
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val colors = intArrayOf(0xffff5384.toInt(),0xff45deff.toInt(),0xffffc74a.toInt(),0xff84f892.toInt())
    private val arrows = arrayOf("←","↓","↑","→")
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
    private var from = 0
    private var done = false
    private val rect = RectF()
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
    fun release() { stopped = true; done = true; music.release(); picture?.recycle() }
    fun key(lane: Int, down: Boolean, at: Long) {
        if (stopped || pending) return
        if (down) keys.add(lane) else keys.remove(lane)
        run.input(lane, lane in keys || lane in fingers.values, time(at))
    }
    private val wide get() = width > height * 1.3f && options.pad
    private val field get() = if (wide) width * .62f else width.toFloat()
    private val high get() = if (!wide && options.pad) height * .72f else height.toFloat()
    private val unit get() = min(field / 4.6f, high / 6.8f)
    private fun x(i: Int) = field / 2 + (i - 1.5f) * unit
    private fun padX(i: Int) = if (wide) width * .81f + intArrayOf(-1,0,0,1)[i] * padSize else (i+.5f)*width/4
    private fun padY(i: Int) = if (wide) height*.54f + intArrayOf(0,1,-1,0)[i] * padSize else height*.86f
    private val padSize get() = if (wide) min(width*.116f,height*.26f) else min(width*.24f,height*.23f)
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (stopped || pending) return true
        val index = e.actionIndex
        val id = e.getPointerId(index)
        val now = time(e.eventTime)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val px = e.getX(index); val py = e.getY(index)
                if (px > width - 60*resources.displayMetrics.density && py < 60*resources.displayMetrics.density) { pause(); return true }
                val lane = if (options.pad && (wide && px > field || !wide && py > high))
                    (0..3).minBy { hypot(px-padX(it),py-padY(it)) }
                else floor((px-field/2)/unit+2).toInt().coerceIn(0,3)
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
    private fun Canvas.label(s: String, x: Float, y: Float, size: Float, colour: Int = Color.WHITE) {
        ink.color = colour; ink.textSize = size
        drawText(s,x,y-(ink.ascent()+ink.descent())/2,ink)
    }
    private fun Canvas.tile(x: Float, y: Float, size: Float, color: Int, text: String, lit: Boolean, custom: Bitmap? = null) {
        val r = size * .44f
        rect.set(x-r,y-r,x+r,y+r)
        ink.color = if (lit) color else 0xee172033.toInt()
        drawRoundRect(rect,r*.38f,r*.38f,ink)
        if (custom != null) drawBitmap(custom,null,rect,null)
        label(text,x,y,size*.64f,if (lit) 0xff081120.toInt() else color)
    }
    override fun onDraw(c: Canvas) {
        c.drawColor(0xff080d1b.toInt())
        if (done || stopped) return
        if (pending) { postInvalidateOnAnimation(); return }
        val t = time(SystemClock.uptimeMillis())
        run.advance(t - .016)
        val visual = t + options.lead * rate / 1000.0
        val u = unit
        val target = if (options.reverse) high-u*.72f else u*1.32f
        val velocity = (if (options.reverse) -1 else 1) * high * options.speed / 500f
        fun y(at: Double) = target + (at - visual).toFloat() * velocity
        val bg = gear["Stage"] ?: picture
        if (bg != null) {
            rect.set(0f,0f,width.toFloat(),height.toFloat())
            ink.alpha = options.dim*255/100
            c.drawBitmap(bg,null,rect,ink); ink.alpha = 255
        }
        gear["Dancer"]?.let {
            val cy = high*.55f + sin(t*8).toFloat()*u*.14f
            rect.set(field*.5f-u*2,cy-u*2,field*.5f+u*2,cy+u*2)
            c.drawBitmap(it,null,rect,null)
        }
        for (lane in 0..3) {
            ink.color = 0x55081224
            c.drawRect(x(lane)-u*.485f,0f,x(lane)+u*.485f,high,ink)
            c.tile(x(lane),target,u,colors[lane],arrows[lane],run.held[lane])
            if (options.pad) c.tile(padX(lane),padY(lane),padSize,colors[lane],arrows[lane],run.held[lane],gear["Pad"])
        }
        c.save()
        c.clipRect(0f,u*.63f,field,high)
        while (from < run.notes.size && run.notes[from].end < t - 1) from++
        for (i in from until run.notes.size) {
            val n = run.notes[i]
            if (n.time > visual + high / abs(velocity) + 1) break
            if (run.result[i] >= 0 && n.end <= t || run.result[i] >= 0 && n.end == n.time) continue
            val px = x(n.lane)
            val py = y(n.time)
            val color = colors[n.lane]
            if (n.end > n.time) {
                ink.color = color; ink.alpha = 155
                val a = if (run.result[i] >= 0) target else py
                val b = y(n.end)
                c.drawRoundRect(px-u*.16f,min(a,b),px+u*.16f,max(a,b),u*.08f,u*.08f,ink)
                ink.alpha = 255
                if (n.kind == Kind.ROLL) {
                    ink.color = Color.WHITE
                    var stripe = max(0f,min(a,b))
                    while (stripe < min(high,max(a,b))) { c.drawRect(px-u*.16f,stripe,px+u*.16f,stripe+3,ink); stripe += max(1f,u*.17f) }
                }
            }
            if (run.result[i] < 0) {
                val sign = when (n.kind) { Kind.MINE -> "×"; Kind.LIFT -> "L"; else -> arrows[n.lane] }
                c.tile(px,py,u*.85f,if (n.kind == Kind.MINE) Color.RED else color,sign,true,gear["Note"])
            }
        }
        c.restore()
        ink.color = 0xff0b1325.toInt(); c.drawRect(0f,0f,field,u*.62f,ink)
        ink.color = if (run.life < .2) Color.RED else 0xff76f7c0.toInt()
        c.drawRect(0f,0f,field*run.life.toFloat(),u*.06f,ink)
        c.label(run.score.toString(),field*.25f,u*.35f,u*.24f)
        c.label(if (run.autoplay) "WATCH" else run.combo.toString()+" COMBO",field*.68f,u*.35f,u*.21f)
        c.label("Ⅱ",width-26*resources.displayMetrics.density,24*resources.displayMetrics.density,19*resources.displayMetrics.density)
        if (t-run.flash < .45) c.label(run.call,field*.5f,high*.52f,u*.39f)
        if (first-t in .3..3.0) c.label(ceil(first-t).toInt().toString(),field*.5f,high*.57f,u*.7f)
        if (run.complete(t)) { post { if (!stopped && !done) { done = true; finish() } } } else postInvalidateOnAnimation()
    }
}
