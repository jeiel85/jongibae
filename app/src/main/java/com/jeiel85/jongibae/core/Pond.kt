package com.jeiel85.jongibae.core

import kotlin.random.Random

/** Where a boat that sets off comes to: the cells it passes in order, and whether it leaves the pond. When it does not, [stopper] is the cell that is in its way, or -1 where the water turns it in a ring. */
class Course(val cells: List<Int>, val out: Boolean, val stopper: Int, val heading: Int)

/**
 * Pond [number]: paper boats, each with its bow to one side, to be sent off one by one. A boat sails straight on until it has left the pond;
 * another boat or a lily pad in its way stops it, and a current turns it the way the current runs. The number seeds the pond, so it is the same for everyone.
 */
class Pond(val number: Int) {
    val wide: Int
    val tall: Int
    /** The heading of the boat in every cell at the start (0 up, 1 right, 2 down, 3 left), or -1 where there is none. */
    val boats: IntArray
    /** The cells where a lily pad lies; nothing passes these. */
    val pads: BooleanArray
    /** The way the water runs in a cell with a current, or -1. No boat lies on a current. */
    val flows: IntArray
    /** One order in which all the boats can be sent off. */
    val order: List<Int>

    val cells get() = wide * tall
    val count get() = order.size

    init {
        val (w, h) = SIZES[((number - 1) / 3).coerceAtMost(SIZES.lastIndex)]
        wide = w; tall = h
        var made: Triple<IntArray, BooleanArray, IntArray>? = null; var way: List<Int> = emptyList(); var tries = 0
        while (made == null) {
            val random = Random(number * 7919L + 41 + 104729L * tries++)
            val spots = (0 until w * h).shuffled(random)
            val padCount = if (number < 4) 0 else (1 + (number - 4) / 4).coerceAtMost(w * h / 10)
            val flowCount = if (number < 10) 0 else (1 + (number - 10) / 5).coerceAtMost(w * h / 12)
            // The first ponds have open water between the boats; from the eleventh on every cell is taken.
            val open = (w * h * (.35f - .035f * (number - 1)).coerceAtLeast(0f)).toInt()
            val p = BooleanArray(w * h); val f = IntArray(w * h) { -1 }; val b = IntArray(w * h) { -1 }
            spots.take(padCount).forEach { p[it] = true }
            spots.drop(padCount).take(flowCount).forEach { f[it] = random.nextInt(4) }
            val left = spots.drop(padCount + flowCount + open).toMutableSet()
            val sent = ArrayList<Int>()
            // The boats get their headings in an order in which they can leave: each one's course is clear of all that are still to get theirs.
            while (left.isNotEmpty()) {
                val free = ArrayList<Triple<Int, Int, Int>>()
                for (c in left) for (d in 0..3) course(w, h, p, f, c, d) { it in left }.let { if (it.out) free += Triple(c, d, it.cells.size + 1) }
                if (free.isEmpty()) break
                // A long way out is taken more often: such a boat waits for more of the others.
                var pick = random.nextInt(free.sumOf { it.third * it.third })
                val (c, d) = free.first { pick -= it.third * it.third; pick < 0 }
                b[c] = d; left -= c; sent += c
            }
            if (left.isEmpty()) { made = Triple(b, p, f); way = sent }
        }
        boats = made.first; pads = made.second; flows = made.third; order = way
    }

    /** The course of the boat at [from] with the others where [there] says. */
    fun course(from: Int, there: (Int) -> Boolean) = course(wide, tall, pads, flows, from, boats[from], there)

    companion object {
        val DX = intArrayOf(0, 1, 0, -1)
        val DY = intArrayOf(-1, 0, 1, 0)
        private val SIZES = listOf(4 to 5, 5 to 6, 5 to 7, 6 to 7, 6 to 8, 7 to 8, 7 to 9, 8 to 9, 8 to 10)

        private fun course(w: Int, h: Int, pads: BooleanArray, flows: IntArray, from: Int, heading: Int, there: (Int) -> Boolean): Course {
            val cells = ArrayList<Int>(); val seen = HashSet<Int>()
            var x = from % w; var y = from / w; var d = heading
            while (true) {
                x += DX[d]; y += DY[d]
                if (x !in 0 until w || y !in 0 until h) return Course(cells, true, -1, d)
                val c = y * w + x
                if (pads[c] || c == from || there(c)) return Course(cells, false, c, d)
                // Water that brings a boat round to where it has been holds it for good.
                if (!seen.add(c * 4 + d)) return Course(cells, false, -1, d)
                cells += c
                if (flows[c] >= 0) d = flows[c]
            }
        }
    }
}
