package feetonfire.app

import android.graphics.*
import android.os.Looper
import android.view.*
import feetonfire.dance.*
import feetonfire.app.Cabinet.Screen
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*
import org.robolectric.shadows.ShadowMediaPlayer
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[35],qualifiers="w800dp-h450dp-land-xhdpi")
class CabinetTest {
    private val loop get()=shadowOf(Looper.getMainLooper())
    private fun waitUntil(f:()->Boolean){
        repeat(450){
            loop.idle()
            if(f())return
            Thread.sleep(10)
        }
        error("Timed out waiting for Android screen")
    }
    private fun draw(c:Cabinet,name:String,w:Int=1600,h:Int=900){
        c.entered=c.now-900; c.moved=c.now-500
        c.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
        c.layout(0,0,w,h)
        val b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        c.draw(Canvas(b))
        File("build/cabinet-"+name+".png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG,100,it) }
        b.recycle()
    }
    private fun key(a:MainActivity,k:Int,down:Boolean){ a.dispatchKeyEvent(KeyEvent(if(down)0 else 1,k)) }
    private fun tap(a:MainActivity,k:Int){key(a,k,true);key(a,k,false)}
    private fun pair(a:MainActivity,x:Int,y:Int){
        key(a,x,true);key(a,y,true);key(a,x,false);key(a,y,false)
    }
    @Test fun padLoop(){
        ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(125000,0) }
        val ctl=Robolectric.buildActivity(MainActivity::class.java).setup()
        val a=ctl.get()
        waitUntil { a.arcade }
        val c=a.cabinet
        val left=21; val right=22; val up=19; val down=20
        fun start()=pair(a,up,down)
        check(c.screen==Screen.TITLE)
        draw(c,"title")
        start();check(c.screen==Screen.MODE);draw(c,"mode")
        start();check(c.screen==Screen.WHEEL)
        repeat(3){tap(a,right)}
        check(c.chart.name=="Hard")
        waitUntil { c.jacket!=null }
        draw(c,"wheel");draw(c,"phone",1080,2400)
        key(a,66,true);loop.idleFor(650,TimeUnit.MILLISECONDS);key(a,66,false)
        check(c.screen==Screen.OPTIONS)
        tap(a,right);check(a.num("Scroll",0)==225)
        start();check(c.screen==Screen.WHEEL)
        start();check(c.screen==Screen.CHECK)
        for(k in listOf(left,down,up,right)) tap(a,k)
        check(c.screen==Screen.READY)
        waitUntil { c.jacket!=null };draw(c,"ready")
        loop.idleFor(2400,TimeUnit.MILLISECONDS)
        fun floor()=a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as? Floor
        waitUntil { floor()!=null }
        val f=floor()!!
        val r=f.run
        // Advance the test clock through the actual chart, not the audio backend.
        val events=mutableListOf<Triple<Double,Int,Boolean>>()
        for((i,n) in r.notes.withIndex()){
            if(n.kind==Kind.MINE || i%107==1)continue
            val at=n.time+(i%7-3)*.011
            events+=Triple(at,n.lane,true)
            events+=Triple(if(n.end>n.time)n.end+.02 else at+.05,n.lane,false)
        }
        for((at,i,d) in events.sortedBy{it.first}) { r.advance(at-.016);r.input(i,d,at) }
        fun set(name:String,value:Any)=Floor::class.java.getDeclaredField(name).apply {isAccessible=true}.set(f,value)
        set("ended",true);set("seconds",c.chart.last+1);set("anchor",c.now)
        f.layout(0,0,1600,900)
        f.draw(Canvas(Bitmap.createBitmap(1600,900,Bitmap.Config.ARGB_8888)))
        waitUntil { a.arcade && c.screen==Screen.RESULT }
        draw(c,"result");check(c.record)
        tap(a,up);start();check(c.screen==Screen.NAME)
        tap(a,up);tap(a,right);tap(a,down);start()
        check(c.saved && c.best()==r.score)
        start();check(c.screen==Screen.WHEEL && c.chart.name=="Hard")
        pair(a,left,down);check(c.screen==Screen.MODE)
        tap(a,down);start();start();check(c.screen==Screen.SECTION)
        tap(a,right);check(c.speed==80)
        pair(a,left,down);pair(a,left,down);tap(a,down);start();start()
        check(c.screen==Screen.EXPLORE);tap(a,down);check(c.cursor==1)
        pair(a,left,down);pair(a,left,down);tap(a,down);start()
        check(c.screen==Screen.FREE);tap(a,left);check(c.recent.isNotBlank());start()
        check(c.screen==Screen.MODE)
        ctl.pause().stop().destroy()
    }
    @Test fun previewDebounceAndExit(){
        ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(125000,0) }
        val ctl=Robolectric.buildActivity(MainActivity::class.java).setup()
        val a=ctl.get()
        waitUntil { a.arcade }
        val c=a.cabinet
        val t=c.track
        val audio=java.util.concurrent.CopyOnWriteArrayList<String>()
        a.tracks[t.id]=t.copy(audio={audio.add("old");t.audio()})
        a.tracks["other"]=t.copy(id="other",song=t.song.copy(title="Z"),audio={audio.add("new");t.audio()})
        c.open(Screen.WHEEL)
        loop.idleFor(200,TimeUnit.MILLISECONDS)
        tap(a,20)
        loop.idleFor(300,TimeUnit.MILLISECONDS)
        check(audio.isEmpty())
        loop.idleFor(170,TimeUnit.MILLISECONDS)
        waitUntil {audio.size==1}
        check(audio.single()=="new")
        tap(a,19);c.cancel()
        loop.idleFor(600,TimeUnit.MILLISECONDS)
        check(audio.size==1 && c.screen==Screen.MODE)
        ctl.pause().stop().destroy()
    }
    @Test fun wheelNavigation(){
        ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(125000,0) }
        val ctl=Robolectric.buildActivity(MainActivity::class.java).setup()
        val a=ctl.get()
        waitUntil { a.arcade }
        val c=a.cabinet
        val original=c.track
        for(s in listOf("After Hours","Blue Shift","Midnight Signal","Night Line","Static Sky","Westbound"))
            a.tracks[s]=original.copy(id=s,song=original.song.copy(title=s))
        c.open(Screen.WHEEL);val start=c.index
        repeat(c.songs.size){tap(a,19)};check(c.index==start)
        tap(a,20);check(c.index==start+1)
        tap(a,19);check(c.track.id==original.id)
        repeat(3){tap(a,22)}
        waitUntil { c.jacket!=null };draw(c,"example");draw(c,"example-phone",1080,2400)
        draw(c,"tablet",1200,1600)
        key(a,20,true);loop.idleFor(960,TimeUnit.MILLISECONDS);key(a,20,false)
        check(c.index!=start)
        pair(a,21,22);check(c.sort==1)
        key(a,19,true);key(a,20,true);loop.idleFor(660,TimeUnit.MILLISECONDS);key(a,19,false);key(a,20,false)
        check(c.screen==Screen.OPTIONS);pair(a,21,20)
        c.changeChord(0,5);pair(a,21,19);check(c.screen==Screen.CHECK)
        ctl.pause().stop().destroy()
    }
}
