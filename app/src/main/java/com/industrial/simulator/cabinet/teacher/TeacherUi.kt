package com.industrial.simulator.cabinet.teacher

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Divider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.industrial.simulator.cabinet.Cabinet
import com.industrial.simulator.cabinet.P
import kotlin.math.PI
import kotlin.math.sin

/*
 * Compose UI of the teacher. Everything here only READS controller state and sends requests
 * (speak, stop, help). Nothing in this file can change the cabinet.
 */

private fun avatarColor(s: AvatarState): Color = when (s) {
    AvatarState.LISTENING -> Color(0xFF1E88E5)
    AvatarState.ANALYZING -> Color(0xFF8E24AA)
    AvatarState.EXPLAINING -> Color(0xFF00897B)
    AvatarState.WARNING -> Color(0xFFE53935)
    AvatarState.ENCOURAGING -> Color(0xFFFB8C00)
    AvatarState.MUTED -> Color(0xFF78909C)
}

/** A simple drawn teacher: face, hard hat, glasses; the mouth moves while speaking and the ring shows the state. */
@Composable
fun TeacherAvatar(state: AvatarState, speaking: Boolean, size: androidx.compose.ui.unit.Dp = 56.dp) {
    val t = rememberInfiniteTransition(label = "avatar")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Reverse), label = "mouth")
    val ring by t.animateFloat(0.85f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "ring")
    val c = avatarColor(state)
    Canvas(Modifier.size(size)) {
        val r = this.size.minDimension / 2f
        val ctr = Offset(this.size.width / 2f, this.size.height / 2f)
        val pulse = if (state == AvatarState.MUTED) 1f else ring
        drawCircle(c.copy(alpha = 0.25f), r * pulse, ctr)
        drawCircle(c, r * 0.86f, ctr, style = Stroke(r * 0.09f))
        // face
        drawCircle(Color(0xFFFFCC9C), r * 0.68f, ctr)
        // hard hat
        drawArc(Color(0xFFFFC107), 180f, 180f, true, Offset(ctr.x - r * 0.74f, ctr.y - r * 0.80f), Size(r * 1.48f, r * 1.2f))
        drawRect(Color(0xFFFFA000), Offset(ctr.x - r * 0.82f, ctr.y - r * 0.22f), Size(r * 1.64f, r * 0.12f))
        // eyes (closed look when muted)
        val ey = ctr.y + r * 0.02f
        if (state == AvatarState.MUTED) {
            drawLine(Color(0xFF37474F), Offset(ctr.x - r * 0.40f, ey), Offset(ctr.x - r * 0.16f, ey), r * 0.06f, StrokeCap.Round)
            drawLine(Color(0xFF37474F), Offset(ctr.x + r * 0.16f, ey), Offset(ctr.x + r * 0.40f, ey), r * 0.06f, StrokeCap.Round)
        } else {
            drawCircle(Color(0xFF37474F), r * 0.07f, Offset(ctr.x - r * 0.28f, ey))
            drawCircle(Color(0xFF37474F), r * 0.07f, Offset(ctr.x + r * 0.28f, ey))
            drawCircle(Color(0xFF37474F), r * 0.17f, Offset(ctr.x - r * 0.28f, ey), style = Stroke(r * 0.04f))
            drawCircle(Color(0xFF37474F), r * 0.17f, Offset(ctr.x + r * 0.28f, ey), style = Stroke(r * 0.04f))
        }
        // mouth
        val my = ctr.y + r * 0.36f
        when {
            speaking -> drawOval(Color(0xFF8D1D1D), Offset(ctr.x - r * 0.15f, my - r * 0.05f), Size(r * 0.30f, r * (0.06f + 0.16f * phase)))
            state == AvatarState.WARNING -> drawLine(Color(0xFF8D1D1D), Offset(ctr.x - r * 0.17f, my), Offset(ctr.x + r * 0.17f, my), r * 0.06f, StrokeCap.Round)
            else -> drawArc(Color(0xFF8D1D1D), 20f, 140f, false, Offset(ctr.x - r * 0.18f, my - r * 0.14f), Size(r * 0.36f, r * 0.28f), style = Stroke(r * 0.05f, cap = StrokeCap.Round))
        }
    }
}

