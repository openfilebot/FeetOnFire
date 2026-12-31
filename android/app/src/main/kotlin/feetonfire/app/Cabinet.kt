package feetonfire.app

import android.graphics.*
import android.os.SystemClock
import android.view.*
import feetonfire.dance.*
import kotlin.math.*

/** Pad and touch share the same state machine. The worker only prepares cover art and previews. */
internal class Cabinet(val app:MainActivity):View(app) {
    enum class Screen { TITLE, MODE, WHEEL, CHECK, READY, OPTIONS, SECTION, EXPLORE, FREE, RESULT, NAME }
    var screen=Screen.TITLE
    val modes=listOf("Arcade","Practice","Explore","Free step","Library","Settings")
    val sorts=listOf("Title","Most played","Favorites","Pack","Review due")
    var mode=0
    var sort=app.num("wheelSort",0)
    var songs=listOf<Track>()
    var index=0
    var level=0
    val track get()=songs[index]
    val chart get()=track.song.charts[level]
    var cursor=0
    var checked=0
    var section:Int?=null
    var speed=100
    var watch=false
    var sections=listOf<Int>()
    var rows=listOf<List<Step>>()
    var result:Run?=null
    var record=false
    var saved=false
    var letters=app.prefs.getString("initials","AAA").orEmpty().padEnd(3,'A').take(3)
    var beatText="Step to begin"
    var recent=""
    private val times=mutableListOf<Long>()
    val settings=listOf("Scroll","Timing","Visual lead","Volume","Reverse","Hide pad","No fail","Favorite")
    val low=intArrayOf(50,-1000,-300,0)
    val high=intArrayOf(600,1000,300,100)
    val defaults=intArrayOf(200,0,0,90)
    val increment=intArrayOf(25,5,5,5)
    val units=listOf("%"," ms"," ms","%")
    var jacket:Bitmap?=null
    @Volatile var request=0
    var entered=0L
    var moved=0L
    var direction=0
    var demo: Arena?=null
    lateinit var stage:Arena
    private var suspended=false
    private fun sound(confirm:Boolean=false){
        if(app.num("Volume",90)>0 && !app.flag("Mute menus")) playSoundEffect(if(confirm) SoundEffectConstants.CLICK else SoundEffectConstants.NAVIGATION_DOWN)
    }
    private var homeMode=0
    private val renderer=Marquee(this)
    val now get()=SystemClock.uptimeMillis()
    val age get()=now-entered
    val pairs=listOf(6,3,9,5,10,12)
    private val chords=intArrayOf(6,3,9)
    private fun chord(i:Int)=app.num("chord"+i,chords[i])
    fun pairName(mask:Int)=(0..3).filter { mask and (1 shl it)!=0 }.joinToString("+"){Run.directions[it]}
    fun chordName(i:Int)=pairName(chord(i))
    fun changeChord(i:Int,value:Int){
        val edit=app.prefs.edit()
        for(j in 0..2) if(j!=i && chord(j)==value) edit.putInt("chord"+j,chord(i))
        edit.putInt("chord"+i,value).apply()
    }
    private var held=0
    private var pending=-1
    private var locked=false
    private var heldSince=0L
    private var startHeld=false
    private var touchY=0f
    private var dragging=false
    private val repeatStep=object:Runnable {
        override fun run(){
            if(pending<0 || locked || suspended || !app.arcade) return
            val key=pending
            repeated=true
            move(key)
            if(pending==key) postDelayed(this,if(now-heldSince>1400) 66L else 170L)
        }
    }
    private val longStart=Runnable {
        if((startHeld || chordPending) && screen==Screen.WHEEL){ startHeld=false; chordPending=false; go(Screen.OPTIONS) }
    }
    private val autoMusic=Runnable { if(app.arcade && !suspended && songs.isNotEmpty()) app.sample(track,request,true) }
    private val countdown=Runnable {
        if(app.arcade && !suspended && screen==Screen.READY) app.play(track,chart,section,speed,watch,true)
    }
    private val cycle=Runnable { if(app.arcade && !suspended && screen==Screen.TITLE) go(Screen.TITLE) }
    var errorMessage=""
    var demoStart=0.0
    var demoAt=0L
    private var chordPending=false
    private var repeated=false
    private fun reset(){
        removeCallbacks(repeatStep); removeCallbacks(longStart)
        pending=-1; held=0; locked=false; startHeld=false;chordPending=false;repeated=false
    }
    fun leave(){
        reset(); removeCallbacks(cycle); request++; removeCallbacks(autoMusic); removeCallbacks(countdown); app.stopSample()
    }
    fun suspendMenu(){ suspended=true; leave() }
    fun resumeMenu(){ if(suspended){ suspended=false; go(screen,cursor) } }
    private fun preview(){
        request++; removeCallbacks(autoMusic); app.stopSample()
        jacket=null
        app.sample(track,request,false)
        if(!app.flag("Mute menus") && (screen==Screen.WHEEL || screen==Screen.TITLE)) postDelayed(autoMusic,if(screen==Screen.TITLE) 350L else 420L)
    }
    private fun order(keep:String?){
        val all=app.tracks.values.sortedBy { it.song.title.lowercase() }
        songs=when(sort){
            1 -> all.sortedByDescending { app.num("plays:"+it.id,0) }
            2 -> all.filter { app.flag("heart:"+it.id) }
            3 -> all.sortedBy { it.pack.lowercase() }
            4 -> all.filter { t -> t.song.charts.any { c -> c.sections.keys.any { app.review(t,c,it).due in 1..System.currentTimeMillis() } } }
            else -> all
        }
        if(songs.isEmpty()){ app.note("No songs in "+sorts[sort]+". Showing all songs."); sort=0; songs=all }
        index=songs.indexOfFirst { it.id==keep }.coerceAtLeast(0)
        level=app.num("wheelLevel:"+track.id,app.num("wheelLevel",0)).coerceIn(track.song.charts.indices)
        app.prefs.edit().putInt("wheelSort",sort).apply()
    }
    fun open(target:Screen=Screen.TITLE){
        if(app.tracks.isEmpty()){app.home();return}
        if(!::stage.isInitialized) {
            val seed=app.tracks.values.first().song.charts.first()
            stage=Arena(Run(seed.steps,true),Options(false,0,0,200,0,0,true,true,false),null,emptyMap(),"","",false,1f)
        }
        order(app.prefs.getString("wheelSong",songs.getOrNull(index)?.id))
        app.showCabinet()
        if(target==Screen.WHEEL && mode>2) mode=0
        go(target,if(target==Screen.MODE) homeMode else 0)
    }
    private fun remember(){
        app.prefs.edit().putString("wheelSong",track.id).putInt("wheelLevel",level)
            .putInt("wheelLevel:"+track.id,level).apply()
    }
    fun go(next:Screen,at:Int=0){
        leave(); suspended=false; screen=next; entered=now; moved=0; cursor=at
        demo?.release(); demo=null
        if(next==Screen.TITLE || next==Screen.WHEEL || next==Screen.READY) preview()
        if(next==Screen.TITLE) {
            demoAt=now; demoStart=track.song.sample; postDelayed(cycle,15000)
            val c=track.song.charts.minBy { abs(it.meter-6) }
            demo=Arena(Run(c.steps,true),Options(false,0,0,200,0,0,true,true,false),null,emptyMap(),track.song.title,c.name,false,1f)
        }
        if(next==Screen.CHECK) checked=0
        if(next==Screen.FREE){times.clear();recent="";beatText="Step to begin"}
        if(next==Screen.READY) {errorMessage="";post(countdown)}
        contentDescription=next.name+"  "+track.song.title+"  "+chart.name
        invalidate()
    }
    fun changeSort(){
        if(screen!=Screen.WHEEL)return
        val id=track.id
        do { sort=(sort+1)%sorts.size } while(sort==2 && app.tracks.keys.none { app.flag("heart:"+it) })
        order(id); remember(); preview()
    }
    fun best()=app.prefs.getString("table"+id(track,chart),"").orEmpty().lineSequence().first().substringBefore('|').toIntOrNull() ?: 0
    private fun prepare(){
        if(!app.learning && !watch) go(Screen.CHECK)
        else if(mode==3) go(Screen.FREE) else go(Screen.READY)
    }
    fun confirm(){
        sound(true)
        when(screen){
            Screen.TITLE -> go(Screen.MODE,homeMode)
            Screen.MODE -> {
                homeMode=cursor; mode=cursor
                when(mode){
                    3 -> {watch=false;prepare()}
                    4 -> app.home()
                    5 -> app.settings()
                    else -> go(Screen.WHEEL)
                }
            }
            Screen.WHEEL -> {
                remember(); section=null; speed=100; watch=false
                when(mode){
                    1 -> { sections=chart.sections.keys.toList()
                        if(sections.isEmpty())return
                        speed=app.review(track,chart,sections.first()).speed; go(Screen.SECTION) }
                    2 -> { rows=chart.steps.groupBy { it.time }.values.toList(); go(Screen.EXPLORE) }
                    else -> prepare()
                }
            }
            Screen.SECTION -> { section=sections[cursor]; watch=false; prepare() }
            Screen.EXPLORE -> { section=floor(rows[cursor][0].time/15).toInt().takeIf { it in chart.sections }
                speed=60; watch=true; prepare() }
            Screen.OPTIONS -> go(Screen.WHEEL)
            Screen.RESULT -> when(cursor){
                0 -> go(Screen.WHEEL)
                1 -> prepare()
                2 -> if(record && !saved)go(Screen.NAME)
            }
            Screen.NAME -> {
                val r=result ?: return
                val key="table"+id(track,chart)
                val old=app.prefs.getString(key,"").orEmpty().lines().filter{it.isNotBlank()}
                val entry=r.score.toString()+"|"+letters+"|"+r.grade+"|"+r.stars
                val table=(old+entry).sortedByDescending { it.substringBefore('|').toInt() }.take(10)
                app.prefs.edit().putString(key,table.joinToString("\n")).putString("initials",letters).apply()
                saved=true; go(Screen.RESULT)
            }
            Screen.FREE -> go(Screen.MODE,3)
            else -> Unit
        }
    }
    fun cancel(){
        sound()
        when(screen){
            Screen.TITLE -> app.finish()
            Screen.MODE -> go(Screen.TITLE)
            Screen.WHEEL,Screen.FREE -> go(Screen.MODE,homeMode)
            Screen.CHECK,Screen.READY -> if(mode==3) go(Screen.MODE,3) else go(Screen.WHEEL)
            Screen.NAME -> go(Screen.RESULT)
            else -> go(Screen.WHEEL)
        }
    }
    fun evaluate(t:Track,c:Chart,r:Run,k:Int?,at:Int){
        result=r; saved=false
        val key=id(t,c)
        val table=app.prefs.getString("table"+key,"").orEmpty().lines().filter{it.isNotBlank()}
        record=!r.failed && !r.noFail && !r.autoplay && k==null &&
            (table.size<10 || r.score>table.last().substringBefore('|').toInt())
        if(k!=null && !r.autoplay){
            val sub=key+":"+k
            val review=app.review(t,c,k).copy(speed=at).after(r.percent,System.currentTimeMillis())
            speed=review.speed
            app.prefs.edit().putInt("speed"+sub,speed).putInt("streak"+sub,review.streak).putLong("due"+sub,review.due).apply()
        }
        app.showCabinet(); go(Screen.RESULT)
    }
    fun option(i:Int):String=if(i<4) app.num(settings[i],defaults[i]).toString()+units[i]
        else if(app.flag(if(i==7)"heart:"+track.id else settings[i]))"On" else "Off"
    fun move(lane:Int){
        if(screen!=Screen.READY && screen!=Screen.FREE) sound()
        val d=if(lane==1 || lane==3)1 else -1
        val vertical=lane==1 || lane==2
        moved=if(vertical)now else 0; direction=d
        when(screen){
            Screen.TITLE -> confirm()
            Screen.MODE -> cursor=(cursor+d).mod(modes.size)
            Screen.WHEEL -> {
                if(vertical){
                    if(songs.size==1){moved=0;return}
                    index=(index+d).mod(songs.size)
                    level=app.num("wheelLevel:"+track.id,level).coerceIn(track.song.charts.indices)
                    preview()
                }else level=(level+d).mod(track.song.charts.size)
                remember()
                contentDescription=track.song.title+"  "+chart.name+"  "+chart.meter
            }
            Screen.OPTIONS -> if(vertical) cursor=(cursor+d).mod(settings.size) else {
                val name=if(cursor==7)"heart:"+track.id else settings[cursor]
                val edit=app.prefs.edit()
                if(cursor<4) edit.putInt(name,(app.num(name,defaults[cursor])+d*increment[cursor]).coerceIn(low[cursor],high[cursor]))
                else edit.putBoolean(name,!app.flag(name))
                edit.apply()
            }
            Screen.CHECK -> if(lane==checked && ++checked==4){app.learning=true;prepare()}
            Screen.SECTION -> if(vertical) {
                cursor=(cursor+d).mod(sections.size); speed=app.review(track,chart,sections[cursor]).speed
            } else speed=(speed+d*5).coerceIn(50,100)
            Screen.EXPLORE -> cursor=(cursor+d*(if(vertical)1 else 8)).coerceIn(rows.indices)
            Screen.FREE -> {
                if(times.isNotEmpty() && now-times.last()>2000)times.clear()
                times+=now; if(times.size>9)times.removeAt(0)
                if(times.size>1)beatText=(60000L*(times.size-1)/max(1L,now-times.first())).toString()+" BPM"
                recent=(recent+listOf("←","↓","↑","→")[lane]+" ").takeLast(24)
            }
            Screen.RESULT -> cursor=(cursor+d).mod(if(record && !saved)3 else 2)
            Screen.NAME -> if(vertical) letters=letters.replaceRange(cursor,cursor+1,('A'+(letters[cursor]-'A'-d).mod(26)).toString())
                else cursor=(cursor+d).mod(3)
            Screen.READY -> Unit
        }
        invalidate()
    }
    fun step(lane:Int,down:Boolean){
        val bit=1 shl lane
        if(down){
            if(held and bit!=0)return
            held=held or bit
            if(locked)return
            if(held!=bit){
                pending=-1; removeCallbacks(repeatStep); locked=true
                when(held){
                    chord(0)->if(screen==Screen.WHEEL){chordPending=true;postDelayed(longStart,600)}else confirm()
                    chord(1)->cancel()
                    chord(2)->changeSort()
                }
                return
            }
            if(screen==Screen.FREE || screen==Screen.CHECK){move(lane);return}
            pending=lane; heldSince=now; repeated=false
            if(screen!=Screen.TITLE && screen!=Screen.READY)postDelayed(repeatStep,380)
        } else {
            held=held and bit.inv()
            if(chordPending){chordPending=false; removeCallbacks(longStart);confirm();return}
            if(held==0)locked=false
            if(pending==lane){
                pending=-1;removeCallbacks(repeatStep)
                if(!repeated)move(lane)
            }
        }
    }
    fun button(e:KeyEvent):Boolean {
        val code=e.keyCode
        if((0..3).any {app.num("key"+it,app.defaults[it])==code})return false
        val action=when(code){
            app.num("key4",app.defaults[4]),KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.KEYCODE_BUTTON_A,KeyEvent.KEYCODE_SPACE -> 0
            app.num("key5",app.defaults[5]),KeyEvent.KEYCODE_ESCAPE,KeyEvent.KEYCODE_BUTTON_B -> 1
            else -> return false
        }
        if(e.repeatCount!=0)return true
        if(e.action==KeyEvent.ACTION_DOWN){
            if(action==1)cancel() else {startHeld=true;postDelayed(longStart,600)}
        }else if(e.action==KeyEvent.ACTION_UP && action==0 && startHeld){
            startHeld=false; removeCallbacks(longStart); confirm()
        }
        return true
    }
    override fun onTouchEvent(e:MotionEvent):Boolean{
        when(e.actionMasked){
            MotionEvent.ACTION_DOWN->{touchY=e.y;dragging=false}
            MotionEvent.ACTION_MOVE-> if(screen==Screen.WHEEL || screen==Screen.MODE || screen==Screen.SECTION || screen==Screen.EXPLORE){
                if(abs(e.y-touchY)>height*.085f){move(if(e.y<touchY)1 else 2);touchY=e.y;dragging=true}
            }
            MotionEvent.ACTION_UP-> if(!dragging)renderer.tap(e.x,e.y)
        }
        return true
    }
    override fun onDraw(canvas:Canvas){
        if(!::stage.isInitialized || width<=0 || height<=0)return
        renderer.draw(canvas,width,height)
        if(!suspended && app.arcade)postInvalidateOnAnimation()
    }
}
