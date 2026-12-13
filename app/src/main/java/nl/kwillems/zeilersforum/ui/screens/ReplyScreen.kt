package nl.kwillems.zeilersforum.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material3.InputChip
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.kwillems.zeilersforum.ZfApp
import nl.kwillems.zeilersforum.data.ForumRepository
import nl.kwillems.zeilersforum.data.NotLoggedInException
import nl.kwillems.zeilersforum.data.ReplyForm
import java.io.ByteArrayOutputStream
import kotlin.math.max

/** Een gekozen bestand (geen foto) met naam en grootte, voor in de lijst. */
data class PickedFile(val uri: Uri, val name: String, val size: Long)

/**
 * Een gekozen foto. [key] is een vast nummer zolang het scherm open is; in de tekst staat de foto
 * als [attachment:key]naam[/attachment]. Bij versturen wordt dat omgenummerd naar de volgorde van de uploads.
 */
data class PickedPhoto(val uri: Uri, val key: Int, val fileName: String) {
    val tag: String get() = "[attachment:$key]$fileName[/attachment]"
}

data class ReplyState(
    val subject: String = "",
    /** Tekst met cursorpositie, zodat foto's op de plek van de cursor kunnen worden ingevoegd. */
    val textField: TextFieldValue = TextFieldValue(""),
    val photos: List<PickedPhoto> = emptyList(),
    /** Andere bijlagen dan foto's (pdf, gpx, …); gaan ongewijzigd mee. */
    val files: List<PickedFile> = emptyList(),
    /** Bij bewerken: ids van bestaande bijlagen die bij opslaan weg moeten. */
    val removedAttachments: Set<String> = emptySet(),
    val form: ReplyForm? = null,
    val loadingForm: Boolean = true,
    val sending: Boolean = false,
    val needsLogin: Boolean = false,
    val error: String? = null,
    val posted: Boolean = false,
    /** Na een nieuw onderwerp: de link ernaartoe. */
    val newTopicUrl: String? = null,
    /** Voorbeeld (opgemaakt door het forum) in plaats van het tekstvak. */
    val previewing: Boolean = false,
    val previewLoading: Boolean = false,
    val previewBlocks: List<nl.kwillems.zeilersforum.data.Block> = emptyList(),
    val previewError: String? = null,
) {
    val text: String get() = textField.text

    /** Staat deze foto al ergens in de tekst? */
    fun inText(photo: PickedPhoto) = text.contains("[attachment:${photo.key}]")
}

/** Tekstveld met de cursor aan het eind. */
private fun textAtEnd(t: String) = TextFieldValue(t, TextRange(t.length))