private val QUICK = listOf(
    "راهنمایی کن" to HelpKind.GUIDE,
    "علت خطا چیست؟" to HelpKind.CAUSE,
    "این قطعه چه وظیفه‌ای دارد؟" to HelpKind.PART_FUNCTION,
    "مدار را بررسی کن" to HelpKind.CHECK,
    "یک مثال بزن" to HelpKind.EXAMPLE,
    "ساده‌تر توضیح بده" to HelpKind.SIMPLER,
    "توضیح تخصصی بده" to HelpKind.EXPERT,
    "یک سؤال از من بپرس" to HelpKind.QUESTION,
)

/**
 * The collapsible teacher panel. [selectedPart] is the part the learner currently selected (for
 * "what does this part do?"). [external] supplies the lesson's own troubleshooting hint, if any.
 */
@Composable
fun TeacherPanel(
    controller: TeacherController,
    selectedPart: Int?,
    external: ((Int) -> String?)?,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ui by controller.ui.collectAsState()
    val cfg by controller.settings.config.collectAsState()
    var open by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    val state = if (cfg.muted) AvatarState.MUTED else ui.avatar

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Surface(
            modifier = modifier.padding(8.dp).width(if (open) 270.dp else 64.dp),
            shape = RoundedCornerShape(18.dp),
            color = Color(0xF2FFFFFF),
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
        ) {
            if (!open) {
                Box(Modifier.clickable { open = true }.padding(4.dp), contentAlignment = Alignment.Center) {
                    TeacherAvatar(state, ui.speaking, 52.dp)
                }
            } else Column(Modifier.padding(8.dp).heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TeacherAvatar(state, ui.speaking, 40.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text("استاد مدارآزما", fontSize = 13.sp)
                        Text(if (cfg.muted) AvatarState.MUTED.fa else state.fa, fontSize = 11.sp, color = avatarColor(state))
                    }
                    IconButton({ controller.stopSpeaking() }, Modifier.size(36.dp)) { Icon(Icons.Filled.Stop, "توقف گفتار", tint = if (ui.speaking) Color(0xFFD32F2F) else Color.Gray) }
                    IconButton({ controller.request(HelpKind.REPEAT) }, Modifier.size(36.dp)) { Icon(Icons.Filled.Replay, "تکرار توضیح") }
                    IconButton({ open = false }, Modifier.size(36.dp)) { Icon(Icons.Filled.ExpandLess, "جمع کردن") }
                }
                if (ui.lastText.isNotBlank()) {
                    Text(
                        ui.lastText, fontSize = 12.sp, lineHeight = 18.sp, textAlign = TextAlign.Start,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFF1F5F9)).padding(8.dp),
                    )
                }
                ui.voiceNotice?.let { Text(it, fontSize = 10.sp, color = Color(0xFFB26A00), modifier = Modifier.padding(bottom = 2.dp)) }
                if (ui.awaitingAnswer) {
                    var typed by remember { mutableStateOf("") }
                    OutlinedTextField(
                        typed, { typed = it }, Modifier.fillMaxWidth(),
                        label = { Text("پاسخ تو (تایپ کن)", fontSize = 11.sp) },
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp), maxLines = 3,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button({ if (typed.isNotBlank()) { controller.answer(typed); typed = "" } }, Modifier.weight(1f), enabled = typed.isNotBlank()) { Text("ثبت پاسخ", fontSize = 12.sp) }
                        TextButton({ controller.request(HelpKind.GUIDE) }) { Text("جواب را بگو", fontSize = 12.sp) }
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ details = true }, Modifier.size(36.dp), enabled = ui.diagnoses.isNotEmpty()) { Icon(Icons.Filled.Info, "جزئیات خطا") }
                    IconButton({ controller.request(if (cfg.muted) HelpKind.UNMUTE else HelpKind.MUTE) }, Modifier.size(36.dp)) {
                        Icon(if (cfg.muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp, "سکوت")
                    }
                    IconButton(onSettings, Modifier.size(36.dp)) { Icon(Icons.Filled.Settings, "تنظیمات استاد") }
                    QUICK.forEach { (label, kind) ->
                        AssistChip(onClick = { controller.request(kind, selectedPart, external) }, label = { Text(label, fontSize = 11.sp) })
                    }
                }
            }
        }
    }

    if (details) DiagnosisDialog(ui.diagnoses.firstOrNull(), onSolution = { controller.request(HelpKind.SOLUTION, selectedPart, external) }) { details = false }
}

