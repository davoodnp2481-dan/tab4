package com.industrial.simulator.cabinet.teacher

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File
import java.util.concurrent.Executors

/**
 * The teacher's own Persian neural voice (a Piper/VITS model run offline by sherpa-onnx). It does not use the phone's
 * text-to-speech at all, so it works on phones without a Persian TTS engine.
 *
 * Voice packs: a folder with model.onnx, tokens.txt and espeak-ng-data/. The pack shipped in the APK assets
 * (assets/teacher/voices/<name>) is copied once into the app's private folder; more packs can be placed there too.
 * The model is loaded lazily on the first sentence and freed in [release]. If anything fails, [speak] reports false and
 * TeacherVoice switches to the fallback engine.
 */
class NeuralVoiceSlot(
    private val context: Context,
    private val models: TeacherModelManager,
    private val voiceId: () -> String,
) : VoiceEngine {
    override val id = "neural"
    override val label = "صدای عصبی فارسی (آفلاین)"

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "teacher-neural-voice").apply { isDaemon = true } }
    @Volatile private var installed = false
    @Volatile private var broken = false
    @Volatile private var released = false
    private val bundled: Boolean = runCatching {
        context.assets.list("teacher/voices").orEmpty().any { context.assets.list("teacher/voices/$it").orEmpty().contains("model.onnx") }
    }.getOrDefault(false)
    private val gen = java.util.concurrent.atomic.AtomicInteger()
    @Volatile private var track: AudioTrack? = null
    private var tts: OfflineTts? = null
    private var loadedPack: String? = null

    /** Changes with every installed APK: old crash notes and old copied voice files are dropped after an update. */
    private val build: String = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString() }.getOrDefault("0")

    private fun stage(s: String) { runCatching { models.neuralStage.writeText(s) } }
    private fun report(s: String) { runCatching { models.neuralDiag.writeText(s) } }

    init {
        // Crash guard: a native crash cannot be caught, so every risky step leaves a note first. If the last note of the
        // previous run is not an "ok..." note, the app died inside the neural engine: switch it off and say where.
        if (runCatching { models.neuralOff.takeIf { it.isFile }?.readText() }.getOrNull().let { it != null && it != build }) models.resetNeural()
        val last = runCatching { models.neuralStage.takeIf { it.isFile }?.readText() }.getOrNull()
        if (last != null && !last.startsWith("ok")) {
            report("برنامه در اجرای قبلی هنگام کار صدای عصبی بسته شد (مرحله: $last). صدای عصبی غیرفعال شد و صدای جایگزین استفاده می‌شود.")
            runCatching { models.neuralOff.writeText(build) }
            stage("ok-disabled")
        }
        if (models.neuralOff.isFile) broken = true
        worker.execute {
            runCatching { installBundledPacks() }.onFailure { report("نصب صدا ناموفق: $it") }
            installed = true
            // Load the neural model in the background so the first student-facing sentence does not pay
            // the model-initialization cost.
            runCatching { pack()?.let { engine(it) } }.onFailure { report("آماده‌سازی صدای عصبی ناموفق: $it") }
        }
    }

    private fun pack(): VoicePack? {
        val all = models.voices()
        return all.firstOrNull { it.id == voiceId() } ?: all.firstOrNull()
    }

    // while the bundled pack is still being copied, the engine already counts as available: speech jobs queue behind the copy
    override fun isAvailable() = !broken && !released && if (installed) pack() != null else bundled

    private fun installBundledPacks() {
        val am = context.assets
        for (name in am.list("teacher/voices").orEmpty()) {
            val src = "teacher/voices/$name"
            if (am.list(src).isNullOrEmpty()) continue            // a plain file such as the README
            val dst = File(models.voicesDir, name)
            if (runCatching { File(dst, ".complete").readText() }.getOrNull() == build && File(dst, "espeak-ng-data/phontab").isFile) continue
            if (am.list(src).orEmpty().none { it == "model.onnx" }) continue
            dst.deleteRecursively(); dst.mkdirs()
            copyAssetDir(src, dst)
            File(dst, ".complete").writeText(build)
        }
    }

    private fun copyAssetDir(src: String, dst: File) {
        val am = context.assets
        val kids = am.list(src).orEmpty()
        if (kids.isEmpty()) {
            am.open(src).use { i -> dst.outputStream().use { o -> i.copyTo(o) } }
        } else {
            dst.mkdirs()
            kids.forEach { copyAssetDir("$src/$it", File(dst, it)) }
        }
    }

    private fun engine(p: VoicePack): OfflineTts {
        tts?.let { if (loadedPack == p.id) return it }
        tts?.release(); tts = null
        val data = File(p.dir, "espeak-ng-data")
        require(File(data, "phontab").isFile && File(data, "phondata").isFile) { "espeak-ng-data ناقص است (phontab/phondata)" }
        stage("load")
        val vits = OfflineTtsVitsModelConfig(
            model = File(p.dir, "model.onnx").path,
            tokens = File(p.dir, "tokens.txt").path,
            dataDir = File(p.dir, "espeak-ng-data").path,
        )
        val cfg = OfflineTtsConfig(model = OfflineTtsModelConfig(vits = vits, numThreads = Runtime.getRuntime().availableProcessors().coerceIn(3, 4), debug = false, provider = "cpu"))
        return OfflineTts(assetManager = null, config = cfg).also { tts = it; loadedPack = p.id; stage("ok-loaded") }
    }

    /** Persian text in the form espeak-ng expects: standard letters, no joiners/diacritics. */
    private fun cleanForPhonemes(t: String): String = t
        // Keep Persian short-vowel marks: they carry pronunciation information for the phoneme frontend.
        // Keep ZWNJ as well; turning it into a space can split Persian compound words unnaturally.
        .replace("\u200d", "").replace('ي', 'ی').replace('ك', 'ک').replace('ۀ', 'ه')
        .replace(Regex("\\s+"), " ").trim()

    /** The app may read its own log: the native library writes the reason for an empty result there. */
    private fun nativeLog(): String = runCatching {
        val proc = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-t", "600", "-v", "brief"))
        val lines = proc.inputStream.bufferedReader().readLines()
        val hit = lines.filter { l -> listOf("sherpa", "espeak", "piper", "phonem", "token", "onnx").any { l.contains(it, ignoreCase = true) } }
        hit.takeLast(8).joinToString(" | ") { it.take(160) }.ifBlank { "(چیزی ثبت نشده)" }
    }.getOrElse { "(خواندن لاگ ممکن نشد: $it)" }

    private fun last(s: String) { runCatching { File(models.root, "neural_last.txt").writeText(s) } }

    override fun speak(text: String, tone: Tone, rate: Float, volume: Float, done: (Boolean) -> Unit) {
        val p = pack()
        if (!isAvailable() || p == null) { done(false); return }
        val my = gen.incrementAndGet()
        val stopped = { gen.get() != my }
        worker.execute {
            var out: AudioTrack? = null
            try {
                val t = engine(p)
                val chunks = SpeechNormalizer.chunks(text)
                if (chunks.isEmpty()) { done(true); return@execute }
                val sr = t.sampleRate()
                val buf = maxOf(AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), sr * 2 * 4)
                out = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(buf).setTransferMode(AudioTrack.MODE_STREAM).build()
                out.setVolume(volume.coerceIn(0f, 1f))
                track = out
                out.play()
                var frames = 0L
                var maxPeak = 0f
                val question = text.trimEnd().endsWith("؟")
                chunks.forEachIndexed { n, c ->
                    if (stopped()) return@execute
                    val (r, _) = SpeechNormalizer.prosody(tone, rate, n, question && n == chunks.size - 1)
                    stage("generate: ${c.text.take(60)}")
                    val clean = cleanForPhonemes(c.text)
                    val audio = t.generate(text = clean, sid = 0, speed = r.coerceIn(0.6f, 1.6f))
                    val s = audio.samples
                    stage("ok-generated")
                    if (s.isEmpty()) {
                        // Find out WHY: try other texts and check the pronunciation data, then report everything.
                        val probes = listOf("سلام", "hello", "salam", clean.replace(" ", ""))
                        val res = probes.joinToString("، ") { q ->
                            stage("generate-probe: $q")
                            val n = runCatching { t.generate(text = q, sid = 0, speed = 1.0f).samples.size }.getOrElse { -1 }
                            stage("ok-probe"); "«$q»=$n"
                        }
                        val data = File(p.dir, "espeak-ng-data")
                        val files = data.walkTopDown().count { it.isFile }
                        val have = listOf("phontab", "phondata", "phonindex", "intonations", "fa_dict", "en_dict").joinToString(" ") { "$it=" + File(data, it).isFile }
                        throw IllegalStateException("تولید صدا خروجی خالی داد. آزمون‌ها: $res. espeak: $files فایل ($have). لاگ بومی: ${nativeLog()}")
                    }
                    maxPeak = maxOf(maxPeak, s.maxOf { kotlin.math.abs(it) })
                    if (stopped()) return@execute
                    val pcm = ShortArray(s.size) { (s[it].coerceIn(-1f, 1f) * 32767f).toInt().toShort() }
                    writeAll(out, pcm, stopped); frames += pcm.size
                    if (n < chunks.size - 1) {
                        val gap = ShortArray((sr * c.pauseMs / 1000).toInt())
                        writeAll(out, gap, stopped); frames += gap.size
                    }
                }
                last("آخرین پخش: ${chunks.size} جمله، نرخ $sr، مدت ${"%.1f".format(frames.toFloat() / sr)} ثانیه، بلندترین دامنه ${"%.2f".format(maxPeak)}، بلندی ${"%.1f".format(volume)}")
                // wait until the tail has really been played (bounded, never hangs)
                val limit = System.currentTimeMillis() + frames * 1000 / sr + 2500
                while (!stopped() && out.playbackHeadPosition < frames && System.currentTimeMillis() < limit) Thread.sleep(25)
                if (!stopped()) done(true)
            } catch (e: Throwable) {
                broken = true
                report("خطای صدای عصبی: $e")
                stage("ok-error")
                if (!stopped()) done(false)
            } finally {
                runCatching { out?.stop() }; runCatching { out?.release() }
                if (track === out) track = null
            }
        }
    }

    private fun writeAll(t: AudioTrack, data: ShortArray, stopped: () -> Boolean) {
        var off = 0
        while (off < data.size && !stopped()) {
            val n = t.write(data, off, minOf(data.size - off, 8192), AudioTrack.WRITE_BLOCKING)
            if (n < 0) throw IllegalStateException("نوشتن در AudioTrack ناموفق بود (کد $n)")
            if (n == 0) break
            off += n
        }
    }

    override fun stop() { gen.incrementAndGet(); runCatching { track?.pause(); track?.flush() } }

    override fun release() {
        if (released) return
        released = true
        gen.incrementAndGet()
        runCatching { worker.execute { runCatching { tts?.release() }; tts = null } }
        worker.shutdown()
    }
}
