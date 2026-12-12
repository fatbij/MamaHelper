package uk.co.mamahelper

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.Locale
import java.util.UUID

@Serializable
data class WordNode(
    val id: String,
    val label: String,
    val imagePath: String? = null,
    val children: List<WordNode> = emptyList()
)

data class BoardState(
    val roots: List<WordNode> = emptyList(),
    val path: List<String> = emptyList(),
    val editMode: Boolean = false,
    val typedText: String = "",
    val settingsOpen: Boolean = false,
    val linkedWordOptionsFile: Boolean = false,
    val saveError: String? = null
)

class WordRepository(private val app: Application) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val file = File(app.filesDir, "words.json")
    private val preferences = app.getSharedPreferences("word-options", Application.MODE_PRIVATE)
    private val linkedFile: Uri?
        get() = preferences.getString("linked-file", null)?.let(Uri::parse)

    fun load(): List<WordNode> {
        if (!file.exists()) {
            app.assets.open("words.json").use { input -> file.outputStream().use(input::copyTo) }
        }
        return json.decodeFromString(file.readText())
    }

    fun hasLinkedFile(): Boolean = linkedFile != null

    fun save(words: List<WordNode>): String? {
        file.writeText(json.encodeToString(words))
        val uri = linkedFile ?: return null
        return writeLinkedFile(uri, words)
    }

    fun linkFile(uri: Uri, words: List<WordNode>): String? {
        return try {
            app.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            preferences.edit().putString("linked-file", uri.toString()).apply()
            writeLinkedFile(uri, words)
        } catch (_: SecurityException) {
            "The app cannot write to the selected word-options file."
        }
    }

    private fun writeLinkedFile(uri: Uri, words: List<WordNode>): String? {
        return try {
            val output = app.contentResolver.openOutputStream(uri, "wt")
                ?: return "The selected word-options file cannot be opened."
            output.bufferedWriter().use { it.write(formatWordOptions(words)) }
            null
        } catch (_: FileNotFoundException) {
            "The selected word-options file is no longer available."
        } catch (_: SecurityException) {
            "Permission to update the selected word-options file was removed."
        } catch (_: IOException) {
            "The word-options file could not be updated."
        }
    }

    private fun formatWordOptions(words: List<WordNode>): String = buildString {
        fun appendNodes(nodes: List<WordNode>, depth: Int) {
            nodes.forEach { node ->
                if (depth == 0) {
                    appendLine(node.label)
                } else {
                    append("  ".repeat(depth - 1)).append("- ").appendLine(node.label)
                }
                appendNodes(node.children, depth + 1)
            }
        }
        appendNodes(words, 0)
    }
}

class TalkViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = WordRepository(application)
    private val _state = MutableStateFlow(
        BoardState(roots = repository.load(), linkedWordOptionsFile = repository.hasLinkedFile())
    )
    val state: StateFlow<BoardState> = _state.asStateFlow()
    private var lastTap = 0L

    fun acceptTap(): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastTap < 400) return false
        lastTap = now
        return true
    }

    fun currentNodes(): List<WordNode> = findChildren(_state.value.roots, _state.value.path)
    fun currentPathNodes(): List<WordNode> {
        val nodes = mutableListOf<WordNode>()
        var level = _state.value.roots
        _state.value.path.forEach { id ->
            level.firstOrNull { it.id == id }?.let { node -> nodes += node; level = node.children }
        }
        return nodes
    }

    fun open(node: WordNode) { _state.value = _state.value.copy(path = _state.value.path + node.id) }
    fun back() {
        _state.value = _state.value.copy(path = _state.value.path.dropLast(1))
    }
    fun home() { _state.value = _state.value.copy(path = emptyList(), typedText = "") }
    fun jump(index: Int) { _state.value = _state.value.copy(path = _state.value.path.take(index + 1)) }
    fun setTyped(text: String) { _state.value = _state.value.copy(typedText = text) }
    fun setEdit(enabled: Boolean) { _state.value = _state.value.copy(editMode = enabled) }
    fun setSettings(open: Boolean) { _state.value = _state.value.copy(settingsOpen = open) }
    fun linkWordOptionsFile(uri: Uri) {
        val state = _state.value
        val error = repository.linkFile(uri, state.roots)
        _state.value = state.copy(
            linkedWordOptionsFile = error == null,
            saveError = error
        )
    }

    fun add(label: String) = updateTree { children ->
        children + WordNode(UUID.randomUUID().toString(), label.trim(), children = emptyList())
    }
    fun addChild(parent: WordNode, label: String) = replace(_state.value.roots, parent.id) {
        it.copy(children = it.children + WordNode(UUID.randomUUID().toString(), label.trim()))
    }
    fun rename(node: WordNode, label: String) = replace(_state.value.roots, node.id) { it.copy(label = label.trim()) }
    fun delete(node: WordNode) = replace(_state.value.roots, node.id) { null }
    fun move(node: WordNode, direction: Int) {
        val children = currentNodes().toMutableList()
        val index = children.indexOfFirst { it.id == node.id }
        val target = index + direction
        if (index >= 0 && target in children.indices) {
            val item = children.removeAt(index)
            children.add(target, item)
            updateTree { children }
        }
    }

    private fun updateTree(transform: (List<WordNode>) -> List<WordNode>) {
        val state = _state.value
        val roots = if (state.path.isEmpty()) transform(state.roots) else replaceAtPath(state.roots, state.path, transform)
        _state.value = state.copy(roots = roots, saveError = repository.save(roots))
    }
    private fun replace(nodes: List<WordNode>, id: String, transform: (WordNode) -> WordNode?) {
        fun recurse(items: List<WordNode>): List<WordNode> = items.mapNotNull { item ->
            when {
                item.id == id -> transform(item)
                else -> item.copy(children = recurse(item.children))
            }
        }
        val roots = recurse(_state.value.roots)
        _state.value = _state.value.copy(roots = roots, saveError = repository.save(roots))
    }
    private fun replaceAtPath(nodes: List<WordNode>, path: List<String>, transform: (List<WordNode>) -> List<WordNode>): List<WordNode> {
        val id = path.first()
        return nodes.map { node ->
            if (node.id != id) node else if (path.size == 1) node.copy(children = transform(node.children))
            else node.copy(children = replaceAtPath(node.children, path.drop(1), transform))
        }
    }
    private fun findChildren(nodes: List<WordNode>, path: List<String>): List<WordNode> {
        if (path.isEmpty()) return nodes
        val node = nodes.firstOrNull { it.id == path.first() } ?: return emptyList()
        return findChildren(node.children, path.drop(1))
    }
}

class Speaker(app: Application) : TextToSpeech.OnInitListener {
    private val tts = TextToSpeech(app, this)
    private val prefs = app.getSharedPreferences("speech", Application.MODE_PRIVATE)
    private var ready = false
    var rate = prefs.getFloat("rate", 0.9f)
        private set
    // null means "Automatic": an installed male voice if there is one.
    var voiceName: String? = prefs.getString("voice", null)
        private set
    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (ready) {
            applyVoice()
            tts.setSpeechRate(rate)
        }
    }
    fun speak(text: String, urgent: Boolean = false) {
        if (!ready) return
        tts.setSpeechRate(if (urgent) 0.9f else rate)
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "talk-board")
    }
    fun updateRate(value: Float) {
        rate = value
        prefs.edit().putFloat("rate", value).apply()
    }
    fun updateVoice(name: String?) {
        voiceName = name
        prefs.edit().putString("voice", name).apply()
        if (ready) applyVoice()
    }
    /** Installed English voices that work offline: British first, then male first. */
    fun offlineVoices(): List<Voice> {
        if (!ready) return emptyList()
        return (try { tts.voices } catch (e: Exception) { null }).orEmpty()
            .filter {
                it.locale.language == "en" && !it.isNetworkConnectionRequired &&
                    !it.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
            }
            .sortedWith(compareBy<Voice>({ it.locale.country != "GB" }, { !isMale(it) }, { it.name }))
    }
    private fun applyVoice() {
        tts.language = Locale.UK
        val chosen = voiceName?.let { name -> offlineVoices().firstOrNull { it.name == name } }
        if (chosen != null && tts.setVoice(chosen) == TextToSpeech.SUCCESS) {
            tts.setPitch(1.0f)
        } else {
            useMaleVoice()
        }
    }
    // Android has no "gender" setting, so pick an installed offline voice whose
    // name marks it as male (Google's en-GB male voices are gbb, gbd and rjs).
    // If none is installed, lower the pitch of the default voice instead.
    private fun useMaleVoice() {
        val male = offlineVoices().firstOrNull(::isMale)
        if (male != null && tts.setVoice(male) == TextToSpeech.SUCCESS) {
            tts.setPitch(1.0f)
        } else {
            tts.setPitch(0.75f)
        }
    }
    fun shutdown() = tts.shutdown()

    companion object {
        private val maleIds = listOf("gbb", "gbd", "rjs")
        fun isMale(v: Voice): Boolean {
            val n = v.name.lowercase()
            return (n.contains("male") && !n.contains("female")) ||
                maleIds.any { n.contains("-x-$it") }
        }
        fun describe(v: Voice): String {
            val place = v.locale.getDisplayCountry(Locale.UK).ifEmpty { v.locale.getDisplayLanguage(Locale.UK) }
            val id = v.name.substringAfter("-x-", "").substringBefore("-").ifEmpty { v.name }
            return buildString {
                append(place).append(" · ").append(id)
                if (isMale(v)) append(" · male")
            }
        }
    }
}

