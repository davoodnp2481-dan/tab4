package com.industrial.simulator.cabinet.teacher

/** A speech engine: neural voice pack or the phone's own TextToSpeech. Engines speak one utterance at a time. */
interface VoiceEngine {
    val id: String
    val label: String
    /** True when the engine can speak Persian right now. */
    fun isAvailable(): Boolean
    /** Speaks [text] (already normalised for speech) and calls [done] with true on success, false on failure. */
    fun speak(text: String, tone: Tone, rate: Float, volume: Float, done: (Boolean) -> Unit)
    fun stop()
    fun release()
}

data class VoiceStatus(val engineLabel: String, val fallback: Boolean, val notice: String?)

/**
 * Chooses the best working engine (neural first, system TTS as fallback) and tells the student openly when the
 * fallback voice is in use. If the active engine fails during speech, the next one takes over.
 */
class TeacherVoice(private val engines: List<VoiceEngine>, private val onStatus: (VoiceStatus) -> Unit = {}) : VoiceEngine {
    override val id = "composite"
    override val label get() = active()?.label ?: "بِدونِ صِدا"
    private var failed = HashSet<String>()
    private var announced: String? = null

    private fun active(): VoiceEngine? = engines.firstOrNull { it.id !in failed && it.isAvailable() }
    override fun isAvailable() = active() != null

    fun status(): VoiceStatus {
        val a = active()
        val fallback = a != null && a !== engines.first()
        val notice = when {
            a == null -> "صدای فارسی در دسترس نیست (نه صدای عصبی برنامه و نه موتور فارسی گوشی)؛ استاد به کارش ادامه می‌دهد و متن توضیحات را نمایش می‌دهد."
            fallback -> "صدای عصبی فارسی نصب یا قابل استفاده نیست؛ صدای جایگزین (${a.label}) فعال شد."
            else -> null
        }
        return VoiceStatus(a?.label ?: "بدون صدا", fallback, notice)
    }

    override fun speak(text: String, tone: Tone, rate: Float, volume: Float, done: (Boolean) -> Unit) {
        val e = active()
        if (e == null) { announce(); done(false); return }
        announce()
        e.speak(text, tone, rate, volume) { ok ->
            if (!ok) { failed += e.id; announce(); val next = active(); if (next != null) next.speak(text, tone, rate, volume, done) else done(false) } else done(true)
        }
    }

    private fun announce() { val s = status(); if (s.notice != announced) { announced = s.notice; onStatus(s) } }
    override fun stop() { engines.forEach { it.stop() } }
    override fun release() { engines.forEach { it.release() } }
}

/** Turns technical text into something a Persian voice reads correctly (NO, A1, 13, 95 ...). */
object SpeechNormalizer {
    private val ones = listOf("صِفْر", "یک", "دُو", "سِه", "چِهار", "ْپَنْج", "ْشِش", "ْهَفْت", "ْهَشْت", "نُه", "دَه", "یازْدَه", "دَوازْدَه", "سیزْدَه", "چِهارْدَه", "پانزْدَه", "شانزْدَه", "هِفْدَه", "هِجْدَه", "نوزْدَه")
    private val tens = listOf("", "", "ْبیسْت", "سِی", "ْچِهِل", "ْپَنْجاه", "ْشَصْت", "ْهَفْتاد", "ْهَشْتاد", "ْنَوَد")
    private val hundreds = listOf("", "ْصَد", "ْدِویسْت", "سیْصَد", "چِهارصَد", "پانْصَد", "شِشْصَد", "هَفتْصَد", "هَشتْصَد", "نُهصَد")
    private val letters = mapOf('A' to " اي", 'B' to "بی", 'C' to "سی", 'D' to "دی", 'E' to " اي", 'F' to "اِف", 'G' to "جی", 'H' to "اِچ", 'I' to "آی", 'J' to "جی", 'K' to "کَی",
        'L' to "اِل", 'M' to "اِم", 'N' to "اِن", 'O' to "اُو", 'P' to "پی", 'Q' to "کِیو", 'R' to "ْآر", 'S' to "ْاِس", 'T' to "تی", 'U' to "یو", 'V' to "وی", 'W' to "دَبِلْیو", 'X' to "ایکس", 'Y' to "وای", 'Z' to "زِد")
    private val words = mapOf("PE" to "پی ایی", "PH" to "پی اچ", "SEL" to "ْسِلِکْت", "DIN" to "دین", "DC" to "دی سی", "AC" to "ای سی", "LED" to "ال ای دی")