class ReplyViewModel(
    private val app: ZfApp,
    private val replyUrl: String,
    private val topicTitle: String,
    quote: String?,
    /** true = nieuw onderwerp starten; [replyUrl] is dan de link "Nieuw onderwerp". */
    val newTopic: Boolean = false,
    /** true = eigen bericht bewerken; [replyUrl] is dan de link "Bewerk". */
    val edit: Boolean = false,
) : ViewModel() {
    private val _state = MutableStateFlow(ReplyState(textField = textAtEnd(quote.orEmpty())))
    /** Instellingen (o.a. waar de opmaakbalk staat). */
    val settings = app.settings.settings
    private var nextPhotoKey = 1
    private val photoTime = System.currentTimeMillis()

    private fun newPhoto(uri: Uri): PickedPhoto {
        val key = nextPhotoKey++
        return PickedPhoto(uri, key, "foto_${photoTime}_$key.jpg")
    }
    val state: StateFlow<ReplyState> = _state
    val title = topicTitle

    init { loadForm() }

    fun loadForm() {
        viewModelScope.launch {
            _state.update { it.copy(loadingForm = true, error = null, needsLogin = false) }
            runCatching {
                when {
                    edit -> app.forum.editForm(replyUrl)
                    newTopic -> app.forum.newTopicForm(replyUrl)
                    else -> app.forum.replyForm(replyUrl, topicTitle)
                }
            }
                .onSuccess { f ->
                    _state.update {
                        // Bij bewerken de huidige tekst en titel invullen (alleen de eerste keer).
                        if (edit && it.form == null) it.copy(form = f, loadingForm = false, textField = textAtEnd(f.message.trimEnd()), subject = f.subject)
                        else it.copy(form = f, loadingForm = false)
                    }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(loadingForm = false, needsLogin = e is NotLoggedInException, error = if (e is NotLoggedInException) null else e.friendly())
                    }
                }
        }
    }

    fun setText(t: TextFieldValue) = _state.update { it.copy(textField = t) }

    /** Citaat bij een al open schrijfvak ("Citeer" bij een ander bericht): achter de lopende tekst, cursor erachter. */
    fun appendQuote(q: String) = _state.update {
        val t = it.textField.text
        val nt = t + (if (t.isEmpty() || t.endsWith("\n")) "" else "\n") + q
        it.copy(textField = TextFieldValue(nt, TextRange(nt.length)))
    }

    /** Opmaak uit de opmaakbalk toepassen op het berichtveld (zie [nl.kwillems.zeilersforum.ui.editor.BbEditor]). */
    fun format(f: (TextFieldValue) -> TextFieldValue) = _state.update { it.copy(textField = f(it.textField)) }

    fun showWrite() = _state.update { it.copy(previewing = false) }

    private var previewJob: kotlinx.coroutines.Job? = null

    /** Laat het forum de tekst opmaken (zoals "Voorbeeld" op de site); er wordt niets geplaatst. */
    fun showPreview() {
        val s = _state.value
        _state.update { it.copy(previewing = true, previewLoading = true, previewError = null) }
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            val photos = s.photos.associate { it.key to it.uri.toString() }
            val text = nl.kwillems.zeilersforum.ui.editor.PreviewPhotos.withMarkers(s.text, photos.keys)
            runCatching { if (text.isBlank()) emptyList() else app.forum.preview(text) }
                .onSuccess { blocks ->
                    _state.update {
                        it.copy(previewLoading = false, previewBlocks = nl.kwillems.zeilersforum.ui.editor.PreviewPhotos.withPhotos(blocks, photos))
                    }
                }
                .onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    _state.update { it.copy(previewLoading = false, previewError = e.friendly()) }
                }
        }
    }

    /** Zet [tag] op de plek van de cursor (of in plaats van de selectie), op een eigen regel. */
    private fun insertAtCursor(tag: String) = _state.update { st ->
        val v = st.textField
        val start = minOf(v.selection.start, v.selection.end).coerceIn(0, v.text.length)
        val end = maxOf(v.selection.start, v.selection.end).coerceIn(0, v.text.length)
        val before = v.text.substring(0, start)
        val after = v.text.substring(end)
        val pre = if (before.isEmpty() || before.endsWith("\n")) "" else "\n"
        val post = if (after.startsWith("\n")) "" else "\n"
        val insert = pre + tag + post
        st.copy(textField = TextFieldValue(before + insert + after, TextRange(before.length + insert.length)))
    }

    fun insertPhoto(photo: PickedPhoto) = insertAtCursor(photo.tag)
    fun insertExisting(a: nl.kwillems.zeilersforum.data.FormAttachment) = insertAtCursor("[attachment=${a.id}]${a.name}[/attachment]")

    /** Haalt een verwijzing weg uit de tekst, met de regelovergang erna. */
    private fun withoutTag(v: TextFieldValue, tag: Regex): TextFieldValue {
        val t = v.text.replace(tag, "")
        return if (t == v.text) v else textAtEnd(t)
    }
    fun setSubject(t: String) = _state.update { it.copy(subject = t) }

    fun canSend(s: ReplyState = _state.value) =
        s.form != null && (s.text.isNotBlank() || s.photos.isNotEmpty() || s.files.isNotEmpty()) && (!newTopic || s.subject.isNotBlank())

    fun attachmentCount(s: ReplyState = _state.value) = s.photos.size + s.files.size

    /** Nieuwe foto's worden alleen bijlage; in de tekst komen ze pas na "Invoegen". */
    fun addPhotos(uris: List<Uri>) = _state.update { s ->
        val fresh = uris.distinct().filter { u -> s.photos.none { p -> p.uri == u } }
            .take(MAX_ATTACHMENTS - s.files.size - s.photos.size)
        s.copy(photos = s.photos + fresh.map(::newPhoto))
    }

    /**
     * Bestanden uit de bestandskiezer. Foto's (jpg, png) gaan naar de foto's en worden verkleind;
     * de rest gaat ongewijzigd mee. Typen die het forum niet toestaat, worden geweigerd.
     */
    fun addFiles(context: Context, uris: List<Uri>) {
        val refused = mutableListOf<String>()
        val tooBig = mutableListOf<String>()
        val overTotal = mutableListOf<String>()
        val photoUris = mutableListOf<Uri>()
        _state.update { st ->
            var s = st
            for (uri in uris) {
                if (attachmentCount(s) >= MAX_ATTACHMENTS) break
                val (name, size) = fileInfo(context, uri)
                val ext = name.substringAfterLast('.', "").lowercase()
                when {
                    ext !in ForumRepository.ALLOWED_EXTENSIONS -> refused += name
                    size > MAX_FILE_BYTES -> tooBig += name
                    ext in PHOTO_EXTENSIONS -> photoUris += uri
                    // Alle bestanden samen hooguit 30 MB (review 3); foto's worden verkleind en tellen nauwelijks.
                    s.files.sumOf { maxOf(it.size, 0L) } + maxOf(size, 0L) > MAX_TOTAL_BYTES -> overTotal += name
                    s.files.none { it.uri == uri } -> s = s.copy(files = s.files + PickedFile(uri, name, size))
                }
            }
            val msg = listOfNotNull(
                refused.takeIf { it.isNotEmpty() }?.let {
                    "${it.joinToString()}: dit bestandstype mag niet op het forum. Toegestaan: ${ForumRepository.ALLOWED_EXTENSIONS.joinToString(", ")}."
                },
                tooBig.takeIf { it.isNotEmpty() }?.let { "${it.joinToString()}: te groot (max. ${MAX_FILE_BYTES / 1_000_000} MB)." },
                overTotal.takeIf { it.isNotEmpty() }?.let {
                    "${it.joinToString()}: de bijlagen worden samen te groot (max. ${MAX_TOTAL_BYTES / 1_000_000} MB per bericht)."
                },
            ).joinToString("\n").ifBlank { null }
            s.copy(error = msg ?: s.error)
        }
        if (photoUris.isNotEmpty()) addPhotos(photoUris)
    }

    fun removeFile(file: PickedFile) = _state.update { it.copy(files = it.files - file) }
    fun removePhoto(photo: PickedPhoto) = _state.update {
        val tag = Regex("""\[attachment:${photo.key}][^\[]*\[/attachment]\n?""")
        it.copy(photos = it.photos - photo, textField = withoutTag(it.textField, tag))
    }

    /** Bestaande bijlage weghalen; ook de verwijzing ernaar in de tekst ([attachment=id]…[/attachment]). */
    fun removeAttachment(id: String) = _state.update {
        val tag = Regex("""\[attachment=${Regex.escape(id)}][^\[]*\[/attachment]\n?""")
        it.copy(removedAttachments = it.removedAttachments + id, textField = withoutTag(it.textField, tag))
    }
    fun clearError() = _state.update { it.copy(error = null) }

    fun send(context: Context) {
        val s = _state.value
        val form = s.form ?: return
        if (!canSend(s)) return
        viewModelScope.launch {
            _state.update { it.copy(sending = true, error = null) }
            runCatching {
                val images = withContext(Dispatchers.IO) {
                    var total = 0L
                    fun count(name: String, bytes: ByteArray): ByteArray {
                        total += bytes.size
                        if (total > MAX_TOTAL_BYTES) error("De bijlagen zijn samen te groot (max. ${MAX_TOTAL_BYTES / 1_000_000} MB per bericht); $name past er niet meer bij")
                        return bytes
                    }
                    s.photos.map { p ->
                        ForumRepository.Upload(p.fileName, count(p.fileName, compress(context, p.uri)), "image/jpeg", inline = true, key = p.key)
                    } + s.files.map { f ->
                        // Hooguit 10 MB lezen, ook als de grootte vooraf onbekend was.
                        val bytes = context.contentResolver.openInputStream(f.uri)?.use {
                            nl.kwillems.zeilersforum.data.readAtMost(it, MAX_FILE_BYTES)
                                ?: error("${f.name} is te groot (max. ${MAX_FILE_BYTES / 1_000_000} MB)")
                        } ?: error("${f.name} kon niet worden gelezen")
                        ForumRepository.Upload(safeName(f.name), count(f.name, bytes), mimeType(context, f), inline = false)
                    }
                }
                when {
                    edit -> { app.forum.editPost(form, s.subject, s.text, images, s.removedAttachments); null }
                    newTopic -> app.forum.createTopic(form, s.subject, s.text, images)
                    else -> { app.forum.postReply(form, s.text, images); null }
                }
            }.onSuccess { url ->
                _state.update { it.copy(sending = false, posted = true, newTopicUrl = url) }
            }.onFailure { e ->
                _state.update { it.copy(sending = false, error = e.friendly()) }
            }
        }
    }

    companion object {
        /** Foto's en bestanden samen. */
        const val MAX_ATTACHMENTS = 6
        /** Grens per bestand; de server weigert grote bestanden toch. */
        const val MAX_FILE_BYTES = 10_000_000L
        /** Alle bijlagen van één bericht samen (review 3). */
        const val MAX_TOTAL_BYTES = 30_000_000L
        /** Deze worden als foto verkleind (gif niet, dan blijft een bewegende gif bewegen). */
        private val PHOTO_EXTENSIONS = setOf("jpg", "jpeg", "png")

        private fun fileInfo(context: Context, uri: Uri): Pair<String, Long> {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val name = c.getString(0)?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment.orEmpty()
                    val size = if (c.isNull(1)) -1L else c.getLong(1)
                    return name to size
                }
            }
            return uri.lastPathSegment.orEmpty() to -1L
        }

        /** Alleen letters, cijfers en - _ . in de bestandsnaam, zodat het forum er niet over struikelt. */
        private fun safeName(name: String): String {
            val ext = name.substringAfterLast('.', "").lowercase()
            val base = name.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_').take(60).ifBlank { "bestand" }
            return "$base.$ext"
        }

        private fun mimeType(context: Context, f: PickedFile): String =
            context.contentResolver.getType(f.uri)?.takeIf { it != "application/octet-stream" }
                ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.name.substringAfterLast('.', "").lowercase())
                ?: "application/octet-stream"
        private const val MAX_SIDE = 1024

        /** Grootste foto die de app wil inlezen, als bestand en in beeldpunten (hertoets M-03/M-04). */
        const val MAX_PHOTO_BYTES = 50_000_000L
        private const val MAX_PHOTO_PIXELS = 200_000_000L

        /**
         * Verkleint de foto tot max. 1024 px (het forum verkleint zelf ook tot 1024), draait hem rechtop en maakt
         * er een JPEG van. De foto wordt eerst begrensd naar een tijdelijk bestand geschreven (hooguit 50 MB, ook als
         * de grootte onbekend is), en pas daarna aan de decoder en de EXIF-lezer gegeven.
         */
        fun compress(context: Context, uri: Uri): ByteArray {
            // Eerst begrensd naar een tijdelijk bestand (niet in het geheugen; hertoets 3), dan vanaf dat bestand
            // verkleinen. Het tijdelijke bestand gaat daarna altijd weg.
            val tmp = java.io.File.createTempFile("foto", ".tmp", context.cacheDir)
            try {
                val ok = context.contentResolver.openInputStream(uri)?.use { input ->
                    tmp.outputStream().use { out -> nl.kwillems.zeilersforum.data.copyAtMost(input, out, MAX_PHOTO_BYTES) }
                } ?: false
                if (!ok) error("Foto is te groot (max. ${MAX_PHOTO_BYTES / 1_000_000} MB) of kon niet worden gelezen")
                return compressFile(tmp)
            } finally {
                tmp.delete()
            }
        }

        private fun compressFile(file: java.io.File): ByteArray {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) error("Foto kon niet worden gelezen")
            if (bounds.outWidth.toLong() * bounds.outHeight > MAX_PHOTO_PIXELS) error("Foto is te groot")
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
            var bmp = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: error("Foto kon niet worden gelezen")
            val rotation = runCatching {
                when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }.getOrDefault(0f)
            val longest = max(bmp.width, bmp.height)
            val factor = if (longest > MAX_SIDE) MAX_SIDE.toFloat() / longest else 1f
            if (rotation != 0f || factor < 1f) {
                val m = Matrix().apply { postScale(factor, factor); postRotate(rotation) }
                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            }
            return ByteArrayOutputStream().use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
                out.toByteArray()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReplyScreen(
    vm: ReplyViewModel,
    onBack: () -> Unit,
    onPosted: (newTopicUrl: String?) -> Unit,
    onLogin: () -> Unit,
    /** Schrijfvak bij het onderwerp: knoppen voor breder/smaller en volledig scherm. */
    controls: ComposerControls? = null,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val toolbarTop = vm.settings.collectAsStateWithLifecycle(initialValue = null).value?.editorToolbarTop ?: false
    val ctx = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(ReplyViewModel.MAX_ATTACHMENTS),
    ) { uris -> vm.addPhotos(uris) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        vm.addFiles(ctx, uris)
    }

    LaunchedEffect(state.posted) { if (state.posted) onPosted(state.newTopicUrl) }
    LaunchedEffect(state.error) {
        state.error?.let { snackbar.showSnackbar(it); vm.clearError() }
    }

    val sendChecked = nl.kwillems.zeilersforum.ui.components.rememberSendWithEmojiCheck(
        texts = { listOf(state.text to true, state.subject to false) },
        send = { vm.send(ctx) },
    )
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = nl.kwillems.zeilersforum.ui.zfTopBarColors(),
                title = {
                    Column {
                        Text(when { vm.edit -> "Bericht bewerken"; vm.newTopic -> "Nieuw onderwerp"; else -> "Reageren" })
                        Text(vm.title, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.Close, "Annuleren") } },
                actions = {
                    controls?.let { c ->
                        c.wide?.let { wide ->
                            TextButton(onClick = c.toggleWide) {
                                Icon(
                                    if (wide) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    null, Modifier.size(18.dp),
                                )
                                Text(if (wide) "Smaller" else "Breder", Modifier.padding(start = 4.dp))
                            }
                        }
                        nl.kwillems.zeilersforum.ui.components.TipIconButton(
                            if (c.full) "Terug naar het onderwerp" else "Volledig scherm", onClick = c.toggleFull,
                        ) {
                            Icon(
                                if (c.full) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                                if (c.full) "Terug naar het onderwerp" else "Volledig scherm",
                            )
                        }
                    }
                    if (state.sending) {
                        CircularProgressIndicator(Modifier.padding(end = 16.dp).size(24.dp), color = nl.kwillems.zeilersforum.ui.zf.onBar)
                    } else {
                        IconButton(
                            onClick = sendChecked,
                            enabled = vm.canSend(state),
                        ) { Icon(Icons.AutoMirrored.Filled.Send, "Versturen") }
                    }
                },
            )
        },
    ) { padding ->
        // consumeWindowInsets: de navigatiebalk zit al in [padding], anders telt hij boven het toetsenbord dubbel.
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            when {
                // Bewerken heeft de huidige tekst nodig; reageren kan al terwijl het formulier laadt.
                state.loadingForm && vm.edit -> CircularProgressIndicator(Modifier.padding(32.dp))
                state.needsLogin -> Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(when {
                        vm.edit -> "Je moet ingelogd zijn om een bericht te bewerken."
                        vm.newTopic -> "Je moet ingelogd zijn om een onderwerp te starten."
                        else -> "Je moet ingelogd zijn om te reageren."
                    })
                    Button(onClick = onLogin, modifier = Modifier.padding(top = 16.dp)) { Text("Inloggen") }
                }
                state.form == null && !state.loadingForm -> Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(state.error ?: "Het formulier kon niet worden geladen.")
                    Button(onClick = vm::loadForm, modifier = Modifier.padding(top = 16.dp)) { Text("Opnieuw") }
                }
                else -> Column(Modifier.fillMaxSize()) {
                    SingleChoiceSegmentedButtonRow(
                        Modifier.widthIn(max = 840.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                            .align(Alignment.CenterHorizontally),
                    ) {
                        SegmentedButton(selected = !state.previewing, onClick = vm::showWrite, shape = SegmentedButtonDefaults.itemShape(0, 2)) {
                            Text("Berichtveld")
                        }
                        SegmentedButton(selected = state.previewing, onClick = vm::showPreview, shape = SegmentedButtonDefaults.itemShape(1, 2)) {
                            Text("Voorbeeld")
                        }
                    }
                    if (state.previewing) PreviewPane(state, vm, Modifier.weight(1f).fillMaxWidth())
                    else {
                    val toolbar: @Composable () -> Unit = {
                        nl.kwillems.zeilersforum.ui.editor.EditorToolbar(
                            smileys = state.form?.smileys.orEmpty(),
                            selectedText = {
                                val v = state.textField
                                v.text.substring(minOf(v.selection.start, v.selection.end), maxOf(v.selection.start, v.selection.end))
                            },
                            onFormat = vm::format,
                            enabled = !state.sending,
                            atTop = toolbarTop,
                        )
                    }
                    if (toolbarTop) toolbar()
                    Column(
                        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                    Column(
                        Modifier.widthIn(max = 840.dp).fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                    // Vaste ruimte voor het laadbalkje, zodat het tekstvak niet verspringt als het formulier binnen is.
                    Box(Modifier.fillMaxWidth().height(4.dp)) {
                        if (state.loadingForm) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    if (vm.newTopic || (vm.edit && state.form?.subjectEditable == true)) OutlinedTextField(
                        value = state.subject,
                        onValueChange = vm::setSubject,
                        label = { Text("Onderwerp") },
                        singleLine = true,
                        enabled = !state.sending,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = state.textField,
                        onValueChange = vm::setText,
                        label = { Text(if (vm.newTopic || vm.edit) "Je bericht" else "Je reactie") },
                        minLines = 8,
                        enabled = !state.sending,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val existing = state.form?.attachments.orEmpty().filter { it.id !in state.removedAttachments }
                    if (vm.edit && existing.isNotEmpty()) {
                        Text("Bijlagen bij dit bericht", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                            items(existing, key = { it.id }) { a ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box {
                                    AsyncImage(
                                        model = a.thumb ?: a.url, contentDescription = a.name, contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(104.dp).clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                    )
                                    IconButton(
                                        onClick = { vm.removeAttachment(a.id) },
                                        enabled = !state.sending,
                                        modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(28.dp)
                                            .clip(CircleShape).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)),
                                    ) { Icon(Icons.Filled.Close, "Bijlage verwijderen", Modifier.size(16.dp)) }
                                }
                                InsertButton(
                                    inText = state.text.contains("[attachment=${a.id}]"),
                                    enabled = !state.sending,
                                    onClick = { vm.insertExisting(a) },
                                )
                                }
                            }
                        }
                    }
                    if (vm.edit && state.removedAttachments.isNotEmpty()) Text(
                        if (state.removedAttachments.size == 1) "1 bijlage wordt verwijderd als je opslaat."
                        else "${state.removedAttachments.size} bijlagen worden verwijderd als je opslaat.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    val full = vm.attachmentCount(state) >= ReplyViewModel.MAX_ATTACHMENTS
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            enabled = !state.sending && !full,
                        ) {
                            Icon(Icons.Filled.AddPhotoAlternate, null)
                            Text("Foto", Modifier.padding(start = 8.dp))
                        }
                        FilledTonalButton(
                            // Alle typen tonen; de extensie wordt daarna gecontroleerd (gpx en eps hebben vaak geen nette MIME-type).
                            onClick = { filePicker.launch(arrayOf("*/*")) },
                            enabled = !state.sending && !full,
                        ) {
                            Icon(Icons.Filled.AttachFile, null)
                            Text("Bestand", Modifier.padding(start = 8.dp))
                        }
                        Text(
                            "${vm.attachmentCount(state)}/${ReplyViewModel.MAX_ATTACHMENTS}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                    if (state.photos.isNotEmpty()) LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                    ) {
                        items(state.photos, key = { it.key }) { photo ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box {
                                    AsyncImage(
                                        model = photo.uri, contentDescription = null, contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(104.dp).clip(RoundedCornerShape(12.dp)),
                                    )
                                    IconButton(
                                        onClick = { vm.removePhoto(photo) },
                                        enabled = !state.sending,
                                        modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(28.dp)
                                            .clip(CircleShape).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)),
                                    ) { Icon(Icons.Filled.Close, "Verwijderen", Modifier.size(16.dp)) }
                                }
                                InsertButton(inText = state.inText(photo), enabled = !state.sending, onClick = { vm.insertPhoto(photo) })
                            }
                        }
                    }
                    state.files.forEach { f ->
                        InputChip(
                            selected = false,
                            onClick = { vm.removeFile(f) },
                            enabled = !state.sending,
                            label = {
                                Text(
                                    f.name + if (f.size >= 0) "  (${formatSize(f.size)})" else "",
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.InsertDriveFile, null, Modifier.size(18.dp)) },
                            trailingIcon = { Icon(Icons.Filled.Close, "Verwijderen", Modifier.size(18.dp)) },
                        )
                    }
                    if (state.photos.isNotEmpty() || (vm.edit && existing.isNotEmpty())) Text(
                        "Foto's staan als bijlage onder je bericht. Tik op \"Invoegen\" om een foto op de plek van de cursor " +
                            "in je tekst te zetten.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "Bijlagen: foto's, of bestanden van het type ${ForumRepository.ALLOWED_EXTENSIONS.joinToString(", ")}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "Opmaak: gebruik de opmaakbalk, of BBCode zoals [b]vet[/b] en [i]cursief[/i]. " +
                            "Bekijk het resultaat met Voorbeeld.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    }
                    }
                    if (!toolbarTop) toolbar()
                    }
                }
            }
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1_000_000 -> String.format(java.util.Locale("nl"), "%.1f MB", bytes / 1_000_000.0)
    bytes >= 1_000 -> "${bytes / 1_000} kB"
    else -> "$bytes bytes"
}

