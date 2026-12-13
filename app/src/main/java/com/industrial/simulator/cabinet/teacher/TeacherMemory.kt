package com.industrial.simulator.cabinet.teacher

data class TopicStat(
    val topic: String, val successes: Int = 0, val errors: Int = 0, val hints: Int = 0,
    val lastSeen: Long = 0L, val lastError: Long = 0L,
) {
    /** Needs review: more than one slip and slips outweigh successes. */
    val weak get() = errors >= 2 && errors > successes
    val strong get() = successes >= 3 && successes >= errors * 2
}

/** Persistent storage contract. SQLite on the phone ([SqliteTeacherStore]), memory in tests. */
interface TeacherStore {
    fun topics(): List<TopicStat>
    fun putTopic(t: TopicStat)
    fun get(key: String): String?
    fun put(key: String, value: String)
    fun clearAll()
}

class InMemoryTeacherStore : TeacherStore {
    private val t = HashMap<String, TopicStat>()
    private val kv = HashMap<String, String>()
    override fun topics() = t.values.toList()
    override fun putTopic(t: TopicStat) { this.t[t.topic] = t }
    override fun get(key: String) = kv[key]
    override fun put(key: String, value: String) { kv[key] = value }
    override fun clearAll() { t.clear(); kv.clear() }
}

data class SessionInfo(val isNew: Boolean, val daysAway: Int)

/**
 * The teacher's long-term memory of the student: lessons done, repeated mistakes, topics to review, estimated
 * level. Only what was actually observed is stored; nothing leaves the phone. Cleared only on the student's request.
 */
class TeacherMemory(private val store: TeacherStore, private val clock: () -> Long = System::currentTimeMillis) {
    private fun num(key: String) = store.get(key)?.toLongOrNull() ?: 0L
    private fun inc(key: String, by: Long = 1) = store.put(key, (num(key) + by).toString())

    fun startSession(): SessionInfo {
        val last = num("last_active"); val now = clock()
        val first = num("sessions") == 0L
        inc("sessions")
        store.put("last_active", now.toString())
        return SessionInfo(first, if (last == 0L) 0 else ((now - last) / 86_400_000L).toInt())
    }

    fun touch() = store.put("last_active", clock().toString())

    private fun stat(topic: String) = store.topics().firstOrNull { it.topic == topic } ?: TopicStat(topic)

    fun recordMistake(topic: String) = store.putTopic(stat(topic).let { it.copy(errors = it.errors + 1, lastSeen = clock(), lastError = clock()) })
    fun recordSuccess(topic: String) = store.putTopic(stat(topic).let { it.copy(successes = it.successes + 1, lastSeen = clock()) })
    fun recordHint(topic: String?) {
        inc("hints")
        if (topic != null) store.putTopic(stat(topic).let { it.copy(hints = it.hints + 1, lastSeen = clock()) })
    }

    /** [lesson] = lesson id or "free"; [unaided] = completed without any hint. */
    fun recordCompletion(lesson: String, ok: Boolean, unaided: Boolean, score: Int = 0) {
        if (ok) { inc("completed"); if (unaided) inc("completed_unaided"); store.put("done_$lesson", "1"); store.put("score_$lesson", maxOf(score.toLong(), num("score_$lesson")).toString()) }
        else inc("failed")
        touch()
    }

    fun isDone(lesson: String) = store.get("done_$lesson") == "1"
    fun hintsFor(lesson: String) = num("lesson_hints_$lesson").toInt()
    fun addLessonHint(lesson: String) = inc("lesson_hints_$lesson")
    fun resetLessonHints(lesson: String) = store.put("lesson_hints_$lesson", "0")

    fun weakTopics(n: Int = 3) = store.topics().filter { it.weak }.sortedByDescending { it.lastError }.take(n).map { it.topic }

    fun profile(): LearningProfile {
        val topics = store.topics()
        val completed = num("completed").toInt(); val failed = num("failed").toInt(); val sessions = num("sessions").toInt()
        val errors = topics.sumOf { it.errors }; val good = topics.sumOf { it.successes }
        var level = when { completed + sessions / 4 >= 6 -> Level.ADVANCED; completed + sessions / 4 >= 2 -> Level.MID; else -> Level.BASIC }
        // many slips relative to successes: explain at a simpler level, never harder
        if (errors > good * 3 / 2 + 2) level = level.lower()
        return LearningProfile(level, completed, failed, num("hints").toInt(), sessions,
            weakTopics(), topics.filter { it.strong }.map { it.topic }, num("last_active"))
    }

    fun clear() = store.clearAll()
}
