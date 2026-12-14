package com.eslite.android.ui.browser

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.eslite.android.util.HighlightPalette
import com.eslite.android.util.HighlightTransformation
import com.eslite.android.util.Languages
import com.eslite.android.util.LineNumberTransformation
import com.eslite.android.util.SyntaxHighlighter
import java.io.File

/** 文本/代码编辑器：实时语法高亮 + 保存按钮，有未保存改动时提示 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextEditorScreen(
    state: EditorState,
    onContentChange: (String) -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
) {
    val darkTheme = isSystemInDarkTheme()
    val palette = if (darkTheme) HighlightPalette.DARK else HighlightPalette.LIGHT

    // 按扩展名选语言，构造高亮转换器（仅语言/主题变化时重建）
    val ext = remember(state.path) { File(state.path).extension }
    val langDef = remember(ext) { Languages.forExtension(ext) }
    val gutterColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    val transformation = remember(langDef, palette, gutterColor) {
        val highlight = HighlightTransformation(langDef?.let { SyntaxHighlighter(it, palette) })
        LineNumberTransformation(
            upstream = highlight,
            gutterColor = gutterColor,
        )
    }
    val langLabel = langDef?.label ?: "纯文本"

    Scaffold(
        topBar = {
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
                    IconButton(onClick = onSave, enabled = !state.isLoading && state.isDirty) {
                        Icon(Icons.Filled.Save, contentDescription = "保存")
                    }
                },
            )
        },
    ) { padding ->
        if (state.isLoading) {
            Box(
                Modifier.fillMaxSize().padding(padding),
                contentAlignment = androidx.compose.ui.Alignment.Center,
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
                BasicTextField(
                    value = state.content,
                    onValueChange = onContentChange,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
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
