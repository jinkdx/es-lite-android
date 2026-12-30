package com.eslite.android.ui.browser

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.eslite.android.util.FoldRegion
import com.eslite.android.util.FoldTransformation
import com.eslite.android.util.HighlightPalette
import com.eslite.android.util.HighlightTransformation
import com.eslite.android.util.Languages
import com.eslite.android.util.LineNumberTransformation
import com.eslite.android.util.SearchHighlightTransformation
import com.eslite.android.util.SearchOptions
import com.eslite.android.util.SyntaxHighlighter
import com.eslite.android.util.TextMatch
import com.eslite.android.util.computeFoldRegions
import com.eslite.android.util.findMatches
import com.eslite.android.util.replaceAllMatches
import com.eslite.android.util.replaceMatch
import java.io.File

private fun lineIndexOf(text: String, offset: Int): Int {
    var line = 0
    val end = offset.coerceIn(0, text.length)
    for (i in 0 until end) if (text[i] == '\n') line++
    return line
}

private fun lineStartOf(text: String, line: Int): Int {
    if (line <= 0) return 0
    var current = 0
    for (i in text.indices) {
        if (text[i] == '\n') {
            current++
            if (current == line) return i + 1
        }
    }
    return text.length
}

/** 文本/代码编辑器：语法高亮 + 行号/换行开关 + 查找替换 + 代码折叠 + 保存 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextEditorScreen(
    state: EditorState,
    showLineNumbers: Boolean,
    wrapLines: Boolean,
    onToggleLineNumbers: () -> Unit,
    onToggleWrapLines: () -> Unit,
    onOpenWith: () -> Unit,
    onContentChange: (String) -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
) {
    val darkTheme = isSystemInDarkTheme()
    val palette = if (darkTheme) HighlightPalette.DARK else HighlightPalette.LIGHT

    // 按扩展名选语言，构造高亮转换器（语言/主题/行号开关变化时重建）
    val ext = remember(state.path) { File(state.path).extension }
    val langDef = remember(ext) { Languages.forExtension(ext) }
    val gutterColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)

    // 使用 TextFieldValue 以控制光标（查找跳转、点击折叠占位行展开）
    var fieldValue by remember(state.path) { mutableStateOf(TextFieldValue(state.content)) }
    LaunchedEffect(state.content) {
        if (fieldValue.text != state.content) {
            fieldValue = fieldValue.copy(
                text = state.content,
                selection = TextRange(
                    fieldValue.selection.start.coerceIn(0, state.content.length),
                    fieldValue.selection.end.coerceIn(0, state.content.length),
                ),
            )
        }
    }

    // 查找 / 替换状态
    var searchOpen by remember(state.path) { mutableStateOf(false) }
    var showReplace by remember(state.path) { mutableStateOf(false) }
    var query by remember(state.path) { mutableStateOf("") }
    var replacement by remember(state.path) { mutableStateOf("") }
    var caseSensitive by remember(state.path) { mutableStateOf(false) }
    var wholeWord by remember(state.path) { mutableStateOf(false) }
    var matchIndex by remember(state.path) { mutableStateOf(0) }
    val focusRequester = remember { FocusRequester() }

    val options = SearchOptions(query, caseSensitive, wholeWord)
    val matches: List<TextMatch> = remember(state.content, options) {
        findMatches(state.content, options)
    }
    LaunchedEffect(query, caseSensitive, wholeWord) { matchIndex = 0 }
    val safeMatchIndex = if (matches.isEmpty()) 0 else matchIndex.coerceIn(0, matches.lastIndex)

    // 代码折叠状态：记录被折叠块的标题行号
    var foldedStarts by remember(state.path) { mutableStateOf(setOf<Int>()) }
    val foldRegions: List<FoldRegion> = remember(state.content, ext) {
        computeFoldRegions(state.content, ext)
    }
    val activeFolded: List<FoldRegion> = remember(foldRegions, foldedStarts) {
        val byStart = foldRegions.associateBy { it.startLine }
        foldedStarts.mapNotNull { byStart[it] }
    }

    val searchColor = if (darkTheme) androidx.compose.ui.graphics.Color(0x77FFB300)
    else androidx.compose.ui.graphics.Color(0x66FFD54F)
    val placeholderStyle = SpanStyle(
        color = MaterialTheme.colorScheme.primary,
        fontFamily = FontFamily.Monospace,
        fontStyle = FontStyle.Italic,
    )

    // 变换链：语法高亮 → 搜索命中 → 行号 → 折叠
    val transformation = remember(
        langDef, palette, gutterColor, showLineNumbers,
        matches, searchColor, activeFolded, placeholderStyle,
    ) {
        val highlight = HighlightTransformation(langDef?.let { SyntaxHighlighter(it, palette) })
        val withSearch = SearchHighlightTransformation(matches, searchColor)
        val base = if (showLineNumbers) {
            LineNumberTransformation(upstream = withSearch, gutterColor = gutterColor)
        } else {
            withSearch
        }
        if (activeFolded.isEmpty()) {
            base
        } else {
            FoldTransformation(
                upstream = base,
                folded = activeFolded,
                placeholderStyle = placeholderStyle,
                includeLineNumbers = showLineNumbers,
            )
        }
    }
    val langLabel = langDef?.label ?: "纯文本"

    var showMenu by remember { mutableStateOf(false) }
    val horizontalScroll = rememberScrollState()

    fun jumpToMatch(delta: Int) {
        if (matches.isEmpty()) return
        val next = (safeMatchIndex + delta + matches.size) % matches.size
        matchIndex = next
        val m = matches[next]
        fieldValue = fieldValue.copy(selection = TextRange(m.start, m.end))
        focusRequester.requestFocus()
    }

    fun replaceCurrent() {
        val m = matches.getOrNull(safeMatchIndex) ?: return
        val nextText = replaceMatch(state.content, m, replacement)
        onContentChange(nextText)
        fieldValue = TextFieldValue(nextText, TextRange(m.start + replacement.length))
    }

    fun replaceAll() {
        if (matches.isEmpty()) return
        val nextText = replaceAllMatches(state.content, matches, replacement)
        onContentChange(nextText)
        fieldValue = TextFieldValue(nextText)
    }

    fun toggleFoldAtCursor() {
        val cursorLine = lineIndexOf(fieldValue.text, fieldValue.selection.start)
        val hit = activeFolded.firstOrNull { it.containsLine(cursorLine) }
        if (hit != null) {
            foldedStarts = foldedStarts - hit.startLine
            return
        }
        val target = foldRegions.firstOrNull { it.containsLine(cursorLine) }
            ?: foldRegions.firstOrNull { it.startLine > cursorLine }
        if (target != null) {
            foldedStarts = foldedStarts + target.startLine
            fieldValue = fieldValue.copy(selection = TextRange(lineStartOf(fieldValue.text, target.startLine)))
        }
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text(File(state.path).name, maxLines = 1)
                            Text(
                                if (state.isDirty) "$langLabel · 有未保存的更改"
                                else "$langLabel · 已保存",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (state.isDirty) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            searchOpen = !searchOpen
                            if (searchOpen) focusRequester.requestFocus()
                        }) {
                            Icon(Icons.Filled.Search, contentDescription = "查找替换")
                        }
                        IconButton(onClick = onSave, enabled = !state.isLoading && state.isDirty) {
                            Icon(Icons.Filled.Save, contentDescription = "保存")
                        }
                        Box {
                            IconButton(onClick = { showMenu = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "更多")
                            }
                            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("显示行号") },
                                    leadingIcon = {
                                        Checkbox(checked = showLineNumbers, onCheckedChange = null)
                                    },
                                    onClick = { onToggleLineNumbers(); showMenu = false },
                                )
                                DropdownMenuItem(
                                    text = { Text("自动换行") },
                                    leadingIcon = {
                                        Checkbox(checked = wrapLines, onCheckedChange = null)
                                    },
                                    onClick = { onToggleWrapLines(); showMenu = false },
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("查找 / 替换") },
                                    leadingIcon = { Icon(Icons.Filled.FindReplace, contentDescription = null) },
                                    onClick = {
                                        searchOpen = true
                                        showMenu = false
                                        focusRequester.requestFocus()
                                    },
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(if (activeFolded.isNotEmpty()) "展开当前块" else "折叠当前块") },
                                    leadingIcon = {
                                        Icon(
                                            if (activeFolded.isNotEmpty()) Icons.Filled.UnfoldMore
                                            else Icons.Filled.UnfoldLess,
                                            contentDescription = null,
                                        )
                                    },
                                    enabled = foldRegions.isNotEmpty(),
                                    onClick = { toggleFoldAtCursor(); showMenu = false },
                                )
                                DropdownMenuItem(
                                    text = { Text("折叠全部") },
                                    enabled = foldRegions.isNotEmpty(),
                                    onClick = {
                                        foldedStarts = foldRegions.map { it.startLine }.toSet()
                                        showMenu = false
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("展开全部") },
                                    enabled = activeFolded.isNotEmpty(),
                                    onClick = { foldedStarts = emptySet(); showMenu = false },
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("打开方式…") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                                    onClick = { onOpenWith(); showMenu = false },
                                )
                            }
                        }
                    },
                )

                if (searchOpen) {
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = query,
                                    onValueChange = { query = it },
                                    placeholder = { Text("查找", style = MaterialTheme.typography.bodySmall) },
                                    modifier = Modifier.weight(1f).focusRequester(focusRequester),
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodySmall,
                                )
                                Text(
                                    if (matches.isEmpty()) "0/0"
                                    else "${safeMatchIndex + 1}/${matches.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                                IconButton(onClick = { jumpToMatch(-1) }, enabled = matches.isNotEmpty()) {
                                    Icon(Icons.Filled.KeyboardArrowUp, "上一处")
                                }
                                IconButton(onClick = { jumpToMatch(1) }, enabled = matches.isNotEmpty()) {
                                    Icon(Icons.Filled.KeyboardArrowDown, "下一处")
                                }
                                IconButton(onClick = { caseSensitive = !caseSensitive }) {
                                    Text(
                                        "Aa",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (caseSensitive) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { wholeWord = !wholeWord }) {
                                    Text(
                                        "ab",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (wholeWord) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { showReplace = !showReplace }) {
                                    Icon(Icons.Filled.FindReplace, "替换选项")
                                }
                                IconButton(onClick = { searchOpen = false }) {
                                    Icon(Icons.Filled.Close, "关闭查找")
                                }
                            }
                            if (showReplace) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = replacement,
                                        onValueChange = { replacement = it },
                                        placeholder = { Text("替换为", style = MaterialTheme.typography.bodySmall) },
                                        modifier = Modifier.weight(1f),
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodySmall,
                                    )
                                    TextButton(onClick = { replaceCurrent() }, enabled = matches.isNotEmpty()) {
                                        Text("替换")
                                    }
                                    TextButton(onClick = { replaceAll() }, enabled = matches.isNotEmpty()) {
                                        Text("全部替换")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        if (state.isLoading) {
            Box(
                Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(12.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                shape = MaterialTheme.shapes.medium,
            ) {
                // wrapLines=false 时放进横向滚动容器并给无界宽度约束，使长行不换行、可左右滚动
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (!wrapLines) Modifier.horizontalScroll(horizontalScroll) else Modifier),
                ) {
                    BasicTextField(
                        value = fieldValue,
                        onValueChange = { next ->
                            // 点击折叠占位行时，光标映射到标题行首 → 自动展开该块
                            val cursorLine = lineIndexOf(next.text, next.selection.start)
                            val hit = activeFolded.firstOrNull { it.startLine == cursorLine }
                            if (hit != null) {
                                foldedStarts = foldedStarts - hit.startLine
                                fieldValue = next.copy(
                                    selection = TextRange(lineStartOf(next.text, hit.startLine))
                                )
                                return@BasicTextField
                            }
                            fieldValue = next
                            if (next.text != state.content) onContentChange(next.text)
                        },
                        modifier = Modifier
                            .then(if (wrapLines) Modifier.fillMaxSize() else Modifier.fillMaxHeight())
                            .padding(14.dp)
                            .focusRequester(focusRequester),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        visualTransformation = transformation,
                        decorationBox = { innerTextField ->
                            if (state.content.isEmpty()) {
                                Text(
                                    "文件内容",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            innerTextField()
                        },
                    )
                }
            }
        }
    }
}
