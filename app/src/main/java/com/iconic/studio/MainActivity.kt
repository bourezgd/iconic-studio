package com.iconic.studio

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Cyan = Color(0xFF00E1F2)
private val Purple = Color(0xFFA644FF)
private val Violet = Color(0xFF9452FE)
private val Bg = Color(0xFF0E0B1A)
private val CardBg = Color(0xFF1A1630)

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleShare(intent)
        // notifications (Android 13+) for background progress / "done"
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
        // "back" sends the app to background instead of closing it, so running work is not lost
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { moveTaskToBack(true) }
        })
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Violet, secondary = Cyan, background = Bg, surface = CardBg)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Box(Modifier.fillMaxSize().background(Bg).safeDrawingPadding()) { MainScreen(vm) }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    @Suppress("DEPRECATION")
    private fun handleShare(i: Intent?) {
        if (i?.action != Intent.ACTION_SEND) return
        val uri: Uri? = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else i.getParcelableExtra(Intent.EXTRA_STREAM)
        vm.onVideoPicked(uri)
    }
}

@Composable
fun MainScreen(vm: MainViewModel) {
    var screen by remember { mutableStateOf("main") }
    var opened by remember { mutableStateOf<Project?>(null) }
    when (screen) {
        "projects" -> ProjectsScreen(vm, onBack = { screen = "main" }, onOpen = {
            // editable projects open in the full editor; old/cleaned ones in the re-publish view
            if (vm.openProject(it)) screen = "main" else { opened = it; screen = "detail" }
        })
        "detail" -> opened?.let { ProjectDetail(vm, it, onBack = { screen = "projects" }) } ?: run { screen = "projects" }
        else -> EditorScreen(vm, onProjects = { screen = "projects" })
    }
}