class MainActivity : ComponentActivity() {
    private lateinit var speaker: Speaker
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        speaker = Speaker(application)
        setContent {
            MaterialTheme { TalkBoard(speaker) }
        }
    }
    override fun onDestroy() { speaker.shutdown(); super.onDestroy() }
}

@Composable
private fun TalkBoard(speaker: Speaker, viewModel: TalkViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    val wordOptionsPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let(viewModel::linkWordOptionsFile)
    }
    BackHandler(enabled = state.path.isNotEmpty()) { viewModel.back() }
    if (state.settingsOpen) {
        SettingsDialog(
            speaker = speaker,
            onClose = { viewModel.setSettings(false) },
            onLinkWordOptionsFile = {
                wordOptionsPicker.launch(arrayOf("text/plain", "application/json"))
            }
        )
    }
    Scaffold(
        topBar = {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .statusBarsPadding()
                    .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.End))
                    .padding(start = 12.dp, end = 4.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Breadcrumb(
                    nodes = viewModel.currentPathNodes(),
                    onHome = viewModel::home,
                    onJump = viewModel::jump,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { viewModel.setSettings(true) },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.Settings, "Open edit settings")
                }
            }
        },
        bottomBar = { BottomBar(speaker, viewModel) }
    ) { padding ->
        val current = viewModel.currentPathNodes().lastOrNull()
        if (current?.id == "letters") LetterBoard(
            text = state.typedText,
            onText = viewModel::setTyped,
            onSpeak = { speaker.speak(state.typedText) },
            modifier = Modifier.padding(padding)
        ) else WordGrid(
            nodes = viewModel.currentNodes(),
            state = state,
            // Speaking and opening share one tap guard, so a quick double tap on
            // "Open" cannot also say whichever word lands under the finger.
            onSpeak = { node -> if (viewModel.acceptTap()) speaker.speak(node.label) },
            onOpen = { node -> if (viewModel.acceptTap()) viewModel.open(node) },
            onRename = viewModel::rename,
            onDelete = viewModel::delete,
            onMove = viewModel::move,
            onAdd = viewModel::add,
            onAddChild = viewModel::addChild,
            modifier = Modifier.padding(padding)
        )
    }
}