/** Knop onder een foto: zet hem op de plek van de cursor. Een vinkje als hij al in de tekst staat. */
@Composable
private fun InsertButton(inText: Boolean, enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled, contentPadding = PaddingValues(horizontal = 8.dp)) {
        Icon(if (inText) Icons.Filled.Check else Icons.Filled.Add, null, Modifier.size(16.dp))
        Text(if (inText) "In tekst" else "Invoegen", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelMedium)
    }
}

/** Het voorbeeld: de tekst zoals het forum hem opmaakt, met nieuwe foto's op hun plek. */
@Composable
private fun PreviewPane(state: ReplyState, vm: ReplyViewModel, modifier: Modifier) {
    Box(modifier.verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 840.dp).fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                state.previewLoading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                state.previewError != null -> Column {
                    Text(state.previewError, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = vm::showPreview) { Text("Opnieuw") }
                }
                else -> {
                    androidx.compose.material3.ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (vm.newTopic && state.subject.isNotBlank()) Text(state.subject, style = MaterialTheme.typography.titleMedium)
                            if (state.previewBlocks.isEmpty()) Text("Nog geen tekst", color = MaterialTheme.colorScheme.outline)
                            else nl.kwillems.zeilersforum.ui.components.PostContent(state.previewBlocks, loadImages = true, onImageClick = {})
                            // Nieuwe foto's die niet in de tekst staan en bestanden: onder het bericht, zoals op het forum.
                            val loose = state.photos.filterNot { state.inText(it) }
                            if (loose.isNotEmpty() || state.files.isNotEmpty()) {
                                Text("Bijlagen", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                if (loose.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(loose, key = { it.key }) { p ->
                                        AsyncImage(
                                            model = p.uri, contentDescription = null, contentScale = ContentScale.Crop,
                                            modifier = Modifier.size(96.dp).clip(RoundedCornerShape(10.dp)),
                                        )
                                    }
                                }
                                state.files.forEach { f -> Text(f.name, style = MaterialTheme.typography.bodyMedium) }
                            }
                        }
                    }
                    Text(
                        "Zo komt het op het forum te staan: de opmaak komt van het forum zelf.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
