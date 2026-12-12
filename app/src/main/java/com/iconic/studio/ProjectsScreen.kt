package com.iconic.studio

import android.content.Intent
import android.graphics.ImageDecoder
import android.net.Uri
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val PCyan = Color(0xFF00E1F2)
private val PPurple = Color(0xFFA644FF)
private val PCard = Color(0xFF1A1630)

@Composable
private fun rememberThumb(uri: String?, w: Int): ImageBitmap? {
    val ctx = LocalContext.current
    val s by produceState<ImageBitmap?>(null, uri) {
        value = if (uri.isNullOrBlank()) null else withContext(Dispatchers.IO) {
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, Uri.parse(uri))) { d, info, _ ->
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val k = w.toFloat() / info.size.width
                    if (k < 1f) d.setTargetSize(w, (info.size.height * k).toInt())
                }.asImageBitmap()
            }.getOrNull()
        }
    }
    return s
}

@Composable
fun ProjectsScreen(vm: MainViewModel, onBack: () -> Unit, onOpen: (Project) -> Unit) {
    BackHandler { onBack() }
    LaunchedEffect(Unit) { vm.loadProjects() }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("المشاريع (${vm.projects.size})", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = onBack) { Text("رجوع") }
        }
        if (vm.projects.isEmpty()) {
            Text("لا توجد مشاريع بعد. كل فيديو تنجزه يُحفظ هنا تلقائياً.", color = Color(0xFF8F88B5))
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(vm.projects, key = { it.id }) { p ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = PCard),
                    modifier = Modifier.fillMaxWidth().clickable { onOpen(p) }
                ) {
                    Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val img = rememberThumb(p.thumbUri, 160)
                        Box(
                            Modifier.width(64.dp).aspectRatio(9f / 16f).clip(RoundedCornerShape(6.dp)).background(Color.Black),
                            contentAlignment = Alignment.Center
                        ) {
                            if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            else Text("—", color = Color(0xFF6E6894))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(p.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(DateFormat.format("yyyy/MM/dd  HH:mm", p.created).toString(), color = Color(0xFF8F88B5), fontSize = 12.sp)
                            val title = listOf(p.line1, p.line2).filter { it.isNotBlank() }.joinToString(" / ")
                            if (title.isNotBlank()) Text(title, color = PCyan, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                (if (p.editable) "✎ قابل للتعديل  " else "↻ إعادة نشر فقط  ") +
                                    (if (p.videoUri != null) "✓ فيديو  " else "✕ فيديو  ") +
                                    (if (p.thumbUri != null) "✓ صورة  " else "✕ صورة  ") +
                                    (if (p.captions.isNotEmpty()) "✓ كابشن" else "✕ كابشن"),
                                color = Color(0xFFCFC9EA), fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProjectDetail(vm: MainViewModel, p0: Project, onBack: () -> Unit) {
    val ctx = LocalContext.current
    BackHandler { onBack() }
    // the project is edited in place (caption choice), keep a local copy
    var p by remember(p0.id) { mutableStateOf(p0) }
    var sel by remember(p0.id) { mutableIntStateOf(p0.selectedCaption) }
    var confirmDelete by remember { mutableStateOf(false) }
    val videoOk by produceState(true, p.videoUri) { value = withContext(Dispatchers.IO) { ProjectStore.exists(ctx, p.videoUri) } }
    val thumbOk by produceState(true, p.thumbUri) { value = withContext(Dispatchers.IO) { ProjectStore.exists(ctx, p.thumbUri) } }

    fun files(): List<Uri> = listOfNotNull(
        p.videoUri?.takeIf { videoOk }?.let(Uri::parse),
        p.thumbUri?.takeIf { thumbOk }?.let(Uri::parse)
    )

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = onBack) { Text("رجوع") }
            }
            Text(DateFormat.format("yyyy/MM/dd  HH:mm", p.created).toString(), color = Color(0xFF8F88B5), fontSize = 12.sp)
            if (p.speaker.isNotBlank()) Text("المتحدث: ${p.speaker}", color = PCyan, fontSize = 13.sp)
        } }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val img = rememberThumb(p.thumbUri, 540)
                Box(
                    Modifier.width(150.dp).aspectRatio(9f / 16f).clip(RoundedCornerShape(8.dp)).background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    else Text(if (p.thumbUri == null) "لا صورة" else "الصورة محذوفة", color = Color(0xFF8F88B5), fontSize = 12.sp)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        when {
                            p.videoUri == null -> "✕ لم يُصدَّر فيديو"
                            !videoOk -> "✕ الفيديو محذوف من الهاتف"
                            p.noFrame || p.frameMode == "NONE" -> "✓ الفيديو (بدون كادر)"
                            else -> "✓ الفيديو بالكادر"
                        }, color = if (videoOk && p.videoUri != null) PCyan else Color(0xFFFF6B7A), fontSize = 13.sp
                    )
                    if (videoOk && p.videoUri != null) OutlinedButton(onClick = {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(p.videoUri), "video/mp4")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    }, modifier = Modifier.fillMaxWidth()) { Text("تشغيل الفيديو") }
                    if (p.trimEndMs > 0) Text("المقطع: ${fmt(p.trimStartMs)} ← ${fmt(p.trimEndMs)}", color = Color(0xFF8F88B5), fontSize = 12.sp)
                }
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF241A45)),
                border = BorderStroke(1.dp, PPurple), modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("إعادة النشر", color = Color.White, fontWeight = FontWeight.Bold)
                    Text(p.text.ifBlank { "—" }, color = Color(0xFFCFC9EA), fontSize = 13.sp)
                    val fs = files()
                    Button(
                        onClick = { shareFiles(ctx, fs, p.text, null) }, enabled = fs.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = PPurple)
                    ) { Text("مشاركة الكل (فيديو + صورة + نص)") }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { shareFiles(ctx, fs, p.text, "com.whatsapp") }, enabled = fs.isNotEmpty(), modifier = Modifier.weight(1f)) { Text("واتساب") }
                        OutlinedButton(onClick = { shareFiles(ctx, fs, p.text, "org.telegram.messenger") }, enabled = fs.isNotEmpty(), modifier = Modifier.weight(1f)) { Text("تيليجرام") }
                    }
                }
            }
        }
        if (p.captions.isNotEmpty()) {
            item { Text("الكابشن — اضغط لاختيار نص النشر", color = Color.White, fontWeight = FontWeight.Bold) }
            items(p.captions.size) { i ->
                val c = p.captions[i]
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF231E3D)),
                    border = if (sel == i) BorderStroke(2.dp, PCyan) else null,
                    modifier = Modifier.fillMaxWidth().clickable {
                        sel = i
                        p = p.copy(selectedCaption = i, updated = p.updated)
                        vm.updateProject(p)
                    }
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(if (sel == i) "كابشن ${i + 1} ✓" else "كابشن ${i + 1}", color = PCyan, fontSize = 12.sp)
                        Text(c, color = Color.White, fontSize = 14.sp)
                        TextButton(onClick = { copyText(ctx, c) }) { Text("نسخ") }
                    }
                }
            }
        }
        if (p.transcript.isNotBlank()) item { Column {
            Text("التفريغ", color = Color.White, fontWeight = FontWeight.Bold)
            Text(p.transcript, color = Color(0xFFCFC9EA), fontSize = 13.sp)
        } }
        item { Column {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { confirmDelete = true }) { Text("حذف المشروع من القائمة", color = Color(0xFFFF6B7A)) }
            Spacer(Modifier.height(24.dp))
        } }
    }

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("حذف المشروع") },
        text = { Text("يُحذف المشروع من القائمة فقط، ويبقى الفيديو والصورة في المعرض.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; vm.deleteProject(p.id); onBack() }) { Text("حذف", color = Color(0xFFFF6B7A)) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("إلغاء") } }
    )
}