@Composable
private fun WordGrid(
    nodes: List<WordNode>,
    state: BoardState,
    onSpeak: (WordNode) -> Unit,
    onOpen: (WordNode) -> Unit,
    onRename: (WordNode, String) -> Unit,
    onDelete: (WordNode) -> Unit,
    onMove: (WordNode, Int) -> Unit,
    onAdd: (String) -> Unit,
    onAddChild: (WordNode, String) -> Unit,
    modifier: Modifier
) {
    var adding by remember { mutableStateOf(false) }
    var childParent by remember { mutableStateOf<WordNode?>(null) }
    val configuration = LocalConfiguration.current
    val columns = when {
        configuration.screenWidthDp > configuration.screenHeightDp && configuration.screenWidthDp >= 700 -> 4
        configuration.screenWidthDp > configuration.screenHeightDp -> 3
        else -> 2
    }
    Column(modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(nodes, key = { it.id }) { node ->
                WordButton(
                    node = node,
                    editing = state.editMode,
                    shade = colourFor(state.path.firstOrNull() ?: node.id),
                    onSpeak = onSpeak,
                    onOpen = onOpen,
                    onRename = onRename,
                    onDelete = onDelete,
                    onMove = onMove,
                    onAddChild = { childParent = node }
                )
            }
            if (state.editMode) item {
                Button(onClick = { adding = true }, modifier = Modifier.size(168.dp)) {
                    Icon(Icons.Default.Add, "Add word"); Spacer(Modifier.width(4.dp)); Text("Add here")
                }
            }
        }
    }
    if (adding) WordDialog("Add word", "", { value -> onAdd(value); adding = false }, { adding = false })
    childParent?.let { parent ->
        WordDialog("Add inside ${parent.label}", "", { value ->
            onAddChild(parent, value)
            childParent = null
        }, { childParent = null })
    }
}

