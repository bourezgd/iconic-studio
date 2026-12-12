package com.iconic.studio

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import android.graphics.ImageDecoder
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class StepStatus { IDLE, RUNNING, DONE, ERROR }

enum class ThumbSource { FRAME, IMAGE }

enum class FrameMode(val title: String, val sub: String) {
    FULL("إطار iconic الكامل", "الكادر + الشعار + ICONICTV.TV"),
    FRAME_ONLY("الكادر فقط", "الحواف دون الشعار"),
    NONE("بدون كادر", "يُصدَّر مقصوصاً فقط")
}

enum class RunMode(val title: String, val sub: String) {
    BOTH("القص + التحليل", "الفيديو والتحليل معاً"),
    ANALYSIS_ONLY("التحليل فقط", "دون تصدير الفيديو"),
    VIDEO_ONLY("القص بدون تحليل", "تصدير الفيديو فقط")
}

data class StepUi(val status: StepStatus = StepStatus.IDLE, val message: String = "", val progress: Float = -1f)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val ctx get() = getApplication<Application>()
    val prefs = Prefs(app)

    // settings
    val apiKeys = mutableStateListOf<String>().apply { addAll(prefs.apiKeys) }
    var model by mutableStateOf(prefs.model)
    var thumbLang by mutableIntStateOf(prefs.thumbLang)
    var captionLang by mutableIntStateOf(prefs.captionLang)
    var hint by mutableStateOf("")
    /** What goes on the exported video: full branding, frame edges only, or nothing (trim only). */
    var frameMode by mutableStateOf(FrameMode.entries.getOrElse(prefs.frameMode) { FrameMode.FULL }); private set
    val noFrame get() = frameMode == FrameMode.NONE
    /** Which jobs the start button runs. */
    var runMode by mutableStateOf(RunMode.entries.getOrElse(prefs.runMode) { RunMode.BOTH }); private set

    fun chooseFrameMode(m: FrameMode) {
        if (m == frameMode) return
        frameMode = m
        prefs.frameMode = m.ordinal
        autosave()
        if (videoStep.status == StepStatus.DONE || videoStep.status == StepStatus.ERROR) {
            videoStep = StepUi(StepStatus.IDLE, "تغيّر الإطار (${m.title}) — أعد التصدير")
            savedVideo = null
        }
    }

    fun chooseRunMode(m: RunMode) {
        runMode = m
        prefs.runMode = m.ordinal
    }

    // video
    var videoUri by mutableStateOf<Uri?>(null); private set
    var videoName by mutableStateOf(""); private set
    var durationMs by mutableLongStateOf(0L); private set
    var frameMs by mutableFloatStateOf(0f)

    // trim (the final reel = [trimStartMs, trimEndMs])
    var trimStartMs by mutableLongStateOf(0L); private set
    var trimEndMs by mutableLongStateOf(0L); private set
    val trimmed get() = durationMs > 0 && (trimStartMs > 0 || trimEndMs < durationMs)

    // steps
    var audioStep by mutableStateOf(StepUi()); private set
    var aiStep by mutableStateOf(StepUi()); private set
    var videoStep by mutableStateOf(StepUi()); private set

    // results
    var analysis by mutableStateOf<Analysis?>(null); private set
    var selectedThumb by mutableIntStateOf(-1)
    var selectedCaption by mutableIntStateOf(0); private set

    fun chooseCaption(i: Int) { selectedCaption = i; autosave() }

    // ───────────────────────── projects ─────────────────────────

    val projects = mutableStateListOf<Project>()
    private var projectId: String? = null
    private var projectCreated = 0L

    fun loadProjects() {
        viewModelScope.launch(Dispatchers.IO) {
            val l = ProjectStore.list(ctx)
            withContext(Dispatchers.Main) { projects.clear(); projects.addAll(l) }
        }
    }

    private var sourcePath: String? = null
    private var copyingSource = false
    private var customImagePath: String? = null
    private var lastVideo: Uri? = null      // last exported video, kept in the project even if the trim changes
    private var lastThumb: Uri? = null
    private var autosaveJob: Job? = null

    /** Saves the current work as a project named after the uploaded file. */
    fun persistProject() {
        val uri = videoUri ?: return
        val id = projectId ?: System.currentTimeMillis().toString().also { projectId = it; projectCreated = System.currentTimeMillis() }
        val a = analysis
        val snapshot = Project(
            id = id, name = videoName.substringBeforeLast('.').ifBlank { videoName }, created = projectCreated,
            updated = System.currentTimeMillis(),
            videoUri = (savedVideo ?: lastVideo)?.toString(), thumbUri = (savedThumb ?: lastThumb)?.toString(),
            line1 = line1, line2 = line2, captions = a?.captions.orEmpty(), selectedCaption = selectedCaption,
            speaker = a?.speaker.orEmpty(), transcript = a?.transcript.orEmpty(), noFrame = noFrame, frameMode = frameMode.name,
            trimStartMs = trimStartMs, trimEndMs = trimEndMs,
            sourcePath = sourcePath, summary = a?.summary.orEmpty(), thumbnails = a?.thumbnails.orEmpty(),
            selectedThumb = selectedThumb, hint = hint, thumbSource = thumbSource.name,
            customImagePath = customImagePath, frameMs = frameMs, bgZoom = bgZoom, bgOffX = bgOffX, bgOffY = bgOffY
        )
        val img = customImage
        val useImage = thumbSource == ThumbSource.IMAGE
        viewModelScope.launch(Dispatchers.IO) {
            var p = snapshot
            // private copy of the custom background image
            if (img != null && customImagePath == null && useImage) {
                runCatching {
                    val f = java.io.File(ProjectStore.mediaDir(ctx, id), "custom_${System.currentTimeMillis()}.jpg")
                    f.outputStream().use { img.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                    customImagePath = f.absolutePath
                    p = p.copy(customImagePath = f.absolutePath)
                }
            }
            ProjectStore.save(ctx, p)
            loadProjects()
            // private copy of the source video, so the project can be fully re-edited later
            if (sourcePath == null && !copyingSource && uri.scheme != "file") {
                copyingSource = true
                runCatching {
                    val ext = videoName.substringAfterLast('.', "mp4").take(5)
                    val f = java.io.File(ProjectStore.mediaDir(ctx, id), "source.$ext")
                    ctx.contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { i.copyTo(it) } }
                    if (projectId == id) sourcePath = f.absolutePath
                    ProjectStore.get(ctx, id)?.let { ProjectStore.save(ctx, it.copy(sourcePath = f.absolutePath)) }
                    loadProjects()
                }
                copyingSource = false
            }
        }
    }

    /** Debounced save for small edits (texts, trim, background, frame…). */
    private fun autosave() {
        if (projectId == null) return
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch { delay(800); persistProject() }
    }

    /**
     * Reopens a project in the editor exactly as it was. Returns false when the private copy of the
     * source video is gone (old project or cleaned) — then only the re-publish view is possible.
     */
    fun openProject(p: Project): Boolean {
        if (!p.editable) return false
        if (busy) { toast = "انتظر انتهاء العمل الجاري"; return true }
        projectId = p.id; projectCreated = p.created
        sourcePath = p.sourcePath; customImagePath = p.customImagePath
        val src = Uri.fromFile(java.io.File(p.sourcePath!!))
        videoUri = src
        videoName = p.name
        hint = p.hint
        frameMode = FrameMode.entries.firstOrNull { it.name == p.frameMode } ?: if (p.noFrame) FrameMode.NONE else FrameMode.FULL
        analysis = if (p.captions.isNotEmpty() || p.thumbnails.isNotEmpty())
            Analysis(p.speaker, p.summary, p.transcript, p.thumbnails, p.captions) else null
        selectedThumb = p.selectedThumb
        selectedCaption = p.selectedCaption
        line1 = p.line1; line2 = p.line2
        bgZoom = p.bgZoom; bgOffX = p.bgOffX; bgOffY = p.bgOffY
        transformed = bgZoom != 1f || bgOffX != 0f || bgOffY != 0f
        customImage = null; hasCustomImage = false
        thumbSource = if (p.thumbSource == "IMAGE") ThumbSource.IMAGE else ThumbSource.FRAME
        audioStep = StepUi(); aiStep = StepUi(); videoStep = StepUi()
        savedVideo = null; savedThumb = null; lastVideo = null; lastThumb = null
        viewModelScope.launch(Dispatchers.IO) {
            if (ProjectStore.exists(ctx, p.videoUri)) {
                savedVideo = Uri.parse(p.videoUri); lastVideo = savedVideo
                videoStep = StepUi(StepStatus.DONE, "محفوظ في Movies/iconic")
            }
            if (ProjectStore.exists(ctx, p.thumbUri)) { savedThumb = Uri.parse(p.thumbUri); lastThumb = savedThumb }
            if (analysis != null) {
                audioStep = StepUi(StepStatus.DONE, "من المشروع")
                aiStep = StepUi(StepStatus.DONE, "من المشروع: ${p.thumbnails.size} عناوين و ${p.captions.size} كابشن")
            }
            p.customImagePath?.let { path ->
                runCatching { BitmapFactory.decodeFile(path)?.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()?.let {
                    customImage = it; hasCustomImage = true
                }
            }
            if (thumbSource == ThumbSource.IMAGE && customImage == null) thumbSource = ThumbSource.FRAME
            loadVideo(src, p.trimStartMs to p.trimEndMs, p.frameMs)
        }
        return true
    }

    fun updateProject(p: Project) {
        viewModelScope.launch(Dispatchers.IO) { ProjectStore.save(ctx, p); loadProjects() }
    }

    fun deleteProject(id: String) {
        if (id == projectId) { projectId = null; sourcePath = null; customImagePath = null }
        viewModelScope.launch(Dispatchers.IO) { ProjectStore.delete(ctx, id); loadProjects() }
    }
    var line1 by mutableStateOf(""); private set
    var line2 by mutableStateOf(""); private set
    var thumbPreview by mutableStateOf<ImageBitmap?>(null); private set
    var thumbSource by mutableStateOf(ThumbSource.FRAME); private set
    var hasCustomImage by mutableStateOf(false); private set
    private var customImage: Bitmap? = null
    // background transform (canvas pixels), driven by pinch / drag on the preview
    private var bgZoom = 1f
    private var bgOffX = 0f
    private var bgOffY = 0f
    var transformed by mutableStateOf(false); private set
    var savedVideo by mutableStateOf<Uri?>(null); private set
    var savedThumb by mutableStateOf<Uri?>(null); private set
    var toast by mutableStateOf<String?>(null)

    private var retriever: MediaMetadataRetriever? = null
    private val retrieverLock = Mutex()
    private var frameBitmap: Bitmap? = null
    private var composeJob: Job? = null
    private var aiJob: Job? = null
    private var videoJob: Job? = null

    private val overlayFull: Bitmap by lazy { loadAsset("frame_full.png") }
    private val overlayFrameOnly: Bitmap by lazy { loadAsset("frame_only.png") }

    val busy get() = aiJob?.isActive == true || videoJob?.isActive == true

    init { ThumbnailComposer.init(app); loadProjects() }

    private fun loadAsset(name: String): Bitmap =
        ctx.assets.open(name).use { BitmapFactory.decodeStream(it) }
            .copy(Bitmap.Config.ARGB_8888, false)

    fun saveSettings() {
        prefs.apiKeys = apiKeys.toList(); prefs.model = model
        prefs.thumbLang = thumbLang; prefs.captionLang = captionLang
    }

    // ───────────────────────── video selection ─────────────────────────

    fun onVideoPicked(uri: Uri?) {
        if (uri == null || busy) return
        videoUri = uri
        analysis = null; selectedThumb = -1; savedVideo = null; savedThumb = null
        audioStep = StepUi(); aiStep = StepUi(); videoStep = StepUi()
        line1 = ""; line2 = ""; selectedCaption = 0
        projectId = null; sourcePath = null; customImagePath = null; lastVideo = null; lastThumb = null
        customImage = null; hasCustomImage = false; thumbSource = ThumbSource.FRAME
        bgZoom = 1f; bgOffX = 0f; bgOffY = 0f; transformed = false
        videoName = queryName(uri)
        viewModelScope.launch(Dispatchers.IO) { loadVideo(uri, null, -1f) }
    }

    /** Opens the video for preview / frames. [trim] null = whole video. */
    private suspend fun loadVideo(uri: Uri, trim: Pair<Long, Long>?, frame: Float) {
        run {
            val ok = retrieverLock.withLock {
                retriever?.release()
                retriever = null
                runCatching {
                    retriever = MediaMetadataRetriever().apply { setDataSource(ctx, uri) }
                    durationMs = retriever?.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                }.isSuccess
            }
            if (!ok) { toast = "تعذر قراءة الفيديو"; return }
            if (trim != null && trim.second > trim.first && trim.second <= durationMs + 500) {
                trimStartMs = trim.first; trimEndMs = trim.second.coerceAtMost(durationMs)
            } else { trimStartMs = 0L; trimEndMs = durationMs }
            frameMs = if (frame in trimStartMs.toFloat()..trimEndMs.toFloat()) frame else (trimStartMs + trimEndMs) / 2f
            loadFrame()
        }
    }

    private fun queryName(uri: Uri): String = runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull() ?: "video.mp4"

    /** Grab the frame at [frameMs] (called when the slider is released). */
    private var frameJob: Job? = null

    fun loadFrame() {
        frameJob?.cancel()
        frameJob = viewModelScope.launch(Dispatchers.IO) {
            delay(120)
            val bmp = retrieverLock.withLock {
                runCatching {
                    retriever?.getFrameAtTime((frameMs * 1000).toLong(), MediaMetadataRetriever.OPTION_CLOSEST)
                }.getOrNull()
            } ?: return@launch
            val scaled = if (maxOf(bmp.width, bmp.height) > 2400) {
                val s = 2400f / maxOf(bmp.width, bmp.height)
                Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt(), (bmp.height * s).toInt(), true)
            } else bmp
            frameBitmap = scaled
            recompose(0)
            autosave()
        }
    }

    fun nudgeFrame(deltaMs: Long) {
        frameMs = (frameMs + deltaMs).coerceIn(trimStartMs.toFloat(), trimEndMs.toFloat())
        loadFrame()
    }

    // ───────────────────────── trim ─────────────────────────

    /** Sets the part of the video to keep (min 1 s). Invalidates a previously exported video. */
    fun setTrim(startMs: Long, endMs: Long) {
        val s = startMs.coerceIn(0L, maxOf(0L, durationMs - 1000))
        val e = endMs.coerceIn(s + 1000, durationMs)
        if (s == trimStartMs && e == trimEndMs) return
        trimStartMs = s; trimEndMs = e
        if (videoStep.status == StepStatus.DONE || videoStep.status == StepStatus.ERROR) {
            videoStep = StepUi(StepStatus.IDLE, "تغيّر القص — أعد تصدير الفيديو")
            savedVideo = null
        }
        if (frameMs < s || frameMs > e) { frameMs = (s + e) / 2f; loadFrame() }
        autosave()
    }

    fun resetTrim() = setTrim(0L, durationMs)

    // ───────────────────────── thumbnail ─────────────────────────

    fun setLines(l1: String, l2: String) {
        line1 = l1; line2 = l2
        savedThumb = null
        autosave()
        recompose(150)
    }

    fun chooseThumb(i: Int) {
        val t = analysis?.thumbnails?.getOrNull(i) ?: return
        selectedThumb = i
        setLines(t.line1, t.line2)
    }

    private val background get() = if (thumbSource == ThumbSource.IMAGE) customImage else frameBitmap

    private fun recompose(debounce: Long) {
        composeJob?.cancel()
        composeJob = viewModelScope.launch(Dispatchers.Default) {
            if (debounce > 0) delay(debounce)
            // half-resolution live preview: fast enough to follow the fingers
            val bmp = ThumbnailComposer.compose(background, overlayFull, line1, line2, bgZoom, bgOffX, bgOffY, 0.5f)
            thumbPreview = bmp.asImageBitmap()
        }
    }

    fun setSource(s: ThumbSource) {
        if (s == thumbSource) return
        thumbSource = s
        resetTransform()
        autosave()
    }

    fun onImagePicked(uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val src = ImageDecoder.createSource(ctx.contentResolver, uri)
                ImageDecoder.decodeBitmap(src) { dec, info, _ ->
                    dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val m = maxOf(info.size.width, info.size.height)
                    if (m > 2400) {
                        val k = 2400f / m
                        dec.setTargetSize((info.size.width * k).toInt(), (info.size.height * k).toInt())
                    }
                }
            }.onSuccess {
                customImage = it
                customImagePath = null
                hasCustomImage = true
                thumbSource = ThumbSource.IMAGE
                resetTransform()
            }.onFailure { toast = "تعذر فتح الصورة" }
        }
    }

    /**
     * Pinch / drag on the preview. All values in canvas pixels (1080x1920):
     * [cx],[cy] gesture centroid, [panX],[panY] movement, [zoom] scale factor of this step.
     */
    fun onTransform(cx: Float, cy: Float, panX: Float, panY: Float, zoom: Float) {
        val newZoom = (bgZoom * zoom).coerceIn(0.3f, 6f)
        val z = newZoom / bgZoom
        val px = cx - ThumbnailComposer.W / 2f
        val py = cy - ThumbnailComposer.H / 2f
        bgOffX = px + (bgOffX - px) * z + panX
        bgOffY = py + (bgOffY - py) * z + panY
        bgZoom = newZoom
        transformed = true
        savedThumb = null
        recompose(0)
        autosave()
    }

    fun resetTransform() {
        bgZoom = 1f; bgOffX = 0f; bgOffY = 0f
        transformed = false
        savedThumb = null
        recompose(0)
        autosave()
    }

    fun saveThumbnail(onSaved: ((Uri) -> Unit)? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val bmp = ThumbnailComposer.compose(background, overlayFull, line1, line2, bgZoom, bgOffX, bgOffY, 1f)
            runCatching { MediaSaver.saveImage(ctx, bmp, "iconic_thumb_${stamp()}") }
                .onSuccess {
                    savedThumb = it
                    lastThumb = it
                    persistProject()
                    if (onSaved != null) withContext(Dispatchers.Main) { onSaved(it) }
                    else toast = "تم حفظ الصورة المصغرة في Pictures/iconic"
                }
                .onFailure { toast = "خطأ في الحفظ: ${it.message}" }
        }
    }

    /** Text sent with the final package: the chosen caption (or the thumbnail title if no caption yet). */
    val finalText: String
        get() = analysis?.captions?.getOrNull(selectedCaption)
            ?: listOf(line1, line2).filter { it.isNotBlank() }.joinToString(" ")

    /** Final package = framed video + final thumbnail (saved first if needed) + caption. */
    fun prepareFinalPackage(onReady: (video: Uri, thumb: Uri, text: String) -> Unit) {
        val video = savedVideo ?: run { toast = "صدّر الفيديو أولاً"; return }
        val thumb = savedThumb
        if (thumb != null) onReady(video, thumb, finalText)
        else saveThumbnail { onReady(video, it, finalText) }
    }

    // ───────────────────────── pipeline ─────────────────────────

    fun startAll() {
        if (videoUri == null) { toast = "اختر فيديو أولاً"; return }
        saveSettings()
        persistProject()
        if (runMode != RunMode.VIDEO_ONLY) startAnalysis()
        if (runMode != RunMode.ANALYSIS_ONLY) startVideo()
    }

    // ───────────────────────── storage cleanup ─────────────────────────

    var cleanRange by mutableStateOf(Cleanup.Range.OLDER_WEEK)
    var cleanFound by mutableStateOf<Cleanup.Found?>(null); private set

    fun refreshClean() {
        viewModelScope.launch(Dispatchers.IO) {
            cleanFound = runCatching { Cleanup.find(ctx, cleanRange) }.getOrNull()
        }
    }

    /** Deletes the selected files; [needSystem] gets the URIs Android wants the user to confirm. */
    fun runClean(needSystem: (List<Uri>) -> Unit) {
        val found = cleanFound ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val rest = Cleanup.delete(ctx, found.uris)
            found.projects.forEach { p ->
                if (p.id == projectId) { sourcePath = null; customImagePath = null }
                ProjectStore.dropMedia(ctx, p)
            }
            loadProjects()
            val deleted = found.uris.size - rest.size
            if (savedVideo in found.uris) savedVideo = null
            if (savedThumb in found.uris) savedThumb = null
            if (deleted > 0 || found.projects.isNotEmpty()) toast = "تم حذف $deleted ملف و ${found.projects.size} نسخة مصدر"
            if (rest.isNotEmpty()) withContext(Dispatchers.Main) { needSystem(rest) } else refreshClean()
        }
    }

    // ───────────────────────── background notification ─────────────────────────

    private var monitorJob: Job? = null

    /** Keeps a foreground service + status-bar progress while any job runs; posts a "done" notification. */
    private fun ensureMonitor() {
        if (monitorJob?.isActive == true) return
        WorkService.start(ctx, "بدء المعالجة…")
        monitorJob = viewModelScope.launch {
            delay(300)
            while (aiJob?.isActive == true || videoJob?.isActive == true) {
                val v = videoStep
                val (text, pct) = when {
                    v.status == StepStatus.RUNNING && v.progress >= 0f ->
                        (v.message + if (aiStep.status == StepStatus.RUNNING) " • تحليل Gemini…" else "") to (v.progress * 100).toInt()
                    aiStep.status == StepStatus.RUNNING -> aiStep.message to -1
                    audioStep.status == StepStatus.RUNNING -> audioStep.message to -1
                    else -> "جارٍ العمل…" to -1
                }
                WorkService.update(ctx, text, pct)
                delay(1000)
            }
            val parts = mutableListOf<String>()
            val errors = mutableListOf<String>()
            if (videoStep.status == StepStatus.DONE) parts += "الفيديو جاهز" else if (videoStep.status == StepStatus.ERROR) errors += "الفيديو: ${videoStep.message}"
            if (aiStep.status == StepStatus.DONE) parts += "العناوين والكابشن جاهزة" else if (aiStep.status == StepStatus.ERROR) errors += "Gemini: ${aiStep.message}"
            if (errors.isEmpty()) WorkService.finish(ctx, "✓ انتهى العمل", parts.joinToString(" • ") + " — افتح التطبيق للنشر")
            else WorkService.finish(ctx, "⚠ انتهى العمل مع أخطاء", (parts + errors).joinToString("\n"))
        }
    }

    fun startAnalysis() {
        val uri = videoUri ?: return
        if (apiKeys.isEmpty()) { aiStep = StepUi(StepStatus.ERROR, "أضف مفتاح Gemini API في الإعدادات"); return }
        if (aiJob?.isActive == true) return
        aiJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                // 1) video → audio
                audioStep = StepUi(StepStatus.RUNNING, "استخراج الصوت…")
                val aac = File(ctx.cacheDir, "audio_${System.currentTimeMillis()}.aac")
                val extracted = AudioExtractor.extractAac(ctx, uri, aac, trimStartMs, if (trimmed) trimEndMs else -1L)
                val (mediaFile, mime) = if (extracted != null) {
                    audioStep = StepUi(StepStatus.DONE, "تم استخراج الصوت (${extracted.length() / 1024} KB)")
                    extracted to "audio/aac"
                } else {
                    // non-AAC audio: send the video file itself
                    val v = File(ctx.cacheDir, "src_${System.currentTimeMillis()}.mp4")
                    ctx.contentResolver.openInputStream(uri)!!.use { i -> v.outputStream().use { i.copyTo(it) } }
                    audioStep = StepUi(StepStatus.DONE, "الصوت ليس AAC — سيُرسل الفيديو مباشرة")
                    v to "video/mp4"
                }

                // 2) Gemini
                aiStep = StepUi(StepStatus.RUNNING, "تجهيز الطلب…")
                val prompt = Prompts.build(Prompts.LANGS[thumbLang], Prompts.LANGS[captionLang], hint)
                val keys = apiKeys.toList()
                val first = prefs.lastGoodKey.coerceIn(0, keys.size - 1)
                var res: Analysis? = null
                var lastError: Exception? = null
                // start with the last key that worked, then rotate through the others
                for (k in keys.indices.map { (first + it) % keys.size }) {
                    val tag = if (keys.size > 1) " [المفتاح ${k + 1}]" else ""
                    try {
                        val client = GeminiClient(keys[k])
                        val part = client.mediaPart(mediaFile, mime) { aiStep = StepUi(StepStatus.RUNNING, it + tag) }
                        res = client.analyze(part, prompt, listOf(model) + Prefs.FALLBACK_MODELS) {
                            aiStep = StepUi(StepStatus.RUNNING, it + tag)
                        }
                        prefs.lastGoodKey = k
                        break
                    } catch (e: Exception) {
                        lastError = e
                        if (!GeminiClient.isKeyError(e)) throw e
                        aiStep = StepUi(StepStatus.RUNNING, "المفتاح ${k + 1} لا يعمل — تجربة المفتاح التالي…")
                    }
                }
                if (res == null) throw Exception("كل المفاتيح فشلت: ${lastError?.message}")
                mediaFile.delete()
                analysis = res
                persistProject()
                aiStep = StepUi(StepStatus.DONE, "تم: ${res.thumbnails.size} عناوين و ${res.captions.size} كابشن")
                withContext(Dispatchers.Main) { if (res.thumbnails.isNotEmpty() && line1.isBlank()) chooseThumb(0) }
            } catch (e: Exception) {
                if (audioStep.status == StepStatus.RUNNING) audioStep = StepUi(StepStatus.ERROR, e.message ?: "خطأ")
                aiStep = StepUi(StepStatus.ERROR, e.message ?: e.javaClass.simpleName)
            }
        }
        ensureMonitor()
    }

    fun startVideo() {
        val uri = videoUri ?: return
        if (videoJob?.isActive == true) return
        videoJob = viewModelScope.launch {
            try {
                videoStep = StepUi(StepStatus.RUNNING, "تركيب الكادر على الفيديو…", 0f)
                val out = File(ctx.cacheDir, "framed_${System.currentTimeMillis()}.mp4")
                val overlay = when {
                    frameMode == FrameMode.NONE -> null
                    frameMode == FrameMode.FULL -> overlayFull
                    else -> overlayFrameOnly
                }
                VideoFramer(ctx).export(uri, trimStartMs, if (trimmed) trimEndMs else -1L, overlay, out) { p ->
                    videoStep = StepUi(StepStatus.RUNNING, "تركيب الكادر… $p%", p / 100f)
                }
                videoStep = StepUi(StepStatus.RUNNING, "الحفظ في المعرض…", 1f)
                val saved = withContext(Dispatchers.IO) {
                    MediaSaver.saveVideo(ctx, out, "iconic_${stamp()}").also { out.delete() }
                }
                savedVideo = saved
                lastVideo = saved
                persistProject()
                videoStep = StepUi(StepStatus.DONE, "تم الحفظ في Movies/iconic")
            } catch (e: Exception) {
                videoStep = StepUi(StepStatus.ERROR, e.message ?: e.javaClass.simpleName)
            }
        }
        ensureMonitor()
    }

    private fun stamp() = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    override fun onCleared() {
        retriever?.release()
        super.onCleared()
    }
}