@Composable
fun EditorScreen(vm: MainViewModel, onProjects: () -> Unit) {
    val ctx = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { vm.onVideoPicked(it) }
    var showSettings by remember { mutableStateOf(vm.apiKeys.isEmpty()) }

    LaunchedEffect(vm.toast) {
        vm.toast?.let { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show(); vm.toast = null }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // header
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("iconic Studio", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text("كادر • تحليل Gemini • صورة مصغرة • كابشن", color = Color(0xFFB9B3D6), fontSize = 13.sp)
            }
            TextButton(onClick = onProjects) { Text("المشاريع (${vm.projects.size})") }
            TextButton(onClick = { showSettings = !showSettings }) { Text(if (showSettings) "إخفاء" else "الإعدادات") }
        }
        Box(Modifier.fillMaxWidth().height(3.dp).background(Brush.horizontalGradient(listOf(Cyan, Purple))))

        if (showSettings) SettingsCard(vm)

        // 1. video
        Section("1. الفيديو") {
            Button(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (vm.videoUri == null) "اختيار فيديو" else "تغيير الفيديو") }
            if (vm.videoUri != null) {
                Text("${vm.videoName} — ${fmt(vm.durationMs)}", color = Color(0xFFCFC9EA), fontSize = 13.sp)
                TrimPlayer(vm)
                OutlinedTextField(
                    value = vm.hint, onValueChange = { vm.hint = it },
                    label = { Text("معلومة تساعد Gemini (اختياري): اسم الضيف، المناسبة…") },
                    trailingIcon = if (vm.hint.isNotEmpty()) {
                        { TextButton(onClick = { vm.hint = "" }) { Text("✕ مسح", color = Color(0xFFFF6B7A)) } }
                    } else null,
                    modifier = Modifier.fillMaxWidth()
                )
                // frame on the video
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FrameMode.entries.forEach { m ->
                        OptionCard(m.title, m.sub, vm.frameMode == m, Modifier.weight(1f)) { vm.chooseFrameMode(m) }
                    }
                }
                // what to run
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RunMode.entries.forEach { m ->
                        OptionCard(m.title, m.sub, vm.runMode == m, Modifier.weight(1f)) { vm.chooseRunMode(m) }
                    }
                }
                val running = vm.aiStep.status == StepStatus.RUNNING || vm.videoStep.status == StepStatus.RUNNING
                Button(
                    onClick = { vm.startAll() }, enabled = !running, modifier = Modifier.fillMaxWidth().height(60.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Purple)
                ) { Text("ابدأ: ${vm.runMode.title}", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            }
        }

        // 2. progress
        if (vm.videoUri != null) Section("2. المعالجة") {
            StepRow("استخراج الصوت", vm.audioStep, null)
            StepRow("تحليل Gemini", vm.aiStep) { vm.startAnalysis() }
            StepRow("الفيديو مع الكادر", vm.videoStep) { vm.startVideo() }
            vm.savedVideo?.let { uri ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { share(ctx, uri, "video/mp4") }, colors = ButtonDefaults.buttonColors(containerColor = Purple)) { Text("نشر / مشاركة") }
                    OutlinedButton(onClick = {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    }) { Text("تشغيل") }
                }
            }
        }

        // 3. thumbnail
        if (vm.videoUri != null) Section("3. الصورة المصغرة") { ThumbnailEditor(vm) }

        // 4. captions
        vm.analysis?.let { a ->
            Section("4. الكابشن") {
                if (a.speaker.isNotBlank()) Text("المتحدث: ${a.speaker}", color = Cyan, fontSize = 13.sp)
                if (a.summary.isNotBlank()) Text(a.summary, color = Color(0xFFCFC9EA), fontSize = 13.sp)
                Text("اضغط على كابشن لاختياره للنشر", color = Color(0xFF8F88B5), fontSize = 12.sp)
                a.captions.forEachIndexed { i, c -> CaptionCard(i + 1, c, vm.selectedCaption == i) { vm.chooseCaption(i) } }
            }
            if (a.transcript.isNotBlank()) Section("التفريغ") {
                Text(a.transcript, color = Color(0xFFCFC9EA), fontSize = 13.sp)
                TextButton(onClick = { copy(ctx, a.transcript) }) { Text("نسخ التفريغ") }
            }
        }
        // 5. final package
        if (vm.savedVideo != null) FinalShareCard(vm)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun FinalShareCard(vm: MainViewModel) {
    val ctx = LocalContext.current
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF241A45)),
        border = BorderStroke(2.dp, Brush.horizontalGradient(listOf(Cyan, Purple))),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("5. إرسال الحزمة النهائية", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(if (vm.noFrame) "✓ الفيديو (بدون كادر)" else "✓ الفيديو بالكادر", color = Cyan, fontSize = 13.sp)
            Text(
                if (vm.savedThumb != null) "✓ الصورة المصغرة" else "✓ الصورة المصغرة (ستُحفظ تلقائياً)",
                color = Cyan, fontSize = 13.sp
            )
            Text("✓ النص:", color = Cyan, fontSize = 13.sp)
            Text(vm.finalText.ifBlank { "—" }, color = Color(0xFFCFC9EA), fontSize = 13.sp, lineHeight = 19.sp)
            Button(
                onClick = { vm.prepareFinalPackage { v, t, txt -> shareAll(ctx, v, t, txt, null) } },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Purple)
            ) { Text("مشاركة الكل (فيديو + صورة + نص)", fontSize = 15.sp, fontWeight = FontWeight.Bold) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { vm.prepareFinalPackage { v, t, txt -> shareAll(ctx, v, t, txt, "com.whatsapp") } },
                    modifier = Modifier.weight(1f)
                ) { Text("واتساب") }
                OutlinedButton(
                    onClick = { vm.prepareFinalPackage { v, t, txt -> shareAll(ctx, v, t, txt, "org.telegram.messenger") } },
                    modifier = Modifier.weight(1f)
                ) { Text("تيليجرام") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.savedVideo?.let { shareFiles(ctx, listOf(it), vm.finalText, null) } }, modifier = Modifier.weight(1f)) {
                    Text("الفيديو فقط")
                }
                OutlinedButton(onClick = {
                    vm.prepareFinalPackage { _, t, txt -> shareFiles(ctx, listOf(t), txt, null) }
                }, modifier = Modifier.weight(1f)) { Text("الصورة فقط") }
            }
            Text("النص يُنسخ أيضاً تلقائياً، فإن لم يظهر مع الملفات الصقه مباشرة.", color = Color(0xFF8F88B5), fontSize = 12.sp)
        }
    }
}

/** One message: video + thumbnail as files, caption as text (also copied to the clipboard). */
private fun shareAll(ctx: Context, video: Uri, thumb: Uri, text: String, pkg: String?) =
    shareFiles(ctx, listOf(video, thumb), text, pkg)

internal fun copyText(ctx: Context, text: String) = copy(ctx, text)