@Composable
private fun DiagnosisDialog(d: Diagnosis?, onSolution: () -> Unit, onClose: () -> Unit) {
    if (d == null) return
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        AlertDialog(
            onDismissRequest = onClose,
            title = { Text(d.title, fontSize = 16.sp) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("محل احتمالی: ${d.location}", fontSize = 13.sp)
                    d.partTitle?.let { Text("قطعه: $it" + (d.terminal?.let { t -> " ، ترمینال $t" } ?: ""), fontSize = 13.sp) }
                    Text("علت احتمالی: ${d.cause}", fontSize = 13.sp)
                    Text("میزان اطمینان: ${(d.confidence * 100).toInt()}٪", fontSize = 13.sp)
                    Divider()
                    Text("شواهد:", fontSize = 13.sp)
                    d.evidence.forEach { Text("• $it", fontSize = 12.sp) }
                    Divider()
                    Text("راهکار پیشنهادی (در صورت تمایل ببین): ${d.fix}", fontSize = 12.sp)
                    Text(d.lesson, fontSize = 12.sp, color = Color(0xFF455A64))
                }
            },
            confirmButton = { TextButton({ onSolution(); onClose() }) { Text("راه‌حل را بگو") } },
            dismissButton = { TextButton(onClose) { Text("بستن") } },
        )
    }
}