    fun number(n: Int): String {
        if (n < 0) return "مَنْفی" + number(-n)
        if (n < 20) return ones[n]
        if (n < 100) return tens[n / 10] + if (n % 10 != 0) "َو" + ones[n % 10] else ""
        if (n < 1000) return hundreds[n / 100] + if (n % 100 != 0) " و " + number(n % 100) else ""
        if (n < 10000) { val t = n / 1000; return (if (t == 1) "هِزار" else ones[t] + "هِزار") + if (n % 1000 != 0) " و " + number(n % 1000) else "" }
        return n.toString().map { ones[it - '0'] }.joinToString(" ")
    }

    private fun spell(s: String) = s.map { letters[it] ?: it.toString() }.joinToString(" ")

    fun normalize(input: String): String {
        var t = input
        t = t.map { when (it) { in '۰'..'۹' -> '0' + (it - '۰'); in '٠'..'٩' -> '0' + (it - '٠'); else -> it } }.joinToString("")
        t = t.replace(Regex("[⚠✅❌●■→←↑↓★•]"), " ").replace('‌', '‌')
        t = t.replace(Regex("\\bNO\\b"), "اِنْ اُو").replace(Regex("\\bNC\\b"), "اِنْ سی")
        t = t.replace(Regex("(\\d+)\\s*-\\s*(\\d+)")) { "${num(it.groupValues[1])} تا ${num(it.groupValues[2])}" }
        t = t.replace(Regex("([A-Z]{1,3}\\d?)\\s*-\\s*([A-Z]{1,3}\\d?)\\b")) { "${spellToken(it.groupValues[1])} تا ${spellToken(it.groupValues[2])}" }
        t = t.replace(Regex("(\\d+(?:\\.\\d+)?)\\s*(V|kW|kw|Hz|mA|A|mm)\\b")) { m -> numWord(m.groupValues[1]) + " " + when (m.groupValues[2]) { "V" -> "وُلْت"; "kW", "kw" -> "کیلووات"; "Hz" -> "ْهِرتْز"; "mA" -> "میلی‌آمْپِر"; "A" -> "آمْپِر"; else -> "میلی‌مِتْر" } }
        t = t.replace(Regex("\\b[A-Za-z]{1,5}\\d{0,2}\\b")) { spellToken(it.value) }
        t = t.replace(Regex("\\d+(?:\\.\\d+)?")) { numWord(it.value) }
        return t.replace(Regex("\\s+"), " ").trim()
    }

    private fun num(s: String) = s.toIntOrNull()?.let { number(it) } ?: s
    private fun numWord(s: String): String = if (s.contains('.')) s.substringBefore('.').let { num(it) } + "ْمُمَیِز" + s.substringAfter('.').map { ones[it - '0'] }.joinToString(" ") else num(s)

    private fun spellToken(tok: String): String {
        words[tok.uppercase()]?.let { return it }
        val m = Regex("^([A-Za-z]+)(\\d*)$").matchEntire(tok) ?: return tok
        val l = m.groupValues[1]; val d = m.groupValues[2]
        val letterPart = if (l.length == 1 && l == "N") "نول" else spell(l.uppercase())
        return if (d.isEmpty()) letterPart else "$letterPart ${num(d)}"
    }

    data class Chunk(val text: String, val pauseMs: Long)

    /** Sentences with natural pauses; used by engines that speak chunk by chunk. */
    fun chunks(text: String): List<Chunk> {
        val out = ArrayList<Chunk>()
        val parts = Regex("[^.!؟?؛\\ ]+[.!؟?؛]?").findAll(text).map { it.value.trim() }.filter { it.isNotEmpty() }.toList()
        parts.forEach { p ->
            val pause = when (p.last()) { '.' -> 450L; '؟', '?' -> 520L; '!' -> 400L; '؛' -> 280L; else -> 350L }
            out += Chunk(p.trimEnd('.', '!', '؟', '?', '؛').ifEmpty { p }, pause)
        }
        return out
    }

    /** Pitch and rate for a chunk: tone sets the base, a small deterministic variation avoids a flat robot voice. */
    fun prosody(tone: Tone, baseRate: Float, index: Int, question: Boolean): Pair<Float, Float> {
        val (r, p) = when (tone) { Tone.ALERT -> 1.08f to 1.08f; Tone.CALM -> 0.92f to 0.98f; Tone.ENCOURAGING -> 1.0f to 1.1f; Tone.FRIENDLY -> 0.97f to 1.03f }
        val wobble = listOf(0f, 0.02f, -0.015f, 0.01f)[index % 4]
        return (baseRate * r).coerceIn(0.5f, 2f) to (p + wobble + if (question) 0.06f else 0f).coerceIn(0.6f, 1.5f)
    }
}