internal fun shareFiles(ctx: Context, files: List<Uri>, text: String, pkg: String?) {
    if (files.isEmpty()) return
    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
        .setPrimaryClip(ClipData.newPlainText("iconic", text))
    val i = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = "*/*"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(files))
        putExtra(Intent.EXTRA_TEXT, text)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (pkg != null) setPackage(pkg)
    }
    try {
        ctx.startActivity(if (pkg == null) Intent.createChooser(i, "إرسال الحزمة") else i)
    } catch (e: android.content.ActivityNotFoundException) {
        // app not installed (e.g. WhatsApp Business / Telegram X): fall back to the chooser
        i.setPackage(null)
        ctx.startActivity(Intent.createChooser(i, "إرسال الحزمة"))
    }
}

@Composable
private fun SettingsCard(vm: MainViewModel) {
    Section("الإعدادات") {
        Text("مفاتيح Gemini API (${vm.apiKeys.size})", color = Color.White)
        vm.apiKeys.forEachIndexed { i, k ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFF231E3D)).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${i + 1}.", color = Cyan, modifier = Modifier.width(24.dp))
                Text(maskKey(k), color = Color(0xFFCFC9EA), fontSize = 13.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.apiKeys.removeAt(i); vm.saveSettings() }) { Text("حذف", color = Color(0xFFFF6B7A)) }
            }
        }
        var newKey by remember { mutableStateOf("") }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = newKey, onValueChange = { newKey = it },
                label = { Text(if (vm.apiKeys.isEmpty()) "مفتاح Gemini API" else "مفتاح إضافي") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.weight(1f)
            )
            Button(onClick = {
                newKey.split(Regex("[\\s,]+")).map { it.trim() }.filter { it.isNotEmpty() && it !in vm.apiKeys }
                    .forEach { vm.apiKeys.add(it) }
                newKey = ""; vm.saveSettings()
            }, enabled = newKey.isNotBlank()) { Text("إضافة") }
        }
        Text(
            "عند انتهاء صلاحية مفتاح أو نفاد حصته يُستعمل المفتاح التالي تلقائياً. احصل على مفاتيح مجانية من aistudio.google.com",
            color = Color(0xFF8F88B5), fontSize = 12.sp
        )
        OutlinedTextField(
            value = vm.model, onValueChange = { vm.model = it; vm.saveSettings() },
            label = { Text("نموذج Gemini") }, singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        Text("لغة نص الصورة المصغرة", color = Color.White)
        LangChips(vm.thumbLang) { vm.thumbLang = it; vm.saveSettings() }
        Text("لغة الكابشن", color = Color.White)
        LangChips(vm.captionLang) { vm.captionLang = it; vm.saveSettings() }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF3A3360)))
        CleanupCard(vm)
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun CleanupCard(vm: MainViewModel) {
    val ctx = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    val systemDelete = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        vm.refreshClean()
    }
    LaunchedEffect(vm.cleanRange) { vm.refreshClean() }

    Text("تنظيف ذاكرة الهاتف", color = Color.White, fontWeight = FontWeight.Bold)
    Text("حذف الفيديوهات والصور المصغرة التي أنجزها التطبيق (Movies/iconic و Pictures/iconic)", color = Color(0xFF8F88B5), fontSize = 12.sp)
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Cleanup.Range.entries.forEach { r ->
            FilterChip(selected = vm.cleanRange == r, onClick = { vm.cleanRange = r }, label = { Text(r.label, fontSize = 12.sp) })
        }
    }
    val f = vm.cleanFound
    Text(
        when {
            f == null -> "جارٍ الحساب…"
            f.uris.isEmpty() && f.projects.isEmpty() -> "لا توجد ملفات في هذه الفترة"
            else -> "${f.videos} فيديو و ${f.images} صورة و ${f.projects.size} فيديو مصدر للمشاريع — ${Cleanup.sizeText(f.bytes + f.sourceBytes)}"
        },
        color = Cyan, fontSize = 13.sp
    )
    Button(
        onClick = { confirm = true }, enabled = f != null && (f.uris.isNotEmpty() || f.projects.isNotEmpty()), modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB3263A))
    ) { Text("حذف") }

    if (confirm && f != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("تأكيد الحذف") },
            text = { Text("سيتم حذف ${f.videos} فيديو و ${f.images} صورة و ${f.projects.size} فيديو مصدر (${vm.cleanRange.label}) نهائياً من الهاتف. تبقى المشاريع في القائمة لإعادة النشر بكابشناتها، لكن ما حُذف مصدره لا يمكن إعادة تعديله. هل تريد المتابعة؟") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    vm.runClean { rest ->
                        if (Build.VERSION.SDK_INT >= 30) {
                            val pi = android.provider.MediaStore.createDeleteRequest(ctx.contentResolver, rest)
                            systemDelete.launch(androidx.activity.result.IntentSenderRequest.Builder(pi.intentSender).build())
                        }
                    }
                }) { Text("حذف", color = Color(0xFFFF6B7A)) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("إلغاء") } }
        )
    }
}

