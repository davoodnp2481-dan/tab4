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
    override val label get() = active()?.label ?: "بدون صدا"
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
    private val ones = listOf("صفر", "یک", "دو", "سه", "چهار", "پنج", "شش", "هفت", "هشت", "نه", "ده", "یازده", "دوازده", "سیزده", "چهارده", "پانزده", "شانزده", "هفده", "هجده", "نوزده")
    private val tens = listOf("", "", "بیست", "سی", "چهل", "پنجاه", "شصت", "هفتاد", "هشتاد", "نود")
    private val hundreds = listOf("", "صد", "دویست", "سیصد", "چهارصد", "پانصد", "ششصد", "هفتصد", "هشتصد", "نهصد")
    private val letters = mapOf('A' to "ای", 'B' to "بی", 'C' to "سی", 'D' to "دی", 'E' to "ای", 'F' to "اف", 'G' to "جی", 'H' to "اچ", 'I' to "آی", 'J' to "جی", 'K' to "کی",
        'L' to "ال", 'M' to "ام", 'N' to "ان", 'O' to "او", 'P' to "پی", 'Q' to "کیو", 'R' to "آر", 'S' to "اس", 'T' to "تی", 'U' to "یو", 'V' to "وی", 'W' to "دبلیو", 'X' to "ایکس", 'Y' to "وای", 'Z' to "زد")
    private val words = mapOf("PE" to "پی ایی", "PH" to "پی اچ", "SEL" to "سلکت", "DIN" to "دین", "DC" to "دی سی", "AC" to "ای سی", "LED" to "ال ای دی")

    fun number(n: Int): String {
        if (n < 0) return "منفی " + number(-n)
        if (n < 20) return ones[n]
        if (n < 100) return tens[n / 10] + if (n % 10 != 0) " و " + ones[n % 10] else ""
        if (n < 1000) return hundreds[n / 100] + if (n % 100 != 0) " و " + number(n % 100) else ""
        if (n < 10000) { val t = n / 1000; return (if (t == 1) "هزار" else ones[t] + " هزار") + if (n % 1000 != 0) " و " + number(n % 1000) else "" }
        return n.toString().map { ones[it - '0'] }.joinToString(" ")
    }

    private fun spell(s: String) = s.map { letters[it] ?: it.toString() }.joinToString(" ")

    fun normalize(input: String): String {
        var t = input
        t = t.map { when (it) { in '۰'..'۹' -> '0' + (it - '۰'); in '٠'..'٩' -> '0' + (it - '٠'); else -> it } }.joinToString("")
        t = t.replace(Regex("[⚠✅❌●■→←↑↓★•]"), " ").replace('‌', '‌')
        t = t.replace(Regex("\\bNO\\b"), "ان او").replace(Regex("\\bNC\\b"), "ان سی")
        t = t.replace(Regex("(\\d+)\\s*-\\s*(\\d+)")) { "${num(it.groupValues[1])} تا ${num(it.groupValues[2])}" }
        t = t.replace(Regex("([A-Z]{1,3}\\d?)\\s*-\\s*([A-Z]{1,3}\\d?)\\b")) { "${spellToken(it.groupValues[1])} تا ${spellToken(it.groupValues[2])}" }
        t = t.replace(Regex("(\\d+(?:\\.\\d+)?)\\s*(V|kW|kw|Hz|mA|A|mm)\\b")) { m -> numWord(m.groupValues[1]) + " " + when (m.groupValues[2]) { "V" -> "ولت"; "kW", "kw" -> "کیلووات"; "Hz" -> "هرتز"; "mA" -> "میلی‌آمپر"; "A" -> "آمپر"; else -> "میلی‌متر" } }
        t = t.replace(Regex("\\b[A-Za-z]{1,5}\\d{0,2}\\b")) { spellToken(it.value) }
        t = t.replace(Regex("\\d+(?:\\.\\d+)?")) { numWord(it.value) }
        t = t.replace(Regex("\\bA1\\b"), "اِی یک").replace(Regex("\\bA2\\b"), "اِی دو")
        t = t.replace(Regex("\\s+"), " ").trim()
        return PersianPronunciation.apply(t)
    }

    private fun num(s: String) = s.toIntOrNull()?.let { number(it) } ?: s
    private fun numWord(s: String): String = if (s.contains('.')) s.substringBefore('.').let { num(it) } + " ممیز " + s.substringAfter('.').map { ones[it - '0'] }.joinToString(" ") else num(s)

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
        val parts = Regex("[^.!؟?؛\\n]+[.!؟?؛]?").findAll(text).map { it.value.trim() }.filter { it.isNotEmpty() }.toList()
        parts.forEach { p ->
            val pause = when (p.last()) { '.' -> 180L; '؟', '?' -> 220L; '!' -> 160L; '؛' -> 110L; else -> 90L }
            out += Chunk(p.trimEnd('.', '!', '؟', '?', '؛').ifEmpty { p }, pause)
        }
        return out
    }

    /** Pitch and rate for a chunk: tone sets the base, a small deterministic variation avoids a flat robot voice. */
    fun prosody(tone: Tone, baseRate: Float, index: Int, question: Boolean): Pair<Float, Float> {
        val (r, p) = when (tone) {
            Tone.ALERT -> 1.08f to 1.08f
            Tone.CALM -> 1.04f to 0.98f
            Tone.ENCOURAGING -> 1.08f to 1.08f
            Tone.FRIENDLY -> 1.06f to 1.02f
        }
        val wobble = listOf(0f, 0.008f, -0.006f, 0.004f)[index % 4]
        // A modest lift also fixes older installs that still have the former 0.9 default saved.
        return (baseRate * 1.15f * r).coerceIn(0.75f, 2f) to (p + wobble + if (question) 0.04f else 0f).coerceIn(0.6f, 1.5f)
    }
}


