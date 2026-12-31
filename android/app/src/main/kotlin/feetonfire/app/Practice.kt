package feetonfire.app

import android.app.AlertDialog
import android.graphics.Color
import android.text.InputFilter
import android.view.*
import android.widget.*
import feetonfire.dance.*
import kotlin.math.*

internal fun id(t: Track,c: Chart) = t.id + ":" + c.name + ":" + c.meter
internal fun MainActivity.review(t: Track,c: Chart,k: Int): Review {
    val key = id(t,c)+":"+k
    return Review(num("speed"+key,75),num("streak"+key,0),prefs.getLong("due"+key,0))
}
internal fun MainActivity.chartPage(t: Track,c: Chart) {
    page(c.name+"   /   "+c.meter,{ details(t) }).apply {
        line(t.song.title+"   ·   "+c.steps.size+" steps",18,muted)
        row {
            action("Arcade",true) { launch(t,c) }
            action("Practice") { practice(t,c) }
            action("Explore") { explore(t,c,0) }
        }
        line("LOCAL HIGH SCORES",14,cyan)
        val table = prefs.getString("table"+id(t,c),"").orEmpty()
        if (table.isBlank()) line("Play without No fail to enter the table.",15,muted)
        else table.lines().forEachIndexed { i,s ->
            val p = s.split('|')
            line((i+1).toString()+"    "+p[1]+"    "+p[0]+"    "+p[2]+"    "+p[3]+" stars",18,if (i == 0) gold else Color.WHITE)
        }
        line("Watch a full run without scoring or changing your practice history.",15,muted)
        action("Watch chart") { launch(t,c,watch = true) }
    }
}

private fun MainActivity.practice(t: Track,c: Chart) {
    page("Practice",{ chartPage(t,c) }).apply {
        line("A clean run raises speed by 5%. Difficult sections come back sooner.",16,muted)
        for ((k,steps) in c.sections) {
            val r = review(t,c,k)
            val status = when {
                r.due == 0L -> "New"
                r.due <= System.currentTimeMillis() -> "Review now"
                else -> "Review " + java.text.DateFormat.getDateInstance().format(java.util.Date(r.due))
            }
            line((k*15).toString()+"–"+(k*15+15)+" s    /    "+steps.size+" steps    /    "+status,16,if (status == "Review now") gold else muted)
            var speed = r.speed
            row {
                val play = action("Play "+speed+"%",true) { launch(t,c,k,speed) }
                action("−5%") { speed = max(50,speed-5); play.text = "Play "+speed+"%" }
                action("+5%") { speed = min(100,speed+5); play.text = "Play "+speed+"%" }
                action("Watch") { launch(t,c,k,speed,true) }
            }
        }
    }
}

private fun MainActivity.explore(t: Track,c: Chart,index: Int) {
    val groups = c.steps.groupBy { it.time }.values.toList()
    val row = groups[index]
    page("Explore",{ chartPage(t,c) }).apply {
        line(t.song.title+"   /   "+c.name,18,muted)
        line("Row "+(index+1)+" of "+groups.size+"    ·    %.3f s    ·    beat %.2f".format(row[0].time,row[0].beat),16,cyan)
        line((0..3).joinToString("   ") { lane -> if (row.any { it.lane == lane }) listOf("←","↓","↑","→")[lane] else "·" },42,gold)
        for (n in row) line(Run.directions[n.lane]+": "+when (n.kind) {
            Kind.TAP -> "Press on the beat."
            Kind.LIFT -> "Hold in advance, release on the beat."
            Kind.MINE -> "Keep this panel clear."
            Kind.HOLD -> "Hold through %.2f s.".format(n.end)
            Kind.ROLL -> "Tap repeatedly through %.2f s.".format(n.end)
        })
        if (row.count { it.kind == Kind.TAP || it.kind == Kind.HOLD } > 1) line("Jump: land on these arrows together.",17,gold)
        row {
            action("Previous") { explore(t,c,max(0,index-1)) }
            action("Next",true) { explore(t,c,min(groups.lastIndex,index+1)) }
        }
        addView(SeekBar(this@explore).apply {
            max = groups.lastIndex; progress = index
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar,p: Int,user: Boolean) {}
                override fun onStartTrackingTouch(bar: SeekBar) {}
                override fun onStopTrackingTouch(bar: SeekBar) { explore(t,c,bar.progress) }
            })
        })
        val k = floor(row[0].time/15).toInt()
        if (k in c.sections) action("Watch this section at 60%") { launch(t,c,k,60,true) }
    }
}

