package com.jeiel85.jongibae

import com.jeiel85.jongibae.core.Pond
import com.jeiel85.jongibae.core.Sailing
import org.junit.Assert.*
import org.junit.Test

class CoreTest {
    private val ponds = (1..36).map { Pond(it) }
    /** Whether the boat at [cell] can leave, found another way than the game does: by walking its way cell by cell over a plain picture of the pond. */
    private fun leaves(p: Pond, here: (Int) -> Boolean, cell: Int): Boolean {
        var x = cell % p.wide; var y = cell / p.wide; var d = p.boats[cell]
        repeat(p.cells * 4 + 4) {
            when (d) { 0 -> y--; 1 -> x++; 2 -> y++; else -> x-- }
            if (x < 0 || y < 0 || x >= p.wide || y >= p.tall) return true
            val c = y * p.wide + x
            if (p.pads[c] || here(c) || c == cell) return false
            if (p.flows[c] >= 0) d = p.flows[c]
        }
        return false   // still going round after every cell and heading has had its turn
    }

    @Test fun `a pond is the same every time, and later ones are bigger and fuller`() {
        for (n in listOf(1, 9, 23)) { assertArrayEquals(Pond(n).boats, Pond(n).boats); assertArrayEquals(Pond(n).flows, Pond(n).flows); assertEquals(Pond(n).order, Pond(n).order) }
        assertEquals(20, ponds[0].cells); assertEquals(13, ponds[0].count); assertEquals(80, ponds.last().cells)
        assertTrue(ponds.zipWithNext().all { (a, b) -> a.cells <= b.cells })
        assertTrue(ponds.take(3).all { p -> p.pads.none { it } && p.flows.all { it < 0 } })
        assertTrue(ponds.drop(3).all { p -> p.pads.any { it } }); assertTrue(ponds.drop(9).all { p -> p.flows.any { it >= 0 } }); assertTrue(ponds.take(9).all { p -> p.flows.all { it < 0 } })
        // From the eleventh pond on there is no open water: every cell holds a boat, a lily pad or a current.
        for (p in ponds.drop(10)) assertEquals("pond ${p.number}", p.cells, p.count + p.pads.count { it } + p.flows.count { it >= 0 })
        assertFalse(ponds[0].boats.contentEquals(ponds[1].boats))
    }

    @Test fun `boats, lily pads and currents never share a cell, and the pond's own order sends every boat off`() = ponds.forEach { p ->
        for (c in 0 until p.cells) assertTrue("pond ${p.number} cell $c", listOf(p.boats[c] >= 0, p.pads[c], p.flows[c] >= 0).count { it } <= 1)
        assertTrue(p.boats.all { it in -1..3 }); assertTrue(p.flows.all { it in -1..3 })
        assertEquals((0 until p.cells).filter { p.boats[it] >= 0 }.toSet(), p.order.toSet()); assertEquals(p.order.size, p.order.toSet().size)
        val s = Sailing(p)
        for (c in p.order) { assertTrue("pond ${p.number} boat $c", leaves(p, { s.there(it) }, c)); assertTrue(s.tap(c)!!.out) }
        assertTrue(s.done); assertEquals(0, s.bumps); assertNull(s.hint())
    }

    @Test fun `a boat leaves exactly when its way is clear, whatever was sent before it`() {
        val random = kotlin.random.Random(5)
        for (p in ponds) repeat(3) {
            val s = Sailing(p); var bumps = 0
            while (!s.done) {
                // Every boat on the pond is judged the same by the game and by the plain walk, and at least one can always leave.
                val free = (0 until p.cells).filter { s.there(it) && leaves(p, { c -> s.there(c) }, it) }
                assertTrue("pond ${p.number} stuck with ${s.left}", free.isNotEmpty())
                for (c in 0 until p.cells) if (s.there(c)) assertEquals("pond ${p.number} boat $c", c in free, s.course(c)!!.out)
                assertTrue(s.hint() in free)
                val shut = (0 until p.cells).filter { s.there(it) && it !in free }
                if (shut.isNotEmpty() && random.nextInt(4) == 0) {
                    val c = shut.random(random); val course = s.tap(c)!!
                    assertFalse(course.out); assertTrue(s.there(c)); bumps++
                    // What stops a boat is a lily pad or another boat next to the last cell it reached, or water that only goes round.
                    if (course.stopper >= 0) assertTrue(p.pads[course.stopper] || s.there(course.stopper))
                }
                val c = free.random(random); val before = s.left
                assertTrue(s.tap(c)!!.out); assertFalse(s.there(c)); assertEquals(before - 1, s.left)
            }
            assertEquals(bumps, s.bumps); assertEquals(p.count, s.gone)
        }
    }

