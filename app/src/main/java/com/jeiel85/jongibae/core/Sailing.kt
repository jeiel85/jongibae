package com.jeiel85.jongibae.core

/** One pond being cleared: the boats sent off so far, and how often one was nudged with no way out. [log] is an earlier [Sailing.log]. */
class Sailing(val pond: Pond, log: String = "") {
    private val here = BooleanArray(pond.cells) { pond.boats[it] >= 0 }
    private val sent = ArrayList<Int>()
    /** How often a boat was sent that could not leave. */
    var bumps = 0; private set

    init {
        // A log is used only when every boat in it could have left in that order.
        val parts = log.split("|")
        val old = parts[0].split(",").filter { it.isNotEmpty() }.map { it.toIntOrNull() }
        if (parts.size > 2 || !old.all { it != null && it in here.indices && here[it] && tap(it)!!.out }) reset()
        else bumps = parts.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
    }

    /** Whether the boat of [cell] is still on the pond. */
    fun there(cell: Int) = here[cell]
    val left get() = here.count { it }
    val gone get() = sent.size
    val last get() = sent.lastOrNull()
    val done get() = left == 0
    val log get() = sent.joinToString(",") + if (bumps > 0) "|$bumps" else ""

    /** The course the boat at [cell] would take now; null where there is no boat. */
    fun course(cell: Int) = if (cell in here.indices && here[cell]) pond.course(cell) { here[it] } else null

    /** Sends the boat at [cell] off: it leaves when its course is clear, and counts as a bump when not. Returns the course it took, or null where there is no boat. */
    fun tap(cell: Int): Course? {
        val course = course(cell) ?: return null
        if (course.out) { here[cell] = false; sent += cell } else bumps++
        return course
    }

    /** Brings the boat that left last back; false when none has left, or all have. */
    fun undo(): Boolean {
        if (sent.isEmpty() || done) return false
        here[sent.removeAt(sent.lastIndex)] = true
        return true
    }

    fun reset() { for (c in here.indices) here[c] = pond.boats[c] >= 0; sent.clear(); bumps = 0 }

    /** A boat that can leave now; null when all have. There always is one: whichever is first in the pond's own order. */
    fun hint() = pond.order.firstOrNull { here[it] }
}
