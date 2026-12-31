package feetonfire.app

import android.graphics.*
import feetonfire.app.Cabinet.Screen
import feetonfire.dance.*
import kotlin.math.*

/** Wide cabinets and portrait phones use the same logical actions and independently laid-out hit areas. */
internal class Marquee(private val ui:Cabinet) {
    private val ink=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        textAlign=Paint.Align.CENTER; strokeCap=Paint.Cap.ROUND; strokeJoin=Paint.Join.ROUND
        typeface=Typeface.create("sans-serif-condensed",Typeface.BOLD)
    }
    private val white=Color.WHITE
    private val cyan=0xff61eaff.toInt()
    private val pink=0xffff508b.toInt()
    private val gold=0xffffcf58.toInt()
    private val green=0xff64ffb1.toInt()
    private val dim=0xffbfc6ed.toInt()
    private val black=0xff090a21.toInt()
    private val glass=0xe40a0b20.toInt()
    private val palette=intArrayOf(green,cyan,gold,pink,0xffc59bff.toInt())
    private val touches=mutableListOf<Pair<RectF,()->Unit>>()
    private var sc=1f
    private var ox=0f
    private var oy=0f
    private var w=0f
    private var h=0f
    private var m=0f
    private var wide=false
    private val fmt=java.text.NumberFormat.getIntegerInstance(java.util.Locale.US)
    private fun paint(color:Int,line:Float=0f):Paint {
        ink.color=color; ink.style=if(line>0) Paint.Style.STROKE else Paint.Style.FILL
        ink.strokeWidth=line;return ink
    }
    private fun Canvas.label(text:String,x:Float,y:Float,size:Float,col:Int=white,maxW:Float=w,display:Boolean=false){
        if(text.isBlank())return
        val map=Letters.glyph
        if(display && text.all { it.uppercaseChar() in map }){
            var width=0f
            for(ch in text)width+=map.getValue(ch.uppercaseChar()).second
            val s=min(size,maxW/width)
            save();translate(x,y-s/2);scale(s,s);skew(-.09f,0f);translate(.185f-width/2,0f)
            paint(col,.127f)
            for(ch in text){val g=map.getValue(ch.uppercaseChar());drawPath(g.first,ink);translate(g.second,0f)}
            restore()
        }else{
            paint(col);ink.textSize=size*1.24f
            ink.textScaleX=min(1f,maxW/ink.measureText(text))
            drawText(text,x,y-(ink.ascent()+ink.descent())/2,ink)
            ink.textScaleX=1f
        }
    }
    private fun Canvas.panel(x:Float,y:Float,b:Float,a:Float,bg:Int,edge:Int=0,action:(()->Unit)?=null){
        val r=RectF(x-b/2,y-a/2,x+b/2,y+a/2)
        drawRoundRect(r,15f,15f,paint(bg))
        if(edge!=0) drawRoundRect(r,15f,15f,paint(edge,3f))
        if(action!=null)touches+=r to action
    }
    private fun Canvas.key(s:String,x:Float,y:Float,b:Float,a:Float,selected:Boolean=false,action:()->Unit){
        panel(x,y,b,a,if(selected)cyan else glass,if(selected)white else 0x906f81bc.toInt(),action)
        label(s,x,y,min(a*.39f,32f),if(selected)black else white,b-24,true)
    }
    private fun Canvas.bottom(vararg labels:Pair<String,()->Unit>){
        val b=(w-58)/labels.size
        labels.forEachIndexed { i,(s,f)->key(s,29+b*(i+.5f),h-67,b-12,93f,i==labels.lastIndex,f) }
    }
    private fun Canvas.head(s:String,right:String){
        label(s,m,68f,45f,white,w*.53f,true)
        key("Back",w*.096f,66f,w*.15f,74f,false,ui::cancel)
        label(right,w*.865f,66f,23f,cyan,w*.225f,true)
    }
    private fun Canvas.art(x:Float,y:Float,b:Float,a:Float){
        val img=ui.jacket
        panel(x,y,b+12,a+12,black,cyan)
        if(img!=null) {
            val k=min(b/img.width,a/img.height)
            val dx=k*img.width/2;val dy=k*img.height/2
            drawBitmap(img,null,RectF(x-dx,y-dy,x+dx,y+dy),paint(white))
        }else label("FOF",x,y,a*.27f,pink,b*.8f,true)
    }
    fun tap(x:Float,y:Float){
        val target=touches.lastOrNull { it.first.contains((x-ox)/sc,(y-oy)/sc) }
        if(target!=null)target.second() else if(ui.screen==Screen.TITLE)ui.confirm()
    }
    private fun Canvas.title(){
        if(ui.age<5200){

            panel(m,h*.445f,w*.87f,min(410f,h*.41f),0xdf09051d.toInt())
            label("FEET",m,h*.36f,123f,white,w*.74f,true)
            label("ON FIRE",m,h*.36f+153,128f,pink,w*.78f,true)
        }
        val y=if(ui.age<5200)h*.785f else h*.866f
        key("Press Start",m,y,min(580f,w*.76f)+12*sin(ui.age*.004).toFloat(),101f,true,ui::confirm)
        label("Enter   /   "+ui.chordName(0)+"   /   Tap to start",m,y+79,22f,white,w*.9f)
    }
    private fun Canvas.modes(){
        head("Select mode","")
        val y=if(wide)h*.46f else h*.47f
        val b=min(w*.79f,740f);val a=min((h-408)/6,145f)
        for(i in ui.modes.indices){
            val selected=i==ui.cursor
            key(ui.modes[i],m,y+(i-2.5f)*a,b*(if(selected)1f else .88f),a*.84f,selected){
                ui.cursor=i;ui.confirm()
            }
        }
        label("Start: "+ui.chordName(0)+"     Back: "+ui.chordName(1)+"     Sort: "+ui.chordName(2),m,h-163,23f,white,w*.92f)
        bottom("Up" to {ui.move(2)},"Down" to {ui.move(1)},"Select" to ui::confirm)
    }
    private val blade=Path()
    private fun Canvas.ribbon(x:Float,y:Float,b:Float,a:Float,color:Int,on:Boolean,action:()->Unit){
        val l=x-b/2;val r=x+b/2;val top=y-a/2;val base=y+a/2
        blade.rewind()
        blade.moveTo(l,y); blade.lineTo(l+a*.39f,top);blade.lineTo(r,top)
        blade.lineTo(r-a*.17f,base);blade.lineTo(l+a*.39f,base);blade.close()
        val fill=if(on)0xff293361.toInt() else 0xfa0e102a.toInt()
        if(on)drawPath(blade,paint((color and 0x00ffffff) or 0x3d000000,14f))
        drawPath(blade,paint(fill))
        drawPath(blade,paint(if(on)color else 0x995b72a7.toInt(),if(on)3.8f else 2.1f))
        drawLine(l+a*.39f,top+10,l+10,y,paint(color,4f))
        drawLine(l+10,y,l+a*.39f,base-10,paint(color,4f))
        touches+=RectF(l,top,r,base) to action
    }
    private fun Canvas.wheel(){
        val t=ui.track;val c=ui.chart
        val col=palette[min(ui.level,4)]
        val left=if(wide)w*.242f else m
        val b=if(wide)w*.412f else w*.86f
        val center=if(wide)h*.448f else h*.247f
        val a=if(wide)min(342f,b*.595f) else min(368f,h*.17f)
        head("Select song",ui.modes[ui.mode])
        art(left,center-a*.19f,b,a)
        val info=center+a*.335f+64
        panel(left,info,b+12,130f,glass)
        label(t.song.artist.ifBlank { t.pack },left,info-28,29f,white,b-34)
        label(c.bpm.roundToInt().toString()+" BPM   /   "+c.steps.size+" steps",left,info+25,23f,cyan,b-36,true)
        val x=if(wide)w*.72f else m
        val y=if(wide)h*.442f else if(h<1350) h*.56f else h*.60f
        val width=if(wide)w*.493f else w*.91f
        val gap=if(wide)93f else min(117f,h*.063f)
        val count=ui.songs.size
        val offset=if(count==1)0f else (1f-(ui.now-ui.moved)/175f).coerceIn(0f,1f).pow(3)*ui.direction
        val range=if(wide || h>=1650)2 else 1
        for(k in -range..range){
            if(k==0 || k< -(count/2) || k>(count-1)/2)continue
            val item=ui.songs[(ui.index+k).mod(count)]
            val f=k+offset
            val cx=x+f*f*width*.024f
            val cy=y+f*gap
            val bw=width*(.923f-.105f*abs(f))
            val charts=item.song.charts
            val lv=ui.level.coerceIn(charts.indices)
            val hue=palette[min(lv,4)]
            ribbon(cx,cy,bw,gap*.77f,hue,false){
                repeat(abs(k)){ui.move(if(k<0)2 else 1)}
            }
            label(item.song.title,cx-bw*.026f,cy,26f,dim,bw*.68f)
            label(charts[lv].meter.toString(),cx+bw*.398f,cy,24f,hue,bw*.11f,true)
        }
        val dy=y+offset*gap
        ribbon(x,dy,width,gap*1.1f,col,true,ui::confirm)
        label(t.song.title,x-width*.018f,dy,42f,white,width*.72f,true)
        label(c.meter.toString(),x+width*.403f,dy,32f,col,width*.093f,true)
        if(count==1){
            label("1 song installed",x,y-gap*1.19f,26f,dim,width*.8f)
            key("Add songs in Library",x,y+gap*1.24f,width*.82f,gap*.86f,false){ui.app.home()}
        }
        val sy=if(wide)h-204 else h-280
        val size=if(wide)min(w*.42f,625f) else w*.85f
        val cx=if(wide)left else m
        key("<",cx-size*.41f,sy,size*.155f,83f){ui.move(0)}
        key(">",cx+size*.41f,sy,size*.155f,83f){ui.move(3)}
        panel(cx,sy,size*.635f,84f,black,col){ui.move(3)}
        label(c.name+"  "+c.meter,cx,sy,31f,col,size*.59f,true)
        val best=ui.best()
        val rx=if(wide)x else m
        val ry=if(wide)sy else sy+83
        label(if(best==0)"No record yet" else "Best   "+fmt.format(best),rx,ry-13,24f,gold,width*.84f,true)
        label((ui.index+1).toString()+" / "+count+"     "+ui.sorts[ui.sort]+"     "+t.pack,rx,ry+27,19f,dim,width*.92f)
        bottom("Sort" to ui::changeSort,"Options" to {ui.go(Screen.OPTIONS)},"Start" to ui::confirm)
    }
    private fun Canvas.options(){
        head("Song options",ui.chart.name)
        val a=min((h-285)/8,122f)
        val b=min(w*.86f,862f)
        for(i in ui.settings.indices){
            val cy=h*.49f+(i-3.5f)*a
            val on=ui.cursor==i
            panel(m,cy,b,a*.9f,if(on)0xff202954.toInt() else glass,if(on)cyan else 0){
                ui.cursor=i;ui.move(3)
            }
            label(ui.settings[i],m-b*.235f,cy,27f,white,b*.45f)
            label("<   "+ui.option(i)+"   >",m+b*.225f,cy,26f,if(on)cyan else dim,b*.39f,true)
        }
        bottom("Decrease" to {ui.move(0)},"Increase" to {ui.move(3)},"Done" to ui::confirm)
    }
    private val arrows=listOf("←","↓","↑","→")
    private fun Canvas.pad(){
        val check=ui.screen==Screen.CHECK
        head(if(check)"Pad check" else "Free step","")
        panel(m,h*.43f,w*.84f,302f,glass)
        label(if(check)"Step on "+Run.directions[ui.checked.coerceIn(0,3)] else ui.beatText,m,h*.395f,58f,cyan,w*.75f,true)
        label(if(check)"Check all four directions once per launch" else ui.recent,m,h*.395f+94,30f,white,w*.78f)
        val b=min(w*.22f,228f)
        for(i in 0..3){
            val x=m+(i-1.5f)*b
            panel(x,h*.744f,b*.92f,b*.78f,if(check && i==ui.checked)cyan else glass,palette[i]){ ui.move(i) }
            label(if(check && i<ui.checked)"OK" else arrows[i],x,h*.744f,b*.42f,if(check && i==ui.checked)black else white,b*.8f)
        }
    }
    private fun Canvas.practice(){
        head("Practice",ui.chart.name)
        val a=min(118f,(h-370)/5)
        for(k in -2..2){
            val i=ui.cursor+k
            if(i !in ui.sections.indices)continue
            val n=ui.sections[i];val r=ui.app.review(ui.track,ui.chart,n)
            val due=when {r.due==0L->"New";r.due<=System.currentTimeMillis()->"Due";else->"Review"}
            key((15*n).toString()+" - "+(15*n+15)+" s   /   "+ui.chart.sections.getValue(n).size+" steps   /   "+due,
                m,h*.43f+k*a,min(880f,w*.9f),a*.86f,k==0){
                if(k==0)ui.confirm() else repeat(abs(k)){ui.move(if(k<0)2 else 1)}
            }
        }
        label("Speed   "+ui.speed+"%",m,h-195,33f,gold,w*.85f,true)
        bottom("-5%" to {ui.move(0)},"+5%" to {ui.move(3)},"Play" to ui::confirm)
    }
    private fun Canvas.explore(){
        head("Explore",ui.chart.name)
        val row=ui.rows[ui.cursor]
        panel(m,h*.47f,w*.9f,min(h*.57f,744f),glass)
        label("Row "+(ui.cursor+1)+" / "+ui.rows.size+"     %.2f s".format(row[0].time),m,h*.31f,30f,dim,w*.75f,true)
        val b=min(w*.2f,205f)
        for(i in 0..3){
            val n=row.find { it.lane==i }
            label(arrows[i],m+(i-1.5f)*b,h*.46f,88f,if(n==null)0xff454868.toInt() else palette[i],b*.83f)
            if(n!=null)label(n.kind.name,m+(i-1.5f)*b,h*.46f+93,26f,white,b*.8f,true)
        }
        label(if(row.size>1)"Read the row together" else when(row.first().kind){
            Kind.MINE->"Keep this panel clear"; Kind.LIFT->"Release on the beat"; Kind.ROLL->"Tap repeatedly"
            Kind.HOLD->"Hold through %.2f s".format(row.first().end);else->"Press on the beat"
        },m,h*.69f,29f,cyan,w*.85f)
        bottom("Previous" to {ui.move(2)},"Next" to {ui.move(1)},"Watch" to ui::confirm)
    }
    private fun Canvas.result(){
        val r=ui.result ?: return
        head(if(r.autoplay)"Watch complete" else if(r.failed)"Stage failed" else "Stage clear",ui.chart.name)
        val a=(ui.age/650f).coerceIn(0f,1f)
        val x=if(wide)w*.267f else m
        val y=if(wide)h*.414f else h*.247f
        val b=if(wide)w*.438f else w*.89f
        val size=if(wide)1f else min(1f,h/1750)
        panel(x,y,b,405*size,glass)
        label(r.grade,x,y-80*size,(74+42*a)*size,gold,b*.82f,true)
        label(fmt.format((r.score*a).toInt()),x,y+42*size,50*size,white,b*.88f,true)
        label("%.2f%%".format(r.percent)+"   /   "+r.best+" combo",x,y+130*size,28*size,cyan,b*.93f,true)
        val rx=if(wide)w*.733f else m
        val ry=if(wide)y else h*.563f
        panel(rx,ry,b,405*size,glass)
        for(i in Run.labels.indices){
            val py=ry+(i-2.5f)*58*size
            label(Run.labels[i],rx-b*.27f,py,23*size,white,b*.35f,true)
            val len=b*.31f*r.counts[i]/max(1,r.counts.max())
            drawRoundRect(rx-b*.05f,py-7,rx-b*.05f+len*a,py+7,5f,5f,paint(palette[min(4,i)]))
            label(r.counts[i].toString(),rx+b*.375f,py,24*size,dim,b*.16f,true)
        }
        val early=r.offsets.count{it<0}; val late=r.offsets.count{it>0}
        label("$early early   /   $late late   /   "+r.tails+" held   /   "+r.dropped+" dropped   /   "+r.mines+" mines",
            m,h-241,25f,white,w*.92f)
        label(if(ui.saved)"Score saved for "+ui.letters else if(r.autoplay)ui.track.song.title else r.advice(),m,h-178,26f,green,w*.94f)
        val buttons=mutableListOf("Continue",if(ui.section==null)"Retry" else "Retry "+ui.speed+"%")
        if(ui.record && !ui.saved)buttons+="Save score"
        val slot=(w-58)/buttons.size
        buttons.forEachIndexed { i,s->key(s,29+slot*(i+.5f),h-67,slot-12,93f,ui.cursor==i){ui.cursor=i;ui.confirm()} }
    }
    private fun Canvas.name(){
        head("High score","")
        for(i in 0..2){
            val x=m+(i-1)*218f
            key("Up",x,h*.45f-158,174f,87f){ui.cursor=i;ui.move(2)}
            key("Down",x,h*.45f+158,174f,87f){ui.cursor=i;ui.move(1)}
            panel(x,h*.45f,174f,188f,glass,if(i==ui.cursor)cyan else 0){ui.cursor=i}
            label(ui.letters[i].toString(),x,h*.45f,96f,white,144f,true)
        }
        bottom("Previous" to {ui.move(0)},"Next" to {ui.move(3)},"Save" to ui::confirm)
    }
    fun draw(c:Canvas,width:Int,height:Int){
        touches.clear()
        val demo=ui.demo
        if(ui.screen==Screen.TITLE && demo!=null && ui.age>=5200){
            val time=ui.demoStart+(ui.now-ui.demoAt)/1000.0
            demo.run.advance(time);demo.draw(c,width,height,time)
        }else{
            ui.stage.draw(c,width,height,ui.now/1000.0,true)
            c.drawColor(0x64040018)
        }
        wide=width>=height*.86f
        sc=if(wide)height/900f else width/900f
        w=width/sc;h=height/sc;m=w/2
        ox=0f;oy=0f
        c.save();c.scale(sc,sc)
        val fade=(ui.age/175f).coerceIn(0f,1f)
        c.translate(0f,24*(1-fade))
        with(c){when(ui.screen){
            Screen.TITLE->title()
            Screen.MODE->modes()
            Screen.WHEEL->wheel()
            Screen.OPTIONS->options()
            Screen.CHECK,Screen.FREE->pad()
            Screen.SECTION->practice()
            Screen.EXPLORE->explore()
            Screen.RESULT->result()
            Screen.NAME->name()
            Screen.READY->{
                head("Get ready",ui.chart.name)
                art(m,h*.385f,min(w*.74f,592f),min(h*.38f,343f))
                label(ui.track.song.title,m,h*.685f,51f,white,w*.89f,true)
                if(ui.errorMessage.isBlank())label(listOf("3","2","1","Go")[(ui.age/600).toInt().coerceIn(0,3)],m,h*.855f,110f,gold,w*.7f,true) else label(ui.errorMessage,m,h*.855f,28f,pink,w*.84f)
            }
        }}
        c.restore()
    }
}