    @Test fun `a course runs straight to the edge, turns with a current, and stops at a boat or a lily pad`() {
        // On every pond: the cells of a course are next to each other, none holds a boat or a lily pad, and a clear course ends at the edge it heads for.
        for (p in ponds) {
            val s = Sailing(p)
            for (c in 0 until p.cells) {
                val course = s.course(c) ?: continue
                var at = c
                for (next in course.cells) {
                    assertEquals("pond ${p.number} $c", 1, kotlin.math.abs(at % p.wide - next % p.wide) + kotlin.math.abs(at / p.wide - next / p.wide))
                    assertFalse(p.pads[next]); assertFalse(s.there(next)); at = next
                }
                if (course.out) assertTrue(when (course.heading) { 0 -> at / p.wide == 0; 1 -> at % p.wide == p.wide - 1; 2 -> at / p.wide == p.tall - 1; else -> at % p.wide == 0 })
                else if (course.stopper >= 0) assertEquals(1, kotlin.math.abs(at % p.wide - course.stopper % p.wide) + kotlin.math.abs(at / p.wide - course.stopper / p.wide))
                if (p.flows.all { it < 0 }) { assertEquals(p.boats[c], course.heading); assertTrue(course.cells.all { it % p.wide == c % p.wide } || course.cells.all { it / p.wide == c / p.wide }) }
            }
            assertNull(s.course(-1)); assertNull(s.course(p.cells)); (0 until p.cells).firstOrNull { p.boats[it] < 0 }?.let { assertNull(s.course(it)); assertNull(s.tap(it)) }
        }
        // Some boat somewhere is turned by a current on its way out, and some pond has a boat that a lily pad holds for good.
        assertTrue(ponds.any { p -> p.order.any { c -> Sailing(p).let { s -> p.order.takeWhile { it != c }.forEach { s.tap(it) }; s.course(c)!!.let { it.out && it.heading != p.boats[c] } } } })
    }

    @Test fun `the ponds are not all plain, few boats can leave at the start and many wait for others`() {
        for (p in ponds.drop(3)) {
            val s = Sailing(p); val free = (0 until p.cells).count { s.there(it) && s.course(it)!!.out }
            assertTrue("pond ${p.number}: $free of ${p.count} free at the start", free in 1..p.count * 6 / 10)
        }
        val late = ponds.drop(12).map { p -> Sailing(p).let { s -> (0 until p.cells).count { s.there(it) && s.course(it)!!.out } * 100 / p.count } }
        assertTrue("free at the start, in percent: $late", late.average() < 40)
    }

    @Test fun `taking back brings the last boat home, and bumps are kept`() {
        val p = ponds[7]; val s = Sailing(p)
        assertFalse(s.undo())
        val shut = (0 until p.cells).first { s.there(it) && !s.course(it)!!.out }
        s.tap(shut); s.tap(shut); assertEquals(2, s.bumps); assertEquals("|2", s.log)
        val (a, b) = p.order
        s.tap(a); s.tap(b); assertEquals(b, s.last); assertEquals("$a,$b|2", s.log)
        assertTrue(s.undo()); assertTrue(s.there(b)); assertFalse(s.there(a)); assertEquals(a, s.last); assertEquals(2, s.bumps)
        assertTrue(s.undo()); assertFalse(s.undo()); assertEquals(p.count, s.left)
        s.reset(); assertEquals(0, s.bumps); assertEquals("", s.log)
        for (c in p.order) s.tap(c)
        assertTrue(s.done); assertFalse(s.undo())
    }

    @Test fun `a pond comes back from its log, and a log that could not have been played is not used`() {
        val p = ponds[13]; val s = Sailing(p)
        val shut = (0 until p.cells).first { s.there(it) && !s.course(it)!!.out }
        s.tap(shut); repeat(9) { s.tap(s.hint()!!) }
        val back = Sailing(p, s.log)
        assertEquals(s.log, back.log); assertEquals(1, back.bumps); assertEquals((0 until p.cells).map { s.there(it) }, (0 until p.cells).map { back.there(it) })
        val first = p.order[0]; val water = (0 until p.cells).first { p.boats[it] < 0 }
        for (bad in listOf("x", "$shut", "$first,$first", "$water", "999", "-1", "$first|1|2", "$first,,x")) { val x = Sailing(p, bad); assertEquals("log $bad", "", x.log); assertEquals(p.count, x.left); assertEquals(0, x.bumps) }
        assertEquals(0, Sailing(p, "$first|x").bumps); assertEquals(0, Sailing(p, "$first|-3").bumps); assertEquals("$first", Sailing(p, "$first|x").log)
        val whole = Sailing(p); for (c in p.order) whole.tap(c)
        assertTrue(Sailing(p, whole.log).done)
    }
}
