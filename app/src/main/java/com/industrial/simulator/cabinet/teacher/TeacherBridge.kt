package com.industrial.simulator.cabinet.teacher

import com.industrial.simulator.cabinet.Cabinet
import com.industrial.simulator.cabinet.Check
import com.industrial.simulator.cabinet.Kind
import com.industrial.simulator.cabinet.Lesson
import com.industrial.simulator.simulation.SimResult

/*
 * The only place where the teacher touches the real app types. It copies what the teacher is allowed to see
 * (Cabinet, SimulationEngine result, Lesson) into the plain snapshot classes. Read-only: nothing here can
 * change the cabinet or the simulation.
 */

fun Cabinet.toTeacherParts(): List<PartSnap> = items.filter { it.kind != Kind.PROBE }.map {
    PartSnap(it.id, it.kind.name, it.kind.title, names(it), it.dead, it.host, it.x, it.y, it.vertical, it.flipped)
}

fun Cabinet.toTeacherWires(): List<WireSnap> = allWires().map { WireSnap(it.a, it.at, it.b, it.bt, it.broken, auto = it !in wires) }

fun SimResult.toTeacherSim(running: Boolean, pressed: Set<String>) = SimSnap(
    running = running, coilsOn = coilsOn, active = active, latched = latched, burnt = burnt, pressed = pressed,
    faults = faults.map { FaultSnap(it.message, it.fatal) }, wireLabels = wireLabels,
)

fun Cabinet.toTeacherSnapshot(lesson: Lesson?, result: SimResult?, running: Boolean, pressed: Set<String>) = CircuitSnapshot(
    parts = toTeacherParts(), wires = toTeacherWires(),
    sim = if (running && result != null) result.toTeacherSim(true, pressed) else if (running) SimSnap(true, pressed = pressed) else null,
    lessonId = lesson?.name, troubleshooting = wires.any { it.broken } || items.any { it.dead },
)

fun List<Check>.toTeacherChecks() = map { CheckSnap(it.title, it.passed) }

/** One teaching profile per existing lesson; the free design has none and is never judged against steps. */
object LessonProfiles {
    private fun link(ak: String, at: String, bk: String, bt: String, topic: String, ai: Int = 0, bi: Int = 0) = ExpectedLink(PartRef(ak, ai), at, PartRef(bk, bi), bt, topic)

    private val base = listOf(
        link("GLAND", "L", "MCB1", "1", "phase_neutral"),
        link("MCB1", "2", "START", "13", "start_stop"),
        link("START", "14", "CONTACTOR", "A1", "contactor"),
        link("CONTACTOR", "A2", "NBAR", "*", "phase_neutral"),
    )
    private val hold = listOf(
        link("GLAND", "L", "MCB1", "1", "phase_neutral"),
        link("MCB1", "2", "STOP", "11", "start_stop"),
        link("STOP", "12", "START", "13", "start_stop"),
        link("START", "14", "CONTACTOR", "A1", "contactor"),
        link("CONTACTOR", "13", "STOP", "12", "self_hold"),
        link("CONTACTOR", "14", "CONTACTOR", "A1", "self_hold"),
        link("CONTACTOR", "A2", "NBAR", "*", "phase_neutral"),
    )
    private val loose = listOf(link("GLAND", "L", "MCB1", "1", "phase_neutral"), link("CONTACTOR", "A2", "NBAR", "*", "phase_neutral"))

    fun of(lesson: Lesson?): LessonProfile? {
        if (lesson == null) return null
        val kinds = lesson.start().items.map { it.kind.name }.toSet()
        val (links, topics, strict) = when (lesson) {
            Lesson.JOG -> Triple(base, listOf("contactor", "start_stop", "no_nc"), true)
            Lesson.HOLD -> Triple(hold, listOf("self_hold", "start_stop", "no_nc"), true)
            Lesson.THERMAL -> Triple(hold, listOf("thermal", "self_hold", "protection_circuits"), true)
            Lesson.STATIONS -> Triple(loose, listOf("stations", "start_stop", "self_hold"), false)
            Lesson.INTERLOCK -> Triple(loose, listOf("interlock", "no_nc", "forward_reverse"), false)
        }
        return LessonProfile(lesson.name, lesson.title, lesson.problem, lesson.goal, kinds, links, topics, strict)
    }
}