internal fun MainActivity.results(t: Track,c: Chart,run: Run,section: Int?,speed: Int,again: () -> Unit) {
    val key = id(t,c)
    val root = page(if (run.autoplay) "Watch complete" else if (run.failed) "Out of energy" else "Results",{ chartPage(t,c) })
    root.apply {
        line(t.song.title+"   ·   "+c.name+"   ·   "+speed+"%",16,muted)
        line(run.grade+"    %.2f%%".format(run.percent)+"    "+"★".repeat(run.stars),26,gold)
        line(run.score.toString()+" points     /     "+run.best+" best combo",18,cyan)
        line(Run.labels.indices.joinToString("    ") { Run.labels[it]+" "+run.counts[it] })
        line("Held "+run.tails+"     Dropped "+run.dropped+"     Mines "+run.mines,15,muted)
        if (!run.autoplay) {
            line(run.advice(),17,cyan)
            val median = run.offsets.sorted().getOrNull(run.offsets.size/2)
            if (median != null && section == null) {
                val ms = (median*1000).roundToInt()
                line("Median "+ms+" ms    /    "+run.offsets.count { it < 0 }+" early    /    "+run.offsets.count { it > 0 }+" late")
                if (run.offsets.size >= 30 && abs(ms) >= 12) action("Adjust timing by "+(-ms)+" ms") {
                    prefs.edit().putInt("Timing",(num("Timing",0)-ms).coerceIn(-1000,1000)).apply(); chartPage(t,c)
                }
            }
            if (section != null) {
                val sub = key+":"+section
                val r = review(t,c,section).copy(speed=speed).after(run.percent,System.currentTimeMillis())
                prefs.edit().putInt("speed"+sub,r.speed).putInt("streak"+sub,r.streak).putLong("due"+sub,r.due).apply()
                action("Repeat at "+r.speed+"%",true) { launch(t,c,section,r.speed) }
            } else {
                val weak = run.misses.groupingBy { floor(it/15).toInt() }.eachCount().maxByOrNull { it.value }?.key
                if (weak != null && weak in c.sections) action("Practice weak section at "+weak*15+" s") { launch(t,c,weak,review(t,c,weak).speed) }
                if (!run.failed && !run.noFail) {
                    val table = prefs.getString("table"+key,"").orEmpty().lines().filter { it.isNotBlank() }
                    if (table.size < 10 || run.score > table.last().substringBefore('|').toInt()) {
                        val initials = EditText(this@results).apply {
                            hint = "Three initials"; setSingleLine(); setTextColor(Color.WHITE)
                            filters = arrayOf(InputFilter.AllCaps(),InputFilter.LengthFilter(3))
                            setText(prefs.getString("initials",""))
                        }
                        addView(initials)
                        action("Save high score",true) {
                            val name = initials.text.toString().uppercase().filter { it in 'A'..'Z' }.take(3)
                            if (name.length != 3) note("Enter three letters") else {
                                val entry = run.score.toString()+"|"+name+"|"+run.grade+"|"+run.stars
                                val top = (table+entry).sortedByDescending { it.substringBefore('|').toInt() }.take(10)
                                prefs.edit().putString("initials",name).putString("table"+key,top.joinToString("\n")).apply()
                                chartPage(t,c)
                            }
                        }
                    }
                }
            }
        }
        row { action("Retry",false,again); action("Chart") { chartPage(t,c) }; action("Library") { home() } }
    }
}

