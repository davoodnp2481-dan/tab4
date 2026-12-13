package com.industrial.simulator.cabinet.teacher

/** "The n-th part of this kind" (by id), so a profile works for any cabinet the student builds. */
data class PartRef(val kind: String, val index: Int = 0)

/** [bt] = "*" matches any terminal of that part (bus bars). */
data class ExpectedLink(val a: PartRef, val at: String, val b: PartRef, val bt: String, val topic: String)

/**
 * What the teacher knows about one lesson: goal, required parts, the order of the wiring steps and the usual
 * mistakes. Built from the existing Lesson enum by [TeacherBridge]; the free design has an empty profile.
 */
data class LessonProfile(
    val id: String,
    val title: String,
    val problem: String,
    val goal: String,
    val requiredKinds: Set<String>,
    val expected: List<ExpectedLink>,
    val topics: List<String>,
    /** Only strict profiles judge a wire against the expected steps (the others have many valid wirings). */
    val strict: Boolean = false,
) {
    private fun id(s: CircuitSnapshot, r: PartRef) = s.partsOf(r.kind).getOrNull(r.index)?.id

    private fun satisfied(s: CircuitSnapshot, n: Nets, l: ExpectedLink): Boolean {
        val a = id(s, l.a) ?: return false
        val b = id(s, l.b) ?: return false
        if (l.bt == "*") return s.part(b)!!.terminals.any { n.same(a, l.at, b, it) }
        return n.same(a, l.at, b, l.bt)
    }

    /** Indexes of expected steps that already hold electrically (via wires, bars or terminal blocks). */
    fun done(s: CircuitSnapshot): Set<Int> {
        val n = s.nets()
        return expected.indices.filter { satisfied(s, n, expected[it]) && n.wired(id(s, expected[it].a)!!, expected[it].at) }.toSet()
    }

    /** First step not done yet, in lesson order. */
    fun next(s: CircuitSnapshot): ExpectedLink? { val d = done(s); return expected.withIndex().firstOrNull { it.index !in d }?.value }

    /** The expected steps a wire is about: both ends belong to the same step. */
    fun stepsOf(s: CircuitSnapshot, w: WireSnap): List<ExpectedLink> = expected.filter { l ->
        val a = id(s, l.a); val b = id(s, l.b)
        a != null && b != null && ((w.a == a && w.at == l.at && w.b == b && (l.bt == "*" || w.bt == l.bt)) || (w.b == a && w.bt == l.at && w.a == b && (l.bt == "*" || w.at == l.bt)))
    }

    /** Terminals that belong to some expected step, with the part each one is expected to reach. */
    fun partnersOf(s: CircuitSnapshot, partId: Int, terminal: String): List<Pair<Int, String>> = expected.mapNotNull { l ->
        val a = id(s, l.a); val b = id(s, l.b)
        when {
            a == null || b == null -> null
            a == partId && l.at == terminal -> b to l.bt
            b == partId && (l.bt == terminal || l.bt == "*") -> a to l.at
            else -> null
        }
    }

    companion object {
        val FREE = LessonProfile("free", "طراحی آزاد", "", "", emptySet(), emptyList(), emptyList())
        /** Parts that are never "the wrong choice": mounting hardware and the tester. */
        val NEUTRAL = setOf("RAIL", "DUCT", "TERMINAL", "NBAR", "EBAR", "GLAND", "PROBE")
    }
}