@Composable
private fun Breadcrumb(
    nodes: List<WordNode>,
    onHome: () -> Unit,
    onJump: (Int) -> Unit,
    modifier: Modifier
) {
    val scroll = rememberScrollState()
    // Keep the current section in view when the trail is wider than the screen.
    LaunchedEffect(nodes.size, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    val labels = listOf("Home") + nodes.map { it.label }
    val sectionColour = nodes.firstOrNull()?.let { colourFor(it.id) } ?: Color(0xFF37474F)
    Row(modifier.horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
        labels.forEachIndexed { index, label ->
            if (index > 0) Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = Color(0xFF78909C),
                modifier = Modifier.size(30.dp)
            )
            val current = index == labels.lastIndex
            val colour = if (index == 0) Color(0xFF37474F) else sectionColour
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (current) colour else Color.Transparent)
                    .clickable(enabled = !current) { if (index == 0) onHome() else onJump(index - 1) }
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(
                    label,
                    color = if (current) Color.White else colour,
                    fontSize = 22.sp,
                    fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun WordButton(
    node: WordNode,
    editing: Boolean,
    shade: Color,
    onSpeak: (WordNode) -> Unit,
    onOpen: (WordNode) -> Unit,
    onRename: (WordNode, String) -> Unit,
    onDelete: (WordNode) -> Unit,
    onMove: (WordNode, Int) -> Unit,
    onAddChild: () -> Unit
) {
    var renaming by remember { mutableStateOf(false) }
    var confirmingDelete by remember { mutableStateOf(false) }
    val opens = node.children.isNotEmpty()
    var fontSize by remember(node.label, editing, opens) { mutableFloatStateOf(30f) }
    val haptic = LocalHapticFeedback.current
    Card(
        modifier = Modifier.fillMaxWidth().height(128.dp),
        colors = CardDefaults.cardColors(containerColor = shade),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.weight(if (opens) 2f else 1f)
                        .fillMaxSize()
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSpeak(node)
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        node.label,
                        color = Color.White,
                        fontSize = fontSize.sp,
                        lineHeight = (fontSize + 4f).sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { result ->
                            // Phrases may use two lines; shrink only if the text still
                            // does not fit, or if a word would be split across lines.
                            if (fontSize > 14f && (result.hasVisualOverflow || splitsWord(node.label, result))) {
                                fontSize -= 2f
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (opens) Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.weight(1f).fillMaxSize()
                        .background(Color.Black.copy(alpha = .28f))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onOpen(node)
                        }
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.ChevronRight,
                            "Open ${node.label}",
                            tint = Color.White,
                            modifier = Modifier.size(54.dp)
                        )
                        Text("Open", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                }
            }
            if (editing) Row(
                modifier = Modifier.fillMaxWidth().height(36.dp).background(Color.Black.copy(alpha = .2f)),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { renaming = true }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Edit, "Rename ${node.label}", tint = Color.White, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onAddChild, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Add, "Add inside ${node.label}", tint = Color.White, modifier = Modifier.size(22.dp))
                }
                IconButton(onClick = { onMove(node, -1) }, modifier = Modifier.size(34.dp)) {
                    Text("Up", color = Color.White, fontSize = 11.sp)
                }
                IconButton(onClick = { onMove(node, 1) }, modifier = Modifier.size(34.dp)) {
                    Text("Down", color = Color.White, fontSize = 11.sp)
                }
                IconButton(onClick = { confirmingDelete = true }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Delete, "Delete ${node.label}", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
    if (renaming) WordDialog("Rename word", node.label, { value -> onRename(node, value); renaming = false }, { renaming = false })
    if (confirmingDelete) {
        val inside = countWords(node.children)
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            title = { Text("Delete \"${node.label}\"?") },
            text = {
                Text(
                    when (inside) {
                        0 -> "This cannot be undone."
                        1 -> "This also deletes the 1 word inside it. This cannot be undone."
                        else -> "This also deletes the $inside words inside it. This cannot be undone."
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = { onDelete(node); confirmingDelete = false }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmingDelete = false }) { Text("Cancel") } }
        )
    }
}

private fun countWords(nodes: List<WordNode>): Int = nodes.sumOf { 1 + countWords(it.children) }

/** True if a line break falls inside a word rather than at a space. */
private fun splitsWord(label: String, result: TextLayoutResult): Boolean =
    (0 until result.lineCount - 1).any { line ->
        val end = result.getLineEnd(line)
        end in 1 until label.length && label[end - 1] != ' ' && label[end] != ' '
    }

@Composable
private fun BottomBar(speaker: Speaker, viewModel: TalkViewModel) {
    Row(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        BottomButton("Yes", Color(0xFF197B30)) { speaker.speak("Yes") }
        BottomButton("No", Color(0xFFB3261E)) { speaker.speak("No") }
        BottomButton("Help", Color(0xFFFF0000)) { speaker.speak("Help Help", true) }
        BottomButton("Back", Color(0xFF37474F)) { viewModel.back() }
        BottomButton("Home", Color(0xFF37474F)) { viewModel.home() }
    }
}

@Composable
private fun RowScope.BottomButton(label: String, colour: Color, action: () -> Unit) {
    Button(
        onClick = action,
        colors = ButtonDefaults.buttonColors(containerColor = colour),
        contentPadding = PaddingValues(horizontal = 4.dp),
        modifier = Modifier.weight(1f).height(52.dp)
    ) {
        Text(
            label,
            fontSize = 16.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun LetterBoard(text: String, onText: (String) -> Unit, onSpeak: () -> Unit, modifier: Modifier) {
    val letterColour = Color(0xFF3A506B)
    val controlColour = Color(0xFF546E7A)
    Column(
        modifier.fillMaxSize().padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFFECEFF1))
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Text(
                when {
                    text.isEmpty() -> "Tap letters to spell"
                    text.length > 40 -> "…" + text.takeLast(40)
                    else -> text
                },
                color = if (text.isEmpty()) Color.Gray else Color.Black,
                fontSize = 34.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.weight(1f))
        // QWERTY layout, ten key-widths per row, kept to a comfortable width on tablets.
        Column(
            modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM").forEach { row ->
                val side = (10 - row.length) / 2f
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (side > 0) Spacer(Modifier.weight(side))
                    row.forEach { key ->
                        LetterKey(key.toString(), letterColour, 26.sp) { onText(text + key) }
                    }
                    if (side > 0) Spacer(Modifier.weight(side))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LetterKey("Clear", controlColour, 17.sp, width = 2f) { onText("") }
                LetterKey("Space", controlColour, 17.sp, width = 4f) { onText("$text ") }
                LetterKey("Delete", controlColour, 17.sp, width = 2f) { onText(text.dropLast(1)) }
                LetterKey("Speak", Color(0xFF197B30), 17.sp, width = 2f, action = onSpeak)
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun RowScope.LetterKey(
    label: String,
    colour: Color,
    fontSize: TextUnit,
    width: Float = 1f,
    action: () -> Unit
) {
    Button(
        onClick = action,
        colors = ButtonDefaults.buttonColors(containerColor = colour),
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(0.dp),
        modifier = Modifier.weight(width).height(56.dp)
    ) {
        // Shrink the label rather than cut it off on narrow screens or large font settings.
        var scale by remember(label) { mutableFloatStateOf(1f) }
        Text(
            label,
            fontSize = fontSize * scale,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            onTextLayout = { if (it.hasVisualOverflow && scale > 0.5f) scale -= 0.1f }
        )
    }
}

@Composable
private fun WordDialog(title: String, initial: String, confirm: (String) -> Unit, dismiss: () -> Unit) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value, { value = it }, label = { Text("Single word") }) },
        confirmButton = { TextButton(onClick = { if (value.trim().isNotEmpty() && !value.contains(" ")) confirm(value) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } }
    )
}

@Composable
private fun SettingsDialog(
    speaker: Speaker,
    onClose: () -> Unit,
    onLinkWordOptionsFile: () -> Unit,
    viewModel: TalkViewModel = viewModel()
) {
    var pin by remember { mutableStateOf("") }
    val state by viewModel.state.collectAsState()
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (state.editMode) "Edit mode" else "Unlock edit mode") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (!state.editMode) {
                    OutlinedTextField(pin, { pin = it.take(4) }, label = { Text("4-digit PIN") })
                } else {
                    Text("Add, rename, delete and reorder words on the board.")
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (state.linkedWordOptionsFile) {
                            "The linked word-options file updates after every edit."
                        } else {
                            "Link a word-options file to keep an editable copy up to date."
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = onLinkWordOptionsFile) {
                        Text(if (state.linkedWordOptionsFile) "Replace linked file" else "Link word-options file")
                    }
                    state.saveError?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, color = MaterialTheme.colorScheme.error)
                    }
                    Spacer(Modifier.height(16.dp))
                    SpeechSettings(speaker)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (!state.editMode && pin == "1234") viewModel.setEdit(true)
                if (state.editMode) viewModel.setEdit(false)
                onClose()
            }) { Text(if (state.editMode) "Finish editing" else "Unlock") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } }
    )
}