/** Selectable tile (frame mode / run mode). */
@Composable
private fun OptionCard(title: String, sub: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.height(64.dp).clip(RoundedCornerShape(12.dp))
            .background(if (selected) Color(0xFF9B4DFF) else Color(0xFF15122A))
            .border(1.dp, if (selected) Color(0xFF9B4DFF) else Color(0xFF3A3360), RoundedCornerShape(12.dp))
            .clickable { onClick() }.padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Text(sub, color = if (selected) Color(0xFFEDE3FF) else Color(0xFF9C95C2), fontSize = 10.sp, maxLines = 1,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
private fun LangChips(selected: Int, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Prompts.LANGS.forEachIndexed { i, l ->
            FilterChip(selected = selected == i, onClick = { onSelect(i) }, label = { Text(l, fontSize = 12.sp) })
        }
    }
}

@Composable
private fun ThumbnailEditor(vm: MainViewModel) {
    val ctx = LocalContext.current
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { vm.onImagePicked(it) }

    // background source: video frame or custom image
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        SourceButton("لقطة من الفيديو", R.drawable.ic_film, vm.thumbSource == ThumbSource.FRAME) { vm.setSource(ThumbSource.FRAME) }
        SourceButton("صورة مخصصة", R.drawable.ic_image, vm.thumbSource == ThumbSource.IMAGE) {
            if (vm.hasCustomImage) vm.setSource(ThumbSource.IMAGE)
            else imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        if (vm.thumbSource == ThumbSource.IMAGE) TextButton(onClick = {
            imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }) { Text("تغيير الصورة", fontSize = 13.sp) }
    }

    // live preview: pinch to zoom, drag to move the background (frame, logo, footer and text stay fixed)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        var boxW by remember { mutableStateOf(1) }
        Box(
            Modifier.height(480.dp).aspectRatio(9f / 16f).clip(RoundedCornerShape(14.dp))
                .border(BorderStroke(3.dp, Brush.horizontalGradient(listOf(Cyan, Purple))), RoundedCornerShape(14.dp))
                .background(Color.Black)
                .onSizeChanged { boxW = maxOf(1, it.width) }
                .pointerInput(Unit) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        val k = ThumbnailComposer.W / boxW.toFloat()
                        vm.onTransform(centroid.x * k, centroid.y * k, pan.x * k, pan.y * k, zoom)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val img = vm.thumbPreview
            if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            else CircularProgressIndicator(Modifier.size(28.dp))
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("اسحب لتحريك الصورة • إصبعان للتكبير والتصغير", color = Color(0xFF8F88B5), fontSize = 12.sp, modifier = Modifier.weight(1f))
        if (vm.transformed) TextButton(onClick = { vm.resetTransform() }) { Text("إعادة الضبط") }
    }

    // frame picker (only for the video-frame source)
    if (vm.thumbSource == ThumbSource.FRAME) {
        Text("اختيار اللقطة: ${fmt(vm.frameMs.toLong())}", color = Color.White, fontSize = 14.sp)
        // slider is LTR so dragging right = later in the video
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { vm.nudgeFrame(-200) }) { Text("‹") }
                Slider(
                    colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = Purple, activeTrackColor = Purple),
                    value = vm.frameMs, onValueChange = { vm.frameMs = it },
                    onValueChangeFinished = { vm.loadFrame() },
                    valueRange = vm.trimStartMs.toFloat()..maxOf(vm.trimStartMs + 1f, vm.trimEndMs.toFloat()), modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { vm.nudgeFrame(200) }) { Text("›") }
            }
        }
    }
    OutlinedTextField(
        value = vm.line1, onValueChange = { vm.setLines(it, vm.line2) },
        label = { Text("السطر 1 (المربع البنفسجي)") }, singleLine = true, modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        value = vm.line2, onValueChange = { vm.setLines(vm.line1, it) },
        label = { Text("السطر 2 (المربع الأبيض)") }, singleLine = true, modifier = Modifier.fillMaxWidth()
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { vm.saveThumbnail() }, modifier = Modifier.weight(1f)) {
            Text(if (vm.savedThumb == null) "حفظ الصورة المصغرة" else "✓ محفوظة")
        }
        vm.savedThumb?.let { u -> OutlinedButton(onClick = { share(ctx, u, "image/jpeg") }, Modifier.weight(1f)) { Text("مشاركة") } }
    }

    // Gemini suggestions
    val thumbs = vm.analysis?.thumbnails.orEmpty()
    if (thumbs.isEmpty()) {
        Text(
            if (vm.aiStep.status == StepStatus.RUNNING) "Gemini يقترح العناوين…" else "اكتب النص يدوياً أو انتظر اقتراحات Gemini",
            color = Color(0xFF8F88B5), fontSize = 12.sp
        )
    } else {
        Text("اقتراحات Gemini — اضغط لاختيار:", color = Color.White, fontSize = 14.sp)
        thumbs.forEachIndexed { i, t ->
            val sel = vm.selectedThumb == i
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .border(if (sel) BorderStroke(2.dp, Cyan) else BorderStroke(1.dp, Color(0xFF3A3360)), RoundedCornerShape(8.dp))
                    .clickable { vm.chooseThumb(i) }.padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${i + 1}", color = Color(0xFF8F88B5))
                Text(
                    t.line1, color = Color.White, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp))
                        .background(Brush.horizontalGradient(listOf(Color(0xFF7F97F8), Color(0xFF9452FE))))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
                Text(
                    t.line2, color = Color(0xFF6D1DF0), fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color.White)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun CaptionCard(n: Int, text: String, selected: Boolean, onSelect: () -> Unit) {
    val ctx = LocalContext.current
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF231E3D)),
        border = if (selected) BorderStroke(2.dp, Cyan) else null,
        modifier = Modifier.fillMaxWidth().clickable { onSelect() }
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(if (selected) "كابشن $n ✓ مختار للنشر" else "كابشن $n", color = Cyan, fontSize = 12.sp)
            Text(text, color = Color.White, fontSize = 15.sp, lineHeight = 22.sp)
            Row {
                TextButton(onClick = { copy(ctx, text) }) { Text("نسخ") }
                TextButton(onClick = {
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
                }) { Text("مشاركة") }
            }
        }
    }
}