/**
 * Lightweight Persian pronunciation hints for common electrical terms.
 * These marks are added only to the speech copy; the text shown to the learner stays unchanged.
 */
internal object PersianPronunciation {
    // Speech-only lexicon. These marks never alter the lesson text shown on screen.
    // The list intentionally covers the vocabulary used by the electrical teacher and
    // the most frequent Persian words in its explanations.
    private val words = mapOf(
        "کنتاکتور" to "کُنتاکتُر", "کنتاکت" to "کُنتاکت", "کنتاکتورها" to "کُنتاکتُرها",
        "درست" to "دُرُست", "نادرست" to "نادُرُست", "صحیح" to "صَحیح", "اشتباه" to "اِشتِباه",
        "بوبین" to "بُوبین", "بی‌متال" to "بی‌مِتال", "بیمتال" to "بی‌مِتال", "ترمینال" to "تِرمینال",
        "ولتاژ" to "وُلتاژ", "جریان" to "جَریان", "شستی" to "شَستی", "مدار" to "مَدار",
        "شبیه‌سازی" to "شَبیه‌سازی", "شبیه" to "شَبیه", "سازی" to "سازی", "اضافه‌بار" to "اِضافه‌بار",
        "اضافه" to "اِضافه", "بار" to "بار", "اتصال" to "اِتِّصال", "کوتاه" to "کوتاه",
        "مینیاتوری" to "مینیاتوری", "خودنگهدار" to "خودنِگهدار", "کابل" to "کابِل", "موتور" to "موتور",
        "فاز" to "فاز", "نول" to "نُول", "استارت" to "اِستارت", "استپ" to "اِستاپ",
        "رله" to "رِله", "تایمر" to "تایمِر", "فیوز" to "فیوز", "کلید" to "کِلید",
        "کلیدها" to "کِلیدها", "لامپ" to "لامپ", "چراغ" to "چِراغ", "روشن" to "رَوشَن",
        "خاموش" to "خاموش", "وصل" to "وَصل", "قطع" to "قَطع", "باز" to "باز", "بسته" to "بَسته",
        "قدرت" to "قُدرَت", "فرمان" to "فَرمان", "کمکی" to "کُمَکی", "اصلی" to "اَصلی",
        "حفاظت" to "حِفاظَت", "حفاظتی" to "حِفاظَتی", "ایمنی" to "ایمِنی", "خطر" to "خَطَر",
        "خطرناک" to "خَطَرناک", "برق" to "بَرق", "برقی" to "بَرقی", "صنعتی" to "صِنعتی",
        "الکتریکی" to "اِلِکتریکی", "الکتروموتور" to "اِلِکتروموتور", "مقاومت" to "مُقاوِمَت",
        "آمپر" to "آمپِر", "ولت" to "وُلت", "هرتز" to "هِرتز", "کیلووات" to "کیلُوات",
        "سه‌فاز" to "سِه‌فاز", "تک‌فاز" to "تَک‌فاز", "زمین" to "زَمین", "ارت" to "اَرت",
        "نشانگر" to "نِشانگَر", "ورودی" to "وُرودی", "خروجی" to "خُروجی", "ترانس" to "تِرانس",
        "تغذیه" to "تَغذِیِه", "منبع" to "مَنبَع", "ولتاژِ" to "وُلتاژِ", "جریانِ" to "جَریانِ",
        "سلام" to "سَلام", "استاد" to "اُستاد", "دانشجو" to "دانِشجو", "دانش‌آموز" to "دانِش‌آموز",
        "شما" to "شُما", "من" to "مَن", "ما" to "ما", "این" to "این", "آن" to "آن",
        "یک" to "یِک", "دو" to "دو", "سه" to "سِه", "چهار" to "چِهار", "پنج" to "پَنج",
        "برای" to "بَرای", "زیرا" to "زیرا", "اما" to "اَمّا", "اگر" to "اَگَر", "چون" to "چون",
        "چرا" to "چِرا", "چگونه" to "چِگونه", "کدام" to "کُدام", "کجا" to "کُجا",
        "ابتدا" to "اِبتِدا", "سپس" to "سِپَس", "بنابراین" to "بِنابراین", "درنتیجه" to "دَر نَتیجه",
        "بررسی" to "بَرسی", "بررسی‌کن" to "بَرسی کُن", "بررسی" to "بَرسی", "کن" to "کُن",
        "کنید" to "کُنید", "کنیم" to "کُنیم", "کند" to "کُنَد", "می‌کند" to "می‌کُنَد",
        "می‌کنید" to "می‌کُنید", "می‌شود" to "می‌شَوَد", "می‌شوند" to "می‌شَوَند", "شود" to "شَوَد", "می‌دهد" to "می‌دَهَد", "دهد" to "دَهَد", "می‌دهند" to "می‌دَهَند",
        "می‌گیرد" to "می‌گِیرد", "می‌گیرند" to "می‌گیرَند", "می‌گیرد" to "می‌گِیرد",
        "می‌خواهیم" to "می‌خواهیم", "می‌توانید" to "می‌تَوانید", "توانید" to "تَوانید",
        "باید" to "بایَد", "نباید" to "نَبایَد", "است" to "اَست", "هست" to "هَست",
        "نیست" to "نیست", "باشد" to "باشَد", "هستند" to "هَستَند", "دارید" to "دارید", "دارد" to "دارَد", "دارند" to "دارَند", "داشت" to "داشت", "دارد" to "دارَد",
        "دارد" to "دارَد", "دارند" to "دارَند", "شد" to "شُد", "شده" to "شُده",
        "شوند" to "شَوَند", "خواهد" to "خواهَد", "خواهدشد" to "خواهَد شُد",
        "می‌توانید" to "می‌تَوانید", "می‌توانی" to "می‌تَوانی", "می‌توان" to "می‌تَوان",
        "می‌خواهید" to "می‌خواهید", "می‌خواهی" to "می‌خواهی", "می‌خواهند" to "می‌خواهَند",
        "قرار" to "قَرار", "مهم" to "مُهِم", "مهم‌تر" to "مُهِم‌تَر", "مناسب" to "مُناسِب",
        "مطمئن" to "مُطمَئِن", "مشخص" to "مُشَخَّص", "مشکل" to "مُشکِل", "مشکلی" to "مُشکِلی",
        "علت" to "عِلَّت", "دلیل" to "دَلیل", "به‌درستی" to "بِه‌دُرُستی", "درست‌تر" to "دُرُست‌تَر", "روش" to "رَوِش", "راه‌حل" to "راه‌حَل",
        "راه‌حل‌ها" to "راه‌حَل‌ها", "مرحله" to "مَرحَله", "مراحل" to "مَراحِل", "قسمت" to "قِسمَت",
        "بخش" to "بَخش", "مسیر" to "مَسیر", "مسیرها" to "مَسیرها", "سیم" to "سیم",
        "سیم‌کشی" to "سیم‌کِشی", "اتصال‌ها" to "اِتِّصال‌ها", "اتصالات" to "اِتِّصالات",
        "نقطه" to "نُقطه", "نقاط" to "نُقاط", "پایه" to "پایه", "پایه‌ها" to "پایه‌ها",
        "ترتیب" to "تَرتیب", "شماره" to "شُماره", "شماره‌ها" to "شُماره‌ها", "علامت" to "عَلامَت",
        "علامت‌ها" to "عَلامَت‌ها", "عملکرد" to "عَمَلکَرد", "عمل" to "عَمَل", "فعال" to "فَعّال",
        "غیرفعال" to "غَیرفعّال", "فعالیت" to "فَعّالِیَّت", "تست" to "تِست", "آزمایش" to "آزمایش",
        "نتیجه" to "نَتیجه", "نتایج" to "نَتایِج", "درستی" to "دُرُستی", "اشتباهی" to "اِشتِباهی",
        "توجه" to "تَوَجُّه", "دقت" to "دِقَّت", "دقیق" to "دَقیق", "آرام" to "آرام",
        "آرام‌تر" to "آرام‌تَر", "سریع" to "سَریع", "سریع‌تر" to "سَریع‌تَر", "بعد" to "بَعد",
        "قبل" to "قَبل", "هم‌زمان" to "هَم‌زَمان", "همزمان" to "هَم‌زَمان", "هم" to "هَم",
        "همه" to "هَمه", "بعضی" to "بَعضی", "بسیاری" to "بِسیاری", "بیشتر" to "بیشتَر",
        "کمتر" to "کَمتَر", "بزرگ" to "بُزُرگ", "کوچک" to "کوچَک", "بالا" to "بالا",
        "پایین" to "پایین", "چپ" to "چَپ", "راست" to "راست", "داخل" to "داخِل",
        "خارج" to "خارِج", "روی" to "روی", "زیر" to "زیر", "کنار" to "کِنار",
        "بین" to "بِین", "نزدیک" to "نَزدیک", "دور" to "دور", "جدا" to "جُدا",
        "متصل" to "مُتَّصِل", "متصل‌به" to "مُتَّصِل بِه", "مستقیم" to "مُستَقیم",
        "غیرمستقیم" to "غَیرِمُستَقیم", "نرمال" to "نُرمال", "بازمانده" to "بازمانده",
        "خودکار" to "خودکار", "دستی" to "دَستی", "هوشمند" to "هوشمَند", "آموزشی" to "آموزِشی",
        "آموزش" to "آموزِش", "یادگیری" to "یادگیری", "یاد" to "یاد", "تمرین" to "تَمرین", "گفتار" to "گُفتار", "صحبت" to "صُحبَت", "صحبت‌کردن" to "صُحبَت کَردَن",
        "پرسش" to "پُرسِش", "پاسخ" to "پاسُخ", "سؤال" to "سُؤال", "سوال" to "سُؤال",
        "توضیح" to "تَوضیح", "توضیحات" to "تَوضیحات", "مثال" to "مِثال", "نمونه" to "نَمونه", "جمله" to "جُمله", "جملات" to "جُمَلات", "کلمه" to "کَلِمه", "کلمات" to "کَلِمات",
        "در" to "دَر", "از" to "اَز", "به" to "بِه", "با" to "با", "و" to "وُ",
        "یا" to "یا", "که" to "کِه", "را" to "را", "تا" to "تا", "همین" to "هَمین",
        "همان" to "هَمان", "هر" to "هَر", "هیچ" to "هیچ", "همچنین" to "هَمچُنین",
        "البته" to "اَلبَتّه", "فقط" to "فَقَط", "حتماً" to "حَتماً", "لطفاً" to "لُطفاً"
    )