internal fun MainActivity.settings() {
    page("Settings").apply {
        for (name in listOf("Reverse","No fail","Hide pad","Mute menus")) {
            addView(CheckBox(this@settings).apply {
                text = name; isChecked = flag(name); setTextColor(Color.WHITE)
                setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean(name,on).apply() }
            })
        }
        fun slider(name: String,low: Int,high: Int,start: Int,unit: String) {
            val label = line(name+"    "+num(name,start)+unit)
            addView(SeekBar(this@settings).apply {
                max = high-low; progress = num(name,start)-low
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar,p: Int,user: Boolean) {
                        label.text = name+"    "+(p+low)+unit
                        prefs.edit().putInt(name,p+low).apply()
                    }
                    override fun onStartTrackingTouch(bar: SeekBar) {}
                    override fun onStopTrackingTouch(bar: SeekBar) {}
                })
            })
        }
        slider("Scroll",50,600,200,"%")
        slider("Timing",-1000,1000,0," ms")
        slider("Visual lead",-300,300,0," ms")
        slider("Background",0,100,30,"%")
        slider("Volume",0,100,90,"%")
        line("KEYBOARD AND PAD",14,cyan)
        val names=Run.directions+listOf("Start","Back")
        for (i in 0..5) action(names[i]+"   /   "+KeyEvent.keyCodeToString(num("key"+i,defaults[i])).removePrefix("KEYCODE_")) {
            rebind(i); note("Press the new key for "+names[i])
        }
        val shortcuts=listOf("Confirm","Cancel","Sort")
        for(i in 0..2) action(shortcuts[i]+"  /  "+cabinet.chordName(i)) {
            AlertDialog.Builder(this@settings).setTitle(shortcuts[i]+" shortcut")
                .setItems(cabinet.pairs.map { cabinet.pairName(it) }.toTypedArray()) { _,j ->
                    cabinet.changeChord(i,cabinet.pairs[j]); settings()
                }.show()
        }
        action("Restore default controls") {
            val edit=prefs.edit()
            for(i in 0..5) edit.remove("key"+i).remove("chord"+i)
            edit.apply(); settings()
        }
        action("Privacy and credits") {
            page("About FeetOnFire",{ settings() }).line(listOf("privacy.txt","notices.txt","demo/CREDITS.md").joinToString("\n\n") {
                assets.open(it).bufferedReader().use { r -> r.readText() }
            },15,muted)
        }
    }
}

internal fun MainActivity.padCheck(done: () -> Unit) {
    page("Check your pad").apply {
        val label = line("Step on Left to begin",20,cyan)
        line("Use the pad, arrow keys, A S W D or the touch targets. Check all four once per launch.",16,muted)
        var next = 0
        val buttons = mutableListOf<Button>()
        panel = { lane,down ->
            if (down && lane == next) {
                buttons[next].text = "OK"
                next++
                if (next == 4) { panel = null; done() }
                else label.text = "Now step on "+Run.directions[next]
            }
        }
        row { for (i in 0..3) buttons += action(Run.directions[i]) { panel?.invoke(i,true) } }
    }
}
internal fun MainActivity.freeStep() {
    page("Free step").apply {
        line("Tap a steady rhythm to measure your tempo.",16,muted)
        val bpm = line("Ready",30,cyan)
        val history = line("",20,gold)
        val times = mutableListOf<Long>()
        panel = { lane,down ->
            if (down) {
                val now = android.os.SystemClock.uptimeMillis()
                if (times.isNotEmpty() && now-times.last()>2000) times.clear()
                times += now
                if (times.size>9) times.removeAt(0)
                if (times.size>1) bpm.text = (60000L*(times.size-1)/(now-times.first()).coerceAtLeast(1)).toString()+" BPM"
                history.text = (history.text.toString()+listOf("←","↓","↑","→")[lane]+" ").takeLast(32)
            }
        }
        row { for (i in 0..3) action(Run.directions[i]) { panel?.invoke(i,true) } }
    }
}