@Composable
fun TeacherSettingsDialog(runtime: TeacherRuntime, controller: TeacherController?, onClose: () -> Unit) {
    val cfg by runtime.settings.config.collectAsState()
    val ui = controller?.ui?.collectAsState()?.value
    var confirmClear by remember { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(0) }
    var importMsg by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val f = runtime.models.importModel(uri)
            importMsg = if (f != null) "مدل ${f.name} نصب شد" else "فایل نصب نشد (باید .gguf باشد)"
            refresh++
        }
    }

    fun upd(f: (TeacherConfig) -> TeacherConfig) = runtime.settings.update(f)

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        AlertDialog(
            onDismissRequest = onClose,
            title = { Text("استاد هوشمند") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    @Composable fun sw(label: String, v: Boolean, set: (Boolean) -> Unit) =
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(label, Modifier.weight(1f), fontSize = 14.sp); Switch(v, set)
                        }
                    sw("فعال‌سازی استاد", cfg.enabled) { b -> upd { it.copy(enabled = b) } }
                    sw("گفتار خودکار", cfg.autoSpeech) { b -> upd { it.copy(autoSpeech = b) } }
                    sw("حالت سکوت", cfg.muted) { b -> upd { it.copy(muted = b) } }
                    Text("سرعت صدا: ${"%.2f".format(cfg.rate)}", fontSize = 13.sp)
                    Slider(cfg.rate, { v -> upd { it.copy(rate = v) } }, valueRange = 0.5f..1.6f)
                    Text("بلندی صدا: ${(cfg.volume * 100).toInt()}٪", fontSize = 13.sp)
                    Slider(cfg.volume, { v -> upd { it.copy(volume = v) } }, valueRange = 0f..1f)
                    Text("سطح توضیحات", fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        DetailPref.values().forEach { d ->
                            FilterChip(cfg.detail == d, { upd { it.copy(detail = d) } }, { Text(d.fa, fontSize = 11.sp) })
                        }
                    }
                    Text("میزان مداخلهٔ استاد", fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Intervention.values().forEach { d ->
                            FilterChip(cfg.intervention == d, { upd { it.copy(intervention = d) } }, { Text(d.fa, fontSize = 11.sp) })
                        }
                    }
                    Text("حالت پردازش", fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        EngineMode.values().forEach { d ->
                            FilterChip(cfg.mode == d, { upd { it.copy(mode = d) } }, { Text(d.fa, fontSize = 11.sp) })
                        }
                    }
                    if (runtime.models.lowMemory) Text("حافظهٔ این گوشی کم است؛ حالت سبک پیشنهاد می‌شود.", fontSize = 11.sp, color = Color(0xFFB26A00))
                    ui?.let {
                        Text("حالت هوشمند: ${if (it.smartReady) "آماده" else "غیرفعال"} — ${it.smartNote}", fontSize = 11.sp, color = Color(0xFF455A64))
                        if (it.engineLabel.isNotBlank()) Text("موتور صدا: ${it.engineLabel}", fontSize = 11.sp, color = Color(0xFF455A64))
                        it.voiceNotice?.let { n -> Text(n, fontSize = 11.sp, color = Color(0xFFB26A00)) }
                    }
                    key(refresh) {
                        TextButton({ controller?.say("سلام. این یک آزمایش صدای استاد است. اگر صدایم را می‌شنوی، همه‌چیز درست است."); refresh++ }, enabled = controller != null) { Text("آزمایش صدای استاد") }
                        runtime.models.neuralLast()?.let { Text(it, fontSize = 11.sp, color = Color(0xFF455A64)) }
                        runtime.models.neuralReport()?.let { rep ->
                            Text(rep, fontSize = 11.sp, color = Color(0xFFD32F2F))
                            TextButton({ runtime.models.resetNeural(); refresh++ }) { Text("فعال‌سازی دوبارهٔ صدای عصبی") }
                        }
                    }
                    Divider()
                    Text("صدا", fontSize = 13.sp)
                    key(refresh) {
                        val voices = runtime.models.voices()
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            FilterChip(cfg.voiceId == "auto", { upd { it.copy(voiceId = "auto") } }, { Text("خودکار", fontSize = 11.sp) })
                            voices.forEach { v -> FilterChip(cfg.voiceId == v.id, { upd { it.copy(voiceId = v.id) } }, { Text(v.id, fontSize = 11.sp) }) }
                        }
                        if (voices.isEmpty()) Text(
                            "هیچ بستهٔ صدای عصبی نصب نیست؛ از صدای فارسی سیستم استفاده می‌شود. راهنمای نصب: assets/teacher/voices/README_fa.txt",
                            fontSize = 11.sp, color = Color(0xFF455A64),
                        )
                        Divider()
                        Text("مدل‌های زبانی آفلاین (.gguf)", fontSize = 13.sp)
                        val models = runtime.models.models()
                        if (models.isEmpty()) Text("مدلی نصب نیست. استاد در حالت سبک (قانون‌محور) کار می‌کند.", fontSize = 11.sp, color = Color(0xFF455A64))
                        models.forEach { f ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${f.name} (${f.length() / (1024 * 1024)} مگابایت)", Modifier.weight(1f), fontSize = 12.sp)
                                IconButton({ runtime.models.delete(f); refresh++ }) { Icon(Icons.Filled.Close, "حذف مدل") }
                            }
                        }
                        TextButton({ picker.launch(arrayOf("*/*")) }) { Text("نصب فایل مدل از حافظه") }
                        importMsg?.let { Text(it, fontSize = 11.sp) }
                    }
                    Divider()
                    TextButton({ confirmClear = true }) { Text("پاک‌سازی حافظهٔ آموزشی", color = Color(0xFFD32F2F)) }
                }
            },
            confirmButton = { TextButton(onClose) { Text("بستن") } },
        )
        if (confirmClear) AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("پاک‌سازی حافظه؟") },
            text = { Text("سابقهٔ آموزشی شما (خطاهای پرتکرار، سطح، دروس انجام‌شده) برای همیشه پاک می‌شود.") },
            confirmButton = { TextButton({ if (controller != null) controller.clearMemory() else runtime.memory.clear(); confirmClear = false }) { Text("پاک کن") } },
            dismissButton = { TextButton({ confirmClear = false }) { Text("انصراف") } },
        )
    }
}

