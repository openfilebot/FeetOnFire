package feetonfire.test

import feetonfire.dance.*
import java.io.File
import kotlin.math.abs

fun main() {
    val demo = Simfile.parse(File("../public/demo").walk().first { it.extension == "ssc" }.readText())
    check(demo.charts.size == 5 && demo.artist == "NegaRen")
    for (c in demo.charts) {
        check(c.steps.zipWithNext().all { it.first.time <= it.second.time })
        val run = Run(c.steps, autoplay = true)
        for (frame in -180..((c.last+1)*60).toInt()) run.advance(frame/60.0)
        check(run.percent == 100.0 && run.grade == "AAAA") { c.name + " " + run.percent }
        println(c.name + ": " + c.steps.size + " arrows, " + run.tails + " holds, " + run.score)
    }
    val sm = "#TITLE:Fixture;#OFFSET:0.2;#BPMS:0=120,2=60;#STOPS:1=1;#DELAYS:2=0.5;#NOTES:dance-single::Easy:2::1000\n0200\n0010\n0300;"
    val c = Simfile.parse(sm).charts.single()
    check(c.steps.map { it.time }.zip(listOf(-.2,.3,2.3)).all { abs(it.first-it.second)<.0001 })
    check(abs(c.steps[1].end-3.3)<.0001)
    val run = Run(listOf(Step(0.0,0,Kind.TAP),Step(0.0,1,Kind.HOLD,1.0),Step(.3,2,Kind.MINE),Step(.7,3,Kind.LIFT)))
    run.input(0,true,.0225); run.input(1,true,.045); run.input(2,true,.3); run.input(3,true,.45)
    run.input(3,false,.7); run.advance(1.1)
    check(run.mines == 1 && run.tails == 1 && run.counts[0] == 1 && run.counts[1] == 1)
    check(run.score == 98333334 && run.best == 3) { "row score: " + run.score }
    val roll = Run(listOf(Step(.0,2,Kind.ROLL,2.0)))
    roll.input(2,true,.0); roll.advance(.51); check(roll.dropped == 1)
    check(Review().after(95.0,0).speed == 80 && Review().after(40.0,0).speed == 65)
    check(Run(c.steps).also { it.advance(6.0) }.counts[5] == 3)
    println("SM, SSC, timing, jumps, holds, mines, rolls, lifts, misses and review passed")
}
