package com.eslite.android.ui.browser

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eslite.android.util.FoldRegion
import com.eslite.android.util.HighlightPalette
import com.eslite.android.util.Languages
import com.eslite.android.util.SearchOptions
import com.eslite.android.util.TextMatch
import com.eslite.android.util.buildEditorTransformation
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

/** 一次布局的快照：把布局结果、当时的偏移映射和原文绑定，避免不同帧错位导致光标坐标越界 */
private data class CaretLayoutSnapshot(
    val layout: TextLayoutResult,
    val mapping: OffsetMapping,
    val originalText: String,
    val transformedLength: Int,
)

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
    onRename: () -> Unit,
    onClose: () -> Unit,
) {
    val darkTheme = isSystemInDarkTheme()
    val palette = if (darkTheme) HighlightPalette.DARK else HighlightPalette.LIGHT

    // 按扩展名选语言，构造高亮转换器（语言/主题/行号开关变化时重建）
    val ext = remember(state.path) { File(state.path).extension }
    val langDef = remember(ext) { Languages.forExtension(ext) }
    val gutterColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)

    // 使用 TextFieldValue 以控制光标（查找跳转、点击折叠占位行展开、只读模式光标位置）
    var fieldValue by remember(state.path) { mutableStateOf(TextFieldValue(state.content)) }
    var caretSnapshot by remember(state.path) { mutableStateOf<CaretLayoutSnapshot?>(null) }
    LaunchedEffect(state.content) {
        if (fieldValue.text != state.content) {
            // 文本换帧后旧布局与旧映射立即作废，等待新一帧 onTextLayout 再绘制光标
            caretSnapshot = null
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
    val searchFocusRequester = remember { FocusRequester() }
    val editorFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    // 默认只读，不唤起输入法；点击「编辑」后才进入可编辑并聚焦正文
    var editMode by remember(state.path) { mutableStateOf(false) }
    LaunchedEffect(searchOpen) {
        if (searchOpen) searchFocusRequester.requestFocus()
    }
    LaunchedEffect(editMode, state.path) {
        if (editMode) {
            editorFocusRequester.requestFocus()
        } else {
            focusManager.clearFocus()
            keyboardController?.hide()
        }
    }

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

    val searchColor = if (darkTheme) Color(0x44FFB300) else Color(0x44FFD54F)
    val currentSearchColor = if (darkTheme) Color(0x99FFB300) else Color(0x99FFA000)
    val placeholderStyle = SpanStyle(
        color = MaterialTheme.colorScheme.primary,
        fontFamily = FontFamily.Monospace,
        fontStyle = FontStyle.Italic,
    )

    // 测量「NN │ 」的实际宽度，作为软换行续行的悬挂缩进，保证行号与正文不重叠
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val editorTextStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
    val lineDigits = maxOf(1, (state.content.count { it == '\n' } + 1).toString().length)
    val gutterSample = "8".repeat(lineDigits) + " │ "
    val gutterIndent: TextUnit = with(density) {
        val widthPx = textMeasurer.measure(AnnotatedString(gutterSample), style = editorTextStyle).size.width
        (widthPx / density.density).sp
    }
    val restLineIndent = if (showLineNumbers && wrapLines) gutterIndent else 0.sp

    // 变换链：语法高亮 → 搜索命中 → 行号 → 折叠
    val transformation = remember(
        langDef, palette, gutterColor, showLineNumbers, restLineIndent,
        matches, safeMatchIndex, searchColor, currentSearchColor,
        activeFolded, placeholderStyle,
    ) {
        buildEditorTransformation(
            lang = langDef,
            palette = palette,
            matches = matches,
            searchColor = searchColor,
            currentMatchColor = currentSearchColor,
            currentMatchIndex = safeMatchIndex,
            gutterColor = gutterColor,
            showLineNumbers = showLineNumbers,
            restLineIndent = restLineIndent,
            folded = activeFolded,
            placeholderStyle = placeholderStyle,
        )
    }
    val langLabel = langDef?.label ?: "纯文本"

    // 顶栏实时显示光标所在行列，只读模式也能明确看到当前位置
    val caretOffset = fieldValue.selection.start.coerceIn(0, fieldValue.text.length)
    val caretLine = lineIndexOf(fieldValue.text, caretOffset) + 1
    val caretCol = caretOffset - lineStartOf(fieldValue.text, caretLine - 1) + 1
    val statusText = buildString {
        append(
            when {
                state.isDirty -> "$langLabel · 有未保存的更改"
                editMode -> "$langLabel · 编辑中"
                else -> "$langLabel · 只读"
            }
        )
        append(" · 第 $caretLine 行, 第 $caretCol 列")
    }

    var showMenu by remember { mutableStateOf(false) }
    val horizontalScroll = rememberScrollState()
    val verticalScroll = rememberScrollState()
    val lineHeightPx = with(density) { editorTextStyle.lineHeight.toPx() }
    val contentPaddingPx = with(density) { 14.dp.toPx() }

    // 搜索时把当前匹配行滚入可视区（不依赖聚焦正文，避免弹键盘）
    LaunchedEffect(safeMatchIndex, matches) {
        if (!searchOpen || matches.isEmpty()) return@LaunchedEffect
        val targetLine = lineIndexOf(state.content, matches[safeMatchIndex].start)
        val targetY = (targetLine * lineHeightPx + contentPaddingPx).toInt().coerceAtLeast(0)
        verticalScroll.animateScrollTo(targetY)
    }

    fun jumpToMatch(delta: Int) {
        if (matches.isEmpty()) return
        val next = (safeMatchIndex + delta + matches.size) % matches.size
        matchIndex = next
        val m = matches[next]
        fieldValue = fieldValue.copy(selection = TextRange(m.start, m.end))
        // 收起输入法，不请求编辑器焦点：用更醒目的命中底色指示当前项
        keyboardController?.hide()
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
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Column {
                        // 第一行：返回 + 文件名独占全宽，避免被右侧图标挤掉
                        Row(
                            Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(onClick = onClose) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                            }
                            Text(
                                File(state.path).name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(12.dp))
                        }
                        // 第二行：状态与操作图标各自占据一条，状态不换行
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                statusText,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (state.isDirty) Color(0xFFFFCDD2)
                                else MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { editMode = !editMode }) {
                                Icon(
                                    if (editMode) Icons.Filled.Done else Icons.Filled.Edit,
                                    contentDescription = if (editMode) "完成编辑" else "进入编辑模式",
                                )
                            }
                            IconButton(onClick = { searchOpen = !searchOpen }) {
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
                                    text = { Text("重命名当前文件") },
                                    leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                                    onClick = { onRename(); showMenu = false },
                                )
                                DropdownMenuItem(
                                    text = { Text("打开方式…") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                                    onClick = { onOpenWith(); showMenu = false },
                                )
                            }
                        }
                    }
                }
            }

            if (searchOpen) {
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = query,
                                    onValueChange = { query = it },
                                    placeholder = { Text("查找", style = MaterialTheme.typography.bodySmall) },
                                    modifier = Modifier.weight(1f).focusRequester(searchFocusRequester),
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
                                if (editMode) {
                                    IconButton(onClick = { showReplace = !showReplace }) {
                                        Icon(Icons.Filled.FindReplace, "替换选项")
                                    }
                                }
                                IconButton(onClick = { searchOpen = false }) {
                                    Icon(Icons.Filled.Close, "关闭查找")
                                }
                            }
                            if (showReplace && editMode) {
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
                // 外层纵向滚动支持长文本；wrapLines=false 时内层横向滚动并给无界宽度，长行不换行
                Box(Modifier.fillMaxSize().verticalScroll(verticalScroll)) {
                    Box(
                        modifier = Modifier.then(
                            if (!wrapLines) Modifier.horizontalScroll(horizontalScroll) else Modifier
                        ),
                    ) {
                        BasicTextField(
                            value = fieldValue,
                            readOnly = !editMode,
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
                                .padding(14.dp)
                                .focusRequester(editorFocusRequester),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            visualTransformation = transformation,
                            onTextLayout = { result ->
                                // 捕获与本次布局同源的映射和原文；只对同一次文本快照绘制光标
                                val mapping = transformation.mappingFor(fieldValue.text)
                                caretSnapshot = if (mapping != null) {
                                    CaretLayoutSnapshot(
                                        layout = result,
                                        mapping = mapping,
                                        originalText = fieldValue.text,
                                        transformedLength = result.layoutInput.text.length,
                                    )
                                } else null
                            },
                            decorationBox = { innerTextField ->
                                Box {
                                    if (state.content.isEmpty()) {
                                        Text(
                                            "文件内容",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    innerTextField()
                                    // 只读模式不绘制系统光标，按变换后坐标自绘光标以指示当前位置
                                    val snap = caretSnapshot
                                    if (!editMode && snap != null &&
                                        snap.originalText == fieldValue.text &&
                                        snap.transformedLength > 0 && fieldValue.selection.collapsed
                                    ) {
                                        val cursor = snap.mapping.originalToTransformed(
                                            fieldValue.selection.start.coerceIn(0, fieldValue.text.length)
                                        ).coerceIn(0, snap.transformedLength)
                                        val rect = snap.layout.getCursorRect(cursor)
                                        val cursorColor = MaterialTheme.colorScheme.primary
                                        Canvas(Modifier.matchParentSize()) {
                                            drawLine(
                                                color = cursorColor,
                                                start = Offset(rect.left, rect.top),
                                                end = Offset(rect.left, rect.bottom),
                                                strokeWidth = 2.dp.toPx(),
                                            )
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
