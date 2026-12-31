package feetonfire.dance

import kotlin.math.*

enum class Kind { TAP, HOLD, ROLL, MINE, LIFT }
data class Step(val time: Double, val lane: Int, val kind: Kind, val end: Double = time, val beat: Double = 0.0)
data class Chart(val name: String, val meter: Int, val steps: List<Step>, val bpm: Double) {
    val last = steps.maxOf { it.end }
    val sections by lazy { steps.groupBy { floor(it.time / 15).toInt() }.filterValues { notes -> notes.any { it.kind != Kind.MINE } } }
}
data class Song(val title: String, val artist: String, val music: String, val cover: String, val charts: List<Chart>, val sample: Double)

/** SM and SSC. Compile timing at chart load, never on the render thread. */
object Simfile {
    private val tags = Regex("""#([A-Za-z0-9]+)\s*:((?:\\.|[^;\\])*+)[;]""")
    private fun pairs(value: String?) = value.orEmpty().split(',').mapNotNull { pair ->
        val p = pair.trim().split('=')
        val beat = p.first().trim().toDoubleOrNull()?.takeIf { it.isFinite() } ?: return@mapNotNull null
        val n = p.getOrNull(1)?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return@mapNotNull null
        beat to n
    }.sortedBy { it.first }

    fun parse(text: String): Song {
        require(text.length <= 8_388_608) { "Chart file too large" }
        val common = mutableMapOf<String,String>()
        var local: MutableMap<String,String>? = null
        val charts = mutableListOf<Chart>()
        for (tag in tags.findAll(text.lineSequence().joinToString("\n") { it.substringBefore("//") })) {
            val name = tag.groupValues[1].uppercase()
            val value = tag.groupValues[2].trim().replace("\\:", ":").replace("\\;", ";")
            when (name) {
                "NOTEDATA" -> local = mutableMapOf()
                "NOTES", "NOTES2" -> {
                    val fields = if (local == null) value.split(':', limit = 6).map { it.trim() } else emptyList()
                    val meta = common + local.orEmpty()
                    if (!(meta["STEPSTYPE"] ?: fields.getOrNull(0)).equals("dance-single", true)) continue
                    val notes = if (local == null) fields.getOrNull(5) ?: continue else value
                    val level = meta["DIFFICULTY"] ?: fields.getOrNull(2) ?: "Edit"
                    val meter = (meta["METER"] ?: fields.getOrNull(3))?.toIntOrNull() ?: 1
                    val clock = Timing(meta)
                    val steps = mutableListOf<Step>()
                    val pending = IntArray(4) { -1 }
                    notes.split(',').forEachIndexed { measure, body ->
                        val rows = body.lineSequence().map { it.trim() }.filter { it.length >= 4 }.toList()
                        rows.forEachIndexed { i, row ->
                            val beat = 4.0 * measure + 4.0 * i / rows.size
                            val time = clock.at(beat)
                            for (lane in 0..3) {
                                val c = row[lane].uppercaseChar()
                                if (c == '3') {
                                    val head = pending[lane]
                                    if (head >= 0) steps[head] = steps[head].copy(end = max(time, steps[head].time))
                                    pending[lane] = -1
                                    continue
                                }
                                if (clock.skip) continue
                                val kind = when (c) {
                                    '1' -> Kind.TAP
                                    '2' -> Kind.HOLD
                                    '4' -> Kind.ROLL
                                    'M' -> Kind.MINE
                                    'L' -> Kind.LIFT
                                    else -> continue
                                }
                                if (c == '2' || c == '4') pending[lane] = steps.size
                                require(steps.size < 200000) { "Chart too dense" }
                                steps += Step(time, lane, kind, beat = beat)
                            }
                        }
                    }
                    if (steps.isNotEmpty()) charts += Chart(level, meter, steps, clock.initial)
                }
                else -> (local ?: common)[name] = value
            }
        }
        require(charts.isNotEmpty()) { "No playable four-panel dance chart" }
        return Song(common["TITLE"].orEmpty().ifBlank { "Untitled" }, common["ARTIST"].orEmpty(),
            common["MUSIC"].orEmpty(), common["BACKGROUND"].orEmpty().ifBlank { common["BANNER"].orEmpty() },
            charts.sortedBy { it.meter }, common["SAMPLESTART"]?.toDoubleOrNull() ?: 0.0)
    }

    private class Timing(meta: Map<String,String>) {
        private val bpms = pairs(meta["BPMS"]).filter { it.second > 0 }
        val initial = bpms.firstOrNull()?.second ?: 120.0
        private val speeds = bpms.toMap()
        private val pauses = pairs(meta["STOPS"] ?: meta["FREEZES"]).toMap()
        private val delays = pairs(meta["DELAYS"]).toMap()
        private val warps = pairs(meta["WARPS"]).toMap()
        private val fakes = pairs(meta["FAKES"]).toMap()
        private val events = (speeds.keys + pauses.keys + delays.keys + warps.keys + fakes.keys).filter { it >= 0 }.sorted()
        private var cursor = 0
        private var beat = 0.0
        private var bpm = initial
        private var warpEnd = -1.0
        private var warpStart = -1.0
        private var fakeEnd = -1.0
        private var time = -(meta["OFFSET"]?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0)
        var skip = false
        private fun advance(to: Double) {
            time += max(0.0, to - max(beat, warpEnd)) * 60 / bpm
            beat = to
        }
        fun at(to: Double): Double {
            var stop = 0.0
            while (cursor < events.size && events[cursor] <= to) {
                val here = events[cursor++]
                advance(here)
                speeds[here]?.let { bpm = it }
                if (here >= warpEnd) {
                    time += delays[here] ?: 0.0
                    val pause = pauses[here] ?: 0.0
                    if (here == to) stop = pause
                    time += pause
                }
                warps[here]?.let { warpStart = here; warpEnd = max(warpEnd, here + it) }
                fakes[here]?.let { fakeEnd = max(fakeEnd, here + it) }
            }
            advance(to)
            skip = to < fakeEnd || (to > warpStart && to < warpEnd)
            require(time.isFinite() && abs(time) < 86400) { "Invalid chart timing" }
            return time - stop
        }
    }
}
