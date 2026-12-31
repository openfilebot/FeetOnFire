package feetonfire.app

import android.graphics.*
import feetonfire.dance.*
import kotlin.math.*
import kotlin.random.Random

// Canvas paths for the display alphabet from FingersOnFire's StrokeFont.
internal object Letters {
    val glyph = mutableMapOf<Char,Pair<Path,Float>>()
    init {
        """
0 128imlf51
1 51l
2 5128kn
3 03bcimlf
4 m2fi
5 30acimk
6 315flmica
7 03l
8 128cb51 bflmic
9 db5128imk
A k5128n ad
B 028cimk0 ac
C 315fln
D 028imk0
E 30kn ac
F 30k ac
G 315flndc
H 0k 3n ad
I 0k
J 3imlf
K 0k 3an
L 0kn
M k0c4o
N k0n3
O 128imlf51
P k028ca
Q 128imlf51 hn
R k028ca bn
S 315bcimk
T 04 2m
U 0kn3
V 0m4
W 0lcn4
X 0n 3k
Y 0c4 cm
Z 03kn
. k
, gk
! 0a k
? 5128bg l
: 5 f
- ac
+ ac 6g
/ 3k
% 0 3k n
' 05
# 1l 3n 59 fj
( 15fl
) 06gk
< 2am
> 0ck
= 58 fi
& n517fld
_ kn
""".lines().filter { it.length>2 }.forEach { line ->
            val p = Path()
            var advance = .3f
            for (s in line.drop(2).trim().split(' ')) for ((i,c) in s.withIndex()) {
                val n = "0123456789abcdefghijklmno".indexOf(c)
                val x = (n%5)*.145f
                val y = n/5*.25f
                advance = max(advance,x+.3f)
                if (i==0) p.moveTo(x,y) else p.lineTo(x,y)
                if (s.length==1) p.lineTo(x,y+.01f)
            }
            glyph[line[0]] = p to advance
        }
        glyph[' '] = Path() to .4f
    }
}