/** Pulse value 0..1 for highlights; read it only inside the draw lambda so the whole screen does not recompose. */
@Composable
fun rememberHighlightPulse(active: Boolean): androidx.compose.runtime.State<Float> {
    if (!active) return remember { mutableStateOf(0f) }
    val t = rememberInfiniteTransition(label = "hl")
    return t.animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "pulse")
}

/**
 * Draws the teacher's highlights. Call it INSIDE the mm->canvas transform of the cabinet canvas
 * (units are mm * [u]). It only draws; it never touches the cabinet.
 */
fun DrawScope.drawTeacherHighlights(cab: Cabinet, paths: List<List<P>?>, list: List<ActiveHighlight>, pulse: Float, u: Int) {
    if (list.isEmpty()) return
    val gold = Color(0xFFFFC400)
    val ring = Color(0xFFFF6D00)
    val k = u.toFloat()
    val wob = 0.5f + 0.5f * sin(pulse * 2f * PI.toFloat())
    for (h in list) {
        when (val t = h.target) {
            is HighlightTarget.Part -> {
                val i = cab.item(t.id) ?: continue
                val pad = 6f * k
                drawRect(gold.copy(alpha = 0.15f + 0.2f * wob), Offset(i.x * k - pad, i.y * k - pad), Size(i.w * k + 2 * pad, i.h * k + 2 * pad))
                drawRect(ring, Offset(i.x * k - pad, i.y * k - pad), Size(i.w * k + 2 * pad, i.h * k + 2 * pad), style = Stroke(2.5f * k))
                if (h.arrow) arrowAt(Offset((i.x + i.w / 2f) * k, i.y * k - pad), k, wob, ring)
            }
            is HighlightTarget.Terminal -> {
                val p = cab.point(t.id, t.name) ?: continue
                val c = Offset(p.x * k, p.y * k)
                drawCircle(gold.copy(alpha = 0.35f), (7f + 5f * wob) * k, c)
                drawCircle(ring, (6f + 3f * wob) * k, c, style = Stroke(1.8f * k))
                if (h.arrow) arrowAt(Offset(c.x, c.y - 8f * k), k, wob, ring)
            }
            is HighlightTarget.Wire -> {
                val links = cab.allWires()
                val n = links.indexOfFirst {
                    (it.a == t.a && it.at == t.at && it.b == t.b && it.bt == t.bt) || (it.a == t.b && it.at == t.bt && it.b == t.a && it.bt == t.at)
                }
                val pts = (if (n >= 0) paths.getOrNull(n) else null)
                    ?: listOfNotNull(cab.point(t.a, t.at), cab.point(t.b, t.bt))
                if (pts.size < 2) continue
                val path = Path().apply {
                    moveTo(pts[0].x * k, pts[0].y * k)
                    for (j in 1 until pts.size) lineTo(pts[j].x * k, pts[j].y * k)
                }
                drawPath(path, gold.copy(alpha = 0.45f + 0.3f * wob), style = Stroke(6f * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(path, ring, style = Stroke(1.6f * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
                if (h.arrow) {
                    val m = pts[pts.size / 2]
                    arrowAt(Offset(m.x * k, m.y * k - 8f * k), k, wob, ring)
                }
            }
        }
    }
}

/** A small bouncing arrow whose tip points down at [tip]. */
private fun DrawScope.arrowAt(tip: Offset, k: Float, wob: Float, color: Color) {
    val dy = -4f * k * wob
    val a = Path().apply {
        moveTo(tip.x, tip.y + dy)
        lineTo(tip.x - 5f * k, tip.y + dy - 9f * k)
        lineTo(tip.x + 5f * k, tip.y + dy - 9f * k)
        close()
    }
    drawPath(a, color)
    drawLine(color, Offset(tip.x, tip.y + dy - 9f * k), Offset(tip.x, tip.y + dy - 18f * k), 2.5f * k, StrokeCap.Round)
}