    private val token = Regex("[\\p{L}\\u200c]+")
    private val suffixes = listOf("هایی", "های", "ها", "ترین", "تر", "مان", "تان", "شان", "م", "ت", "ش", "ی")

    private fun markToken(raw: String): String {
        words[raw]?.let { return it }
        val compact = raw.replace("‌", "")
        words[compact]?.let { return it }
        // Preserve common Persian prefixes while applying the known pronunciation to the stem.
        val prefix = when {
            raw.startsWith("نمی‌") -> "نَمی‌" to raw.removePrefix("نمی‌")
            raw.startsWith("می‌") -> "می‌" to raw.removePrefix("می‌")
            raw.startsWith("نمی") && raw.length > 3 -> "نَمی" to raw.removePrefix("نمی")
            raw.startsWith("می") && raw.length > 2 -> "می" to raw.removePrefix("می")
            else -> null
        }
        if (prefix != null) {
            val stem = prefix.second
            val marked = words[stem] ?: words[stem.replace("‌", "")]
            if (marked != null) return prefix.first + marked
        }
        for (suffix in suffixes) {
            if (compact.endsWith(suffix) && compact.length > suffix.length + 2) {
                val root = compact.removeSuffix(suffix)
                val marked = words[root] ?: continue
                return marked + suffix
            }
        }
        return raw
    }

    fun apply(input: String): String {
        // First resolve frequent multi-word expressions; then mark individual lexical tokens.
        var result = input
            .replace("اتصال کوتاه", "اِتِّصالِ کوتاه")
            .replace("مدار فرمان", "مَدارِ فَرمان")
            .replace("مدار قدرت", "مَدارِ قُدرَت")
            .replace("کلید استارت", "کِلیدِ اِستارت")
            .replace("کلید استپ", "کِلیدِ اِستاپ")
            .replace("کنتاکتور اصلی", "کُنتاکتُرِ اَصلی")
            .replace("کنتاکتور کمکی", "کُنتاکتُرِ کُمَکی")
        result = token.replace(result) { match -> markToken(match.value) }
        return result
    }
}