internal class Arena(val run: Run, val opt: Options, val art: Bitmap?, val gear: Map<String,Bitmap>,
    val title: String, val difficulty: String, val practice: Boolean, val rate: Float) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()
    private val box = RectF()
    private val colors = intArrayOf(0xffff427e.toInt(),0xff36cdff.toInt(),0xffffbd31.toInt(),0xff57f5aa.toInt())
    private val white = Color.WHITE
    private val pale = 0xffd1d6ff.toInt()
    private var backing: Bitmap? = null
    private val start = if (practice) run.notes.first().time else min(0.0,run.notes.first().time)
    private val end = run.notes.maxOf { it.end }
    private val duration = max(.01,end-start)
    private val bins = IntArray(192)
    private val peak: Int
    private var w=0f; private var h=0f; private var m=0f; private var scale=1f
    private var wide=false
    private var near=0f; private var far=0f; private var pitch=0f
    private var from=0
    private val hits = DoubleArray(4) { -100.0 }
    private val pressed = BooleanArray(4)
    private val spark = Random(430).let { r -> FloatArray(48) { r.nextFloat() } }
    private val arrow = Path().apply {
        moveTo(0f,-.49f); lineTo(.49f,-.025f); lineTo(.32f,.14f); lineTo(.16f,-.015f)
        lineTo(.16f,.42f); lineTo(-.16f,.42f); lineTo(-.16f,-.015f)
        lineTo(-.32f,.14f); lineTo(-.49f,-.025f); close()
    }
    private val star = Path().apply {
        for(i in 0..9){
            val a = PI*i/5; val r = if(i%2==0) 1f else .44f
            val x = sin(a).toFloat()*r; val y = -cos(a).toFloat()*r
            if(i==0) moveTo(x,y) else lineTo(x,y)
        }; close()
    }
    init {
        for(n in run.notes) bins[((n.time-start)/duration*bins.size).toInt().coerceIn(bins.indices)]++
        peak = max(1,bins.max())
    }
    private fun alpha(col:Int,a:Int) = (col and 0xffffff) or (a.coerceIn(0,255) shl 24)
    private fun paint(col:Int,stroke:Float=0f):Paint {
        p.color=col; p.style=if(stroke>0) Paint.Style.STROKE else Paint.Style.FILL
        p.strokeWidth=stroke
        return p
    }
    private fun Canvas.bar(l:Float,t:Float,r:Float,b:Float,col:Int,radius:Float=0f) {
        drawRoundRect(l,t,r,b,radius,radius,paint(col))
    }
    private fun Canvas.line(a:Float,b:Float,x:Float,y:Float,col:Int,size:Float=1f) {
        drawLine(a,b,x,y,paint(col,size))
    }
    private fun Canvas.beam(a:Float,b:Float,x:Float,y:Float,col:Int,size:Float=2f) {
        line(a,b,x,y,alpha(col,26),size*9); line(a,b,x,y,alpha(col,80),size*3)
        line(a,b,x,y,col,size); line(a,b,x,y,0xbbffffff.toInt(),size*.4f)
    }
    private val haze = RadialGradient(0f,0f,1f,intArrayOf(white,0x60ffffff,0x00ffffff),
        floatArrayOf(0f,.34f,1f),Shader.TileMode.CLAMP)
    private val filters = mutableMapOf<Int,ColorFilter>()
    private fun Canvas.glow(x:Float,y:Float,rx:Float,ry:Float,col:Int,a:Int) {
        save(); translate(x,y); scale(rx,ry)
        paint(white); p.shader=haze; p.alpha=a.coerceIn(0,255)
        p.colorFilter=filters.getOrPut(col) { PorterDuffColorFilter(col,PorterDuff.Mode.SRC_IN) }
        drawCircle(0f,0f,1f,p); p.shader=null; p.colorFilter=null; restore()
    }
    private fun Canvas.word(s:String,x:Float,y:Float,height:Float,col:Int=white,limit:Float=w,bold:Boolean=false,align:Int=0) {
        val letters=Letters.glyph
        var width=0f
        for (ch in s) {
            val g=letters[ch.uppercaseChar()]
            if(g==null){
                paint(col); p.typeface=Typeface.DEFAULT_BOLD; p.textSize=height*1.28f
                p.textAlign=when(align){-1->Paint.Align.LEFT;1->Paint.Align.RIGHT;else->Paint.Align.CENTER}
                p.textScaleX=min(1f,limit/p.measureText(s)); drawText(s,x,y+height*.48f,p); p.textScaleX=1f
                return
            }
            width+=g.second
        }
        val size=min(height,limit/max(.1f,width))
        save(); translate(x,y-size*.5f); scale(size,size)
        translate(.12f-width*(align+1)*.5f,0f)
        if(bold) skew(-.085f,0f)
        paint(col,if(bold) .143f else .088f)
        for(ch in s) { val g=letters.getValue(ch.uppercaseChar()); drawPath(g.first,p); translate(g.second,0f) }
        restore()
    }
    private fun Canvas.quad(x:Float,y:Float,a:Float,b:Float,c:Float,d:Float,e:Float,f:Float,col:Int) {
        path.rewind(); path.moveTo(x,y); path.lineTo(a,b); path.lineTo(c,d); path.lineTo(e,f); path.close()
        drawPath(path,paint(col))
    }
    private fun Canvas.backdrop() {
        val horizon=h*(if(wide) .29f else .335f)
        val blue=0xff436cff.toInt(); val rose=0xffff358b.toInt()
        paint(white)
        p.shader=LinearGradient(0f,0f,0f,h,intArrayOf(0xff080719.toInt(),0xff481753.toInt(),
            0xffec399f.toInt(),0xff301439.toInt(),0xff0e0c27.toInt(),0xff050512.toInt()),
            floatArrayOf(0f,horizon/h*.57f,horizon/h*.86f,horizon/h, .61f,1f),Shader.TileMode.CLAMP)
        drawRect(0f,0f,w,h,p); p.shader=null
        val bg=gear["Stage"] ?: art
        if(bg!=null) {
            val factor=max(w/bg.width,h/bg.height)
            val dx=(w-bg.width*factor)*.5f; val dy=(h-bg.height*factor)*.5f
            box.set(dx,dy,w-dx,h-dy)
            paint(white); p.alpha=if("Stage" in gear) 190 else opt.dim*6/5
            drawBitmap(bg,null,box,p)
        }
        val rng=Random(49)
        for(i in 0..24) {
            val x=(i-12)*w/9f
            line(m+x*.055f,horizon,m+x,h,0x455385ff,1.6f)
            val y=horizon+(h-horizon)*((i+1)/25f).pow(2.5f)
            line(0f,y,w,y,0x464955a1,1.7f)
        }
        for(side in listOf(-1,1)) {
            val col=if(side<0)blue else rose
            glow(m+side*w*.31f,horizon,w*.36f,h*.28f,col,148)
            for(i in 0..4){
                val x=m+side*w*(.12f+i*.085f)
                val dx=side*w*(if(i%2==0) -.24f else .19f)
                quad(x-7f,85f,x+7f,85f,x+dx+52f,horizon,x+dx-52f,horizon,alpha(col,49))
                line(x,85f,x+dx,horizon,alpha(col,125),3f)
                glow(x,91f,50f,46f,col,200)
            }
            for(i in 0..2) {
                val x=m+side*w*(.19f+i*.142f)
                for(j in 0..12) {
                    val y=80f+(horizon-80)*j/13
                    line(x-8f,y,x+8f,y+(horizon-80)/13,0xb5050515.toInt(),2f)
                }
                for(k in listOf(-8f,8f)) line(x+k,75f,x+k,horizon,0xce09071a.toInt(),4f)
            }
            val base=horizon-h*.052f
            bar(if(side<0)0f else m,base+8f,if(side<0)m else w,horizon+5,0xff10091d.toInt())
            for(i in 0..225) {
                val x=m+side*w*(.06f+.45f*rng.nextFloat())
                val y=base-7f+rng.nextFloat()*h*.025f
                val r=rng.nextFloat()*2.7f+3.3f
                drawCircle(x,y,r,paint(0xff0a0719.toInt()))
                bar(x-r*1.4f,y+r*.6f,x+r*1.4f,horizon+6,0xff0a0719.toInt(),r)
                if(i%3==0) {
                    val hand=x+r*(rng.nextFloat()*5-2.5f)
                    line(x,y+r*2,hand,y-r*2.4f,0xff0a0719.toInt(),3f)
                    if(i%9==0) line(hand,y-r*2.4f,hand+1f,y-r*2.4f-7,if(side<0)colors[1] else colors[0],2f)
                }
                if(i%7==0) drawCircle(x,y-r,1.8f,paint(white))
            }
            if(wide) {
                val x=m+side*w*.383f; val y=h*.708f
                save(); translate(x,y); val k=min(1f,w/1640f); scale(k,k); rotate(side*3f)
                bar(-114f,-98f,114f,98f,0xff080711.toInt(),7f)
                bar(-108f,-90f,108f,-64f,0xff292039.toInt())
                for(j in 0..5) bar(-85f+j*33,-86f,-75f+j*33,-72f,0xffffac44.toInt(),2f)
                for(j in 0..3) {
                    val xx=if(j%2==0)-51f else 51f; val yy=if(j<2)-23f else 52f
                    drawCircle(xx,yy,34f,paint(0xff19152c.toInt()))
                    drawCircle(xx,yy,32f,paint(alpha(col,130),1.6f))
                    drawCircle(xx,yy,25f,paint(0xff070617.toInt()))
                    glow(xx,yy,24f,24f,col,82)
                }; restore()
            }
        }
        glow(m,horizon,w*.3f,h*.17f,0xffff53e7.toInt(),155)
        for(i in 0..180){
            val x=rng.nextFloat()*w; val y=rng.nextFloat()*h
            drawCircle(x,y,rng.nextFloat()*1.9f,paint(alpha(white,rng.nextInt(45,205))))
        }
    }
    private fun Canvas.towers(time:Double) {
        for (side in -1..1 step 2) {
            val col=if(side<0) 0xff468aff.toInt() else 0xffff3897.toInt()
            val lamp=if(side<0) 0xffcbf4ff.toInt() else 0xffffdafa.toInt()
            for(k in 0..3) {
                val a=k/3f
                val x=m+side*(if(wide) pitch*1.92f+a*(w*.312f-pitch*1.92f) else w*(.264f+a*.21f))
                val y=h*(if(wide) .32f+.213f*a else .39f+.09f*a)
                val size=(if(wide) 6f+13*a else 8f+9*a)
                save(); translate(x,y); scale(size,size); skew(side*.075f,0f)
                bar(-3f,-11.6f,3f,0f,0xff0e0c22.toInt())
                bar(-3.15f,-11.8f,3.15f,-11.5f,0xff635278.toInt())
                for(i in 0..4) {
                    val n=(5+3*sin(time*4+i*1.4+k)+2*cos(time*2+i+side)).toInt().coerceIn(1,10)
                    val l=i-2.39f
                    bar(l,-11f,l+.78f,-.35f,alpha(col,56))
                    bar(l,-n-.35f,l+.78f,-.35f,lamp)
                    for(j in 1 until n) bar(l,-j-.44f,l+.79f,-j-.3f,0xff382349.toInt())
                }
                glow(0f,-3.4f,7.7f,8f,col,101); glow(0f,-3f,4.7f,5f,lamp,70)
                glow(0f,1.4f,8f,5f,col,173)
                restore()
            }
        }
    }
    private fun Canvas.road(t:Double) {
        val top=pitch*2.05f
        val bottom=pitch*2.05f
        val rim=near+(near-far)*min(.145f,96f/abs(near-far))
        quad(m-top,far,m+top,far,m+bottom,rim,m-bottom,rim,0xe3090b22.toInt())
        for(i in -2..2){
            val x=m+i*top/2; val xx=m+i*bottom/2
            if(abs(i)==2) beam(x,far,xx,rim,if(i<0) 0xff5cbaff.toInt() else 0xffff5fb0.toInt(),3f)
            else line(x,far,xx,rim,0x877f88d8.toInt(),2f)
        }
        for(i in 0..17) {
            val f=((i+t*opt.speed/120%1)/17).toFloat().coerceIn(0f,1f)
            val y=far+(rim-far)*f
            val dx=top+(bottom-top)*f
            line(m-dx,y,m+dx,y,0x535980ce,1.6f)
        }
        beam(m-bottom,rim,m+bottom,rim,0xff9370ff.toInt(),2f)
        glow(m,far,top,h*.04f,0xffac72ff.toInt(),75)
    }
    private fun Canvas.icon(i:Int,x:Float,y:Float,size:Float,lit:Boolean,target:Boolean,kind:Kind=Kind.TAP) {
        val col=if(kind==Kind.MINE) 0xffff313e.toInt() else colors[i]
        val custom=gear[if(target)"Pad" else "Note"]
        glow(x,y,size*.88f,size*.82f,col,if(lit)165 else 53)
        if(custom!=null && kind==Kind.TAP){
            box.set(x-size/2,y-size/2,x+size/2,y+size/2)
            drawBitmap(custom,null,box,paint(white)); return
        }
        save(); translate(x,y); scale(size,size)
        if(kind==Kind.MINE){
            drawCircle(0f,0f,.42f,paint(0xff140413.toInt()))
            drawCircle(0f,0f,.41f,paint(col,.08f))
            line(-.2f,-.2f,.2f,.2f,white,.085f); line(.2f,-.2f,-.2f,.2f,white,.085f)
        }else{
            translate(0f,.065f); rotate(when(i){0->-90f;1->180f;2->0f;else->90f})
            drawPath(arrow,paint(0xff050520.toInt(),.105f))
            drawPath(arrow,paint(alpha(col,128),.075f))
            rotate(-when(i){0->-90f;1->180f;2->0f;else->90f}); translate(0f,-.065f)
            rotate(when(i){0->-90f;1->180f;2->0f;else->90f})
            drawPath(arrow,paint(if(lit)col else 0xff14152d.toInt()))
            drawPath(arrow,paint(if(lit)white else col,.041f))
            scale(.72f,.72f); drawPath(arrow,paint(if(lit) 0xaaffffff.toInt() else alpha(col,85),.031f))
            if(kind==Kind.LIFT) { drawCircle(0f,0f,.17f,paint(0xff0c0924.toInt())); word("L",0f,0f,.19f) }
        }
        restore()
    }
    private fun position(delta:Double):Float {
        val v=(delta*opt.speed/350.0).toFloat().coerceIn(-.3f,1f)
        return 1-v
    }
    private fun Canvas.steps(t:Double) {
        val visual=t+opt.lead*rate/1000.0
        val span=near-far
        val unit=min(pitch*.73f,abs(span)*.197f)
        val trigger=pitch
        for(i in 0..3) {
            val x=m+(i-1.5f)*trigger
            val on=run.held[i]
            if(on && !pressed[i]) hits[i]=t
            pressed[i]=on
            val col=colors[i]
            val r=trigger*.455f
            bar(x-r,near-unit*.61f,x+r,near+unit*.65f,alpha(col,if(on)85 else 22),10f)
            beam(x-r,near+unit*.64f,x+r,near+unit*.64f,col,3f)
            icon(i,x,near,unit,on,true)
        }
        while(from<run.notes.size && run.notes[from].end<t-2) from++
        var last=from
        while(last<run.notes.size && run.notes[last].time<=visual+350.0/opt.speed) last++
        for(i in last-1 downTo from){
            val n=run.notes[i]
            val hit=run.result[i]>=0
            if(hit && (n.end<=t || n.end==n.time)) continue
            val f=if(hit) 1f else position(n.time-visual)
            val lane=n.lane-1.5f
            val x=m+lane*pitch; val y=far+span*f
            val col=colors[n.lane]
            if(n.end>n.time){
                val g=position(n.end-visual)
                val a=x; val b=far+span*g
                val r=pitch*.14f; val s=pitch*.14f
                quad(x-r,y,x+r,y,a+s,b,a-s,b,alpha(col,134))
                line(x-r,y,a-s,b,col,3f); line(x+r,y,a+s,b,col,3f)
                line(a-s,b,a+s,b,white,3f)
                if(n.kind==Kind.ROLL) for(j in 1..8) {
                    val k=j/9f; val z=x+(a-x)*k; val v=y+(b-y)*k
                    val d=r+(s-r)*k; line(z-d,v,z+d,v,white,3f)
                }
            }
            if(!hit) icon(n.lane,x,y,unit*(.83f+.07f*f),true,false,n.kind)
        }
        for(i in 0..3) {
            val a=((t-hits[i])/.36).toFloat()
            if(a !in 0f..1f) continue
            val x=m+(i-1.5f)*trigger
            val light=((1-a)*183).toInt()
            glow(x,near,unit,unit,white,light)
            drawCircle(x,near,unit*(.45f+a*.4f),paint(alpha(colors[i],light),3f))
            for(j in 0..15) {
                val u=spark[j]*6.28f; val d=unit*(.38f+a*spark[j+16])
                line(x+cos(u)*d,near+sin(u)*d,x+cos(u)*(d+unit*.12f),near+sin(u)*(d+unit*.12f),alpha(white,light),2.7f)
            }
        }
    }
    private fun clock(s:Double):String {
        val n=max(0,s.toInt())
        return (n/60).toString()+":"+(n%60).toString().padStart(2,'0')
    }
    private val scoreFormat=java.text.NumberFormat.getIntegerInstance(java.util.Locale.US)
    private var lastScore=-1
    private var score=""
    private fun Canvas.hud(t:Double) {
        val progress=((t-start)/duration).toFloat().coerceIn(0f,1f)
        val right=w-115f
        val dx=(right-32)/bins.size
        bar(16f,10f,w-100,82f,0xda060611.toInt(),11f)
        for(i in bins.indices) {
            val x=32+i*dx
            val col=if(i.toFloat()/bins.size<progress) 0xff51efad.toInt() else
                Color.rgb(133+103*i/bins.size,108,254-71*i/bins.size)
            val up=5f+42f*bins[i]/peak
            bar(x,66f-up,x+dx*.68f,66f,col,1f)
        }
        val marker=32+progress*(right-32)
        beam(marker,14f,marker,76f,white,2.6f)
        bar(w-88,10f,w-13,82f,0xd0080716.toInt(),12f)
        for(i in 0..1) bar(w-64+i*18,29f,w-54+i*18,63f,white,2f)
        val e=min(w*.25f,329f)
        bar(m-e,89f,m+e,124f,0xdd080716.toInt(),17f)
        word("ENERGY",m-e+56,106f,15f,pale,90f)
        bar(m-e+108,100f,m+e-16,112f,0xff3c2d4a.toInt(),6f)
        val energy=if(run.life<.25) colors[0] else colors[3]
        bar(m-e+108,100f,m-e+108+(2*e-124)*run.life.toFloat(),112f,energy,6f)
        if(lastScore!=run.score){ lastScore=run.score; score=scoreFormat.format(lastScore) }
        val time=clock(t-start)+" / "+clock(duration)
        val mode=if(run.autoplay)"WATCH" else if(practice)"PRACTICE "+(rate*100).roundToInt()+"%" else difficulty
        val call=if(run.notes.first().time-t in .25..3.0) ceil(run.notes.first().time-t).toInt().toString()
            else if(t-run.flash in -.04.. .48) run.call else ""
        val judgement=if(call in listOf("Miss","Boo","Mine","Let go"))colors[0] else 0xffffe895.toInt()
        if(wide) {
            val rw=min(272f,(m-pitch*2.2f)*.72f)
            val center=rw*.5f+26f
            bar(22f,247f,30+rw,532f,0xe0070614.toInt(),14f)
            word("SCORE",44f,276f,17f,pale,rw-38,false,-1)
            word(score,44f,323f,42f,white,rw-32,true,-1)
            word(if(run.autoplay)"AUTO" else run.combo.toString(),44f,405f,66f,0xff9695ff.toInt(),rw-40,true,-1)
            word("COMBO",44f,463f,18f,pale,rw-35,false,-1)
            for(i in 0..4){
                save(); translate(center+(i-2)*(rw-32)/5,500f); scale(13f,13f)
                drawPath(star,paint(if(i<run.stars) colors[2] else 0xff423955.toInt())); restore()
            }
            bar(w-30-rw,247f,w-22,422f,0xe0070614.toInt(),14f)
            word(title.take(22),w-44,284f,26f,white,rw-32,true,1)
            word(mode,w-44,338f,22f,colors[1],rw-35,false,1)
            word(time,w-44,387f,22f,pale,rw-35,false,1)
            if(call.isNotEmpty()){
                glow(w-center,492f,rw*.85f,71f,0xffb53988.toInt(),158)
                word(call,w-center,490f,36f,judgement,rw-10,true)
            }
        } else {
            bar(17f,143f,w-17,320f,0xd6070614.toInt(),16f)
            word("SCORE",44f,176f,20f,pale,210f,false,-1)
            word(score,44f,225f,43f,white,334f,true,-1)
            word(run.combo.toString()+" COMBO",w-44,213f,47f,0xffb8acff.toInt(),365f,true,1)
            word(title.take(22)+" / "+mode,44f,287f,21f,pale,520f,false,-1)
            word(time,w-44,287f,21f,pale,242f,false,1)
            if(call.isNotEmpty()) word(call,m,355f,34f,judgement,510f,true)
        }
        if(opt.pad) {
            val pad=if(wide)min(w/4.25f,pitch*1.25f) else w/4
            val height=padHeight()
            val y=h-height*.5f
            bar(m-2*pad,h-height,m+2*pad,h,0xf4070719.toInt(),12f)
            for(i in 0..3){
                val x=m+(i-1.5f)*pad
                val col=colors[i]
                val lit=run.held[i]
                val l=x-pad*.48f; val r=x+pad*.48f
                bar(l,h-height+5,r,h-7,alpha(col,if(lit)108 else 23),9f)
                beam(l+6,h-height+7,r-6,h-height+7,col,2.8f)
                for(side in -1..1 step 2){
                    val edge=x+side*pad*.424f
                    line(edge,h-height+19,edge,h-19,alpha(col,91),1.5f)
                    for(screw in -1..1 step 2) drawCircle(edge,y+screw*(height*.5f-22),3.3f,paint(alpha(col,195)))
                }
                icon(i,x,y,min(pad*.62f,height*.61f),lit,true)
            }
        }
    }
    private fun padHeight()=if(wide) 137f else min(264f,h*.16f)
    fun pauseHit(x:Float,y:Float) = x/scale >= w-100f && y/scale <= 100f
    fun lane(x:Float,y:Float):Int {
        val d=if(opt.pad && y/scale>=h-padHeight()) {
            if(wide) min(w/4.25f,pitch*1.25f) else w/4
        } else pitch
        return floor((x/scale-m)/max(1f,d)+2).toInt().coerceIn(0,3)
    }
    fun draw(canvas:Canvas,width:Int,height:Int,t:Double,scenery:Boolean=false) {
        if(width<=0 || height<=0) return
        wide=width>=height*1.18f
        scale=if(wide) height/900f else width/900f
        w=width/scale; h=height/scale; m=w/2
        val startY=if(wide)218f else min(max(458f,h*.385f),530f)
        val endY=h-(if(opt.pad)padHeight() else 0f)-(if(opt.reverse)110f else 18f)
        near=if(opt.reverse) endY else startY
        far=if(opt.reverse) startY-(if(wide)60f else 40f) else endY
        pitch=if(wide)min(w*.143f,196f) else 201f
        val old=backing
        if(old==null || old.width!=width || old.height!=height) {
            backing=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888).also {
                Canvas(it).apply { scale(scale,scale); backdrop() }
            }
        }
        canvas.drawBitmap(backing!!,0f,0f,null)
        canvas.save(); canvas.scale(scale,scale)
        with(canvas) {
            towers(t)
            gear["Dancer"]?.let {
                val x=w*.17f; val y=h*.73f+sin(t*7).toFloat()*10
                box.set(x-115,y-115,x+115,y+115); drawBitmap(it,null,box,paint(white))
            }
            if (!scenery) { road(t); steps(t); hud(t) }
        }
        canvas.restore()
    }
    fun release(){ backing=null }
}
