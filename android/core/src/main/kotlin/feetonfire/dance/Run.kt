package feetonfire.dance

import kotlin.math.*

class Run(val notes: List<Step>, val autoplay: Boolean = false, val noFail: Boolean = false) {
    val result = IntArray(notes.size) { -1 }
    val held = BooleanArray(4)
    private val active = IntArray(4) { -1 }
    private val last = DoubleArray(4)
    private var cursor = 0
    val counts = IntArray(6)
    val errors = IntArray(4)
    val offsets = mutableListOf<Double>()
    val misses = mutableListOf<Double>()
    var combo = 0
    var best = 0
    var life = .5
    var mines = 0
    var tails = 0
    var dropped = 0
    var call = ""
    var flash = -100.0
    private var points = 0
    private var gradePoints = 0
    // A jump is one scored row but contributes one combo step per panel.
    private val rows = notes.indices.filter { notes[it].kind != Kind.MINE }.groupBy { notes[it].time }
    private val heads = rows.size
    private var regen = 0
    private var scored = 0
    private var bonus = 100_000_000
    private fun change(delta: Double) {
        if (failed) return
        if (delta < 0) regen = 5 else if (regen > 0 && --regen > 0) return
        life = (life + if (life >= 1 && delta < 0) min(-.1,delta) else delta).coerceIn(0.0,1.0)
    }
    private fun award(rank: Int) {
        val total = (heads + holds).toLong()
        val sum = total * (total+1) / 2
        val weight = when(rank) { 0 -> 10; 1 -> 9; 2 -> 5; else -> 0 }
        scored++
        score += (weight * 10_000_000L * scored / sum).toInt()
        bonus -= (100_000_000L * scored / sum).toInt()
        if (scored.toLong() == total && rank <= 1) score += bonus
    }
    private val holds = notes.count { it.end > it.time }
    private val possible = max(1, (heads + holds) * 3)
    private val lastBeat = notes.maxOf { it.end }
    val failed get() = !noFail && !autoplay && life <= 0
    val percent get() = floor(10000.0 * points.coerceAtLeast(0) / possible + .01) / 100
    var score = 0
        private set
    val stars get() = listOf(30, 50, 70, 85, 95).count { percent >= it }
    val grade: String get() {
        val g = gradePoints.toDouble() / max(1, heads * 2 + holds * 6)
        return when {
            failed -> "Failed"
            dropped == 0 && counts[0] == heads && heads > 0 -> "AAAA"
            dropped == 0 && counts[0]+counts[1] == heads && heads > 0 -> "AAA"
            g >= .93 -> "AA"
            g >= .8 -> "A"
            g >= .65 -> "B"
            g >= .45 -> "C"
            else -> "D"
        }
    }
    fun complete(now: Double) = failed || now > lastBeat + .7
    fun input(lane: Int, down: Boolean, t: Double) {
        if (lane !in 0..3 || held[lane] == down || autoplay || failed) return
        advance(t)
        held[lane] = down
        if (down || active[lane].let { it >= 0 && notes[it].kind == Kind.HOLD }) last[lane] = t
        var pick = -1
        var delta = .180001
        for (i in cursor until notes.size) {
            val n = notes[i]
            if (n.time > t + .180001) break
            if (n.lane != lane || result[i] >= 0) continue
            val d = abs(n.time - t)
            if (n.kind == Kind.MINE) {
                if (down && d <= .09) mine(i, t)
            } else if ((n.kind == Kind.LIFT) != down && d < delta) { pick = i; delta = d }
        }
        if (pick >= 0) hit(pick, t)
    }
    private fun mine(i: Int, t: Double) {
        result[i] = 6
        mines++
        points -= 2
        gradePoints -= 8
        change(-.16)
        call = "Mine"
        flash = t
    }
    private fun hit(i: Int, t: Double, missed: Boolean = false) {
        val n = notes[i]
        val delta = t - n.time
        val rank = if (missed) 5 else windows.indexOfFirst { abs(delta) <= it + 1e-7 }.let { if (it < 0) 5 else it }
        result[i] = rank
        val group = rows.getValue(n.time)
        if (group.all { result[it] >= 0 }) {
            val rowRank = if (group.any { result[it] == 5 }) 5 else rank
            counts[rowRank]++
            points += tap[rowRank]
            gradePoints += grades[rowRank]
            award(rowRank)
            change(energy[rowRank])
            combo = if (rowRank <= 2) combo + group.size else 0
            best = max(best, combo)
            call = labels[rowRank]
            flash = t
        }
        if (rank >= 3) { errors[n.lane]++; misses += n.time }
        if (rank != 5) {
            offsets += delta
            if (n.end > n.time) { active[n.lane] = i; last[n.lane] = t }
        }
    }
    fun advance(t: Double) {
        if (failed) return
        for (i in cursor until notes.size) {
            val n = notes[i]
            if (n.time > t + .09) break
            if (result[i] >= 0) continue
            when {
                n.kind == Kind.MINE -> {
                    if (autoplay || t > n.time + .09) result[i] = 7
                    else if (held[n.lane]) mine(i, t)
                }
                autoplay && t >= n.time -> hit(i, n.time)
                t > n.time + .5 -> hit(i, t, true)
            }
        }
        while (cursor < notes.size && result[cursor] >= 0) cursor++
        for (lane in 0..3) {
            val i = active[lane]
            if (i < 0) continue
            val n = notes[i]
            if (autoplay || held[lane] && n.kind == Kind.HOLD) last[lane] = t
            if (min(t, n.end) - last[lane] > (if (n.kind == Kind.ROLL) .5 else .25)) {
                dropped++; errors[lane]++; misses += n.time; gradePoints -= 8
                award(3); change(-.08); call = "Let go"; flash = t; active[lane] = -1
            } else if (t >= n.end) {
                tails++; points += 3; gradePoints += 6; active[lane] = -1
                award(0); change(.008)
            }
        }
    }
    fun advice(): String {
        val lane = errors.indices.maxBy { errors[it] }
        val median = offsets.sorted().getOrNull(offsets.size / 2) ?: 0.0
        return when {
            dropped > 0 -> "Keep holds down through the tail. Repeat taps on striped rolls."
            mines > 0 -> "Release before the red mines reach the receptors."
            abs(median) >= .012 -> "You tend to step " + (if (median > 0) "late" else "early") + " by " + abs(median * 1000).roundToInt() + " ms."
            errors[lane] > 0 -> "Work on " + directions[lane] + " first: " + errors[lane] + " weak steps."
            else -> "Keep that timing as you raise the speed."
        }
    }
    companion object {
        val directions = listOf("Left", "Down", "Up", "Right")
        val labels = listOf("Flawless", "Perfect", "Great", "Good", "Boo", "Miss")
        private val windows = doubleArrayOf(.0225, .045, .09, .135, .18)
        private val tap = intArrayOf(3,2,1,0,0,0)
        private val grades = intArrayOf(2,2,1,0,-4,-8)
        private val energy = doubleArrayOf(.008,.008,.004,0.0,-.04,-.08)
    }
}

data class Review(val speed: Int = 75, val streak: Int = 0, val due: Long = 0) {
    fun after(percent: Double, now: Long): Review {
        val clean = if (percent >= 90) streak + 1 else 0
        val change = if (clean > 0) 5 else if (percent < 70) -10 else 0
        return Review((speed + change).coerceIn(50,100), clean,
            now + if (clean == 0) 600000L else 86400000L * min(14, 1 shl min(4,clean-1)))
    }
}