@Composable
private fun StepRow(title: String, s: StepUi, onRetry: (() -> Unit)?) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val icon = when (s.status) {
                StepStatus.IDLE -> "○"; StepStatus.RUNNING -> "◐"; StepStatus.DONE -> "✓"; StepStatus.ERROR -> "✕"
            }
            val col = when (s.status) {
                StepStatus.DONE -> Cyan; StepStatus.ERROR -> Color(0xFFFF6B7A); StepStatus.RUNNING -> Purple; else -> Color(0xFF6E6894)
            }
            Text(icon, color = col, fontSize = 18.sp, modifier = Modifier.width(26.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontSize = 14.sp)
                if (s.message.isNotBlank()) Text(s.message, color = col, fontSize = 12.sp)
            }
            if (onRetry != null && (s.status == StepStatus.ERROR || s.status == StepStatus.DONE)) TextButton(onClick = onRetry) { Text("إعادة") }
            if (onRetry != null && s.status == StepStatus.IDLE && s.message.isNotBlank()) TextButton(onClick = onRetry) { Text("تصدير") }
        }
        if (s.status == StepStatus.RUNNING) {
            if (s.progress >= 0f) LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
            else LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = CardBg), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            content()
        }
    }
}

@Composable
private fun SourceButton(label: String, icon: Int, selected: Boolean, onClick: () -> Unit) {
    val content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        androidx.compose.material3.Icon(
            androidx.compose.ui.res.painterResource(icon), null,
            tint = Color.White, modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 14.sp, color = Color.White)
    }
    if (selected) Button(
        onClick = onClick, shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF9B4DFF)), content = content
    ) else OutlinedButton(
        onClick = onClick, shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Color(0xFF3A3360)), content = content
    )
}

private fun maskKey(k: String): String =
    if (k.length <= 10) "••••" else k.take(6) + "••••••" + k.takeLast(4)

internal fun fmt(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d.%d".format(s / 60, s % 60, (ms % 1000) / 100)
}

private fun copy(ctx: Context, text: String) {
    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("iconic", text))
    Toast.makeText(ctx, "تم النسخ", Toast.LENGTH_SHORT).show()
}

private fun share(ctx: Context, uri: Uri, mime: String) {
    val i = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(i, null))
}