@Composable
private fun SpeechSettings(speaker: Speaker) {
    var rate by remember { mutableFloatStateOf(speaker.rate) }
    var selected by remember { mutableStateOf(speaker.voiceName) }
    val voices = remember { speaker.offlineVoices() }
    fun choose(name: String?) {
        selected = name
        speaker.updateVoice(name)
        speaker.speak("Hello, this is my voice")
    }
    Text("Speech", fontWeight = FontWeight.Bold, fontSize = 18.sp)
    Spacer(Modifier.height(4.dp))
    Text("Speed: " + String.format(Locale.UK, "%.1f", rate) + " (normal is 1.0)")
    Slider(
        value = rate,
        onValueChange = { rate = it },
        valueRange = 0.5f..1.5f,
        steps = 9,
        onValueChangeFinished = {
            speaker.updateRate(rate)
            speaker.speak("This is how fast I speak")
        }
    )
    Text("Voice")
    VoiceOption("Automatic (male if installed)", selected == null) { choose(null) }
    voices.forEach { voice ->
        VoiceOption(Speaker.describe(voice), selected == voice.name) { choose(voice.name) }
    }
    if (voices.isEmpty()) Text(
        "No offline English voices found. Install them in the tablet's text-to-speech settings.",
        fontSize = 13.sp
    )
}

@Composable
private fun VoiceOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(label)
    }
}

private fun colourFor(id: String): Color {
    val colour = when (id) {
        "family", "people" -> 0xFF6A4C93
        "pain", "body", "mouth" -> 0xFF9B2226
        "food", "drink" -> 0xFF9A5A00
        "feelings" -> 0xFF175B9B
        "toilet", "bed" -> 0xFF006D77
        "things", "places" -> 0xFF386641
        "needs", "questions", "help", "phrases" -> 0xFF3A506B
        "time" -> 0xFF264653
        else -> 0xFF3A506B
    }
    return Color(colour)
}
