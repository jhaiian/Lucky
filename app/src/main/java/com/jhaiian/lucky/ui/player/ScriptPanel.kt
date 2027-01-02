package com.jhaiian.lucky.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionDisabled
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jhaiian.lucky.R
import com.jhaiian.lucky.ui.components.LuckyActionButton
import com.jhaiian.lucky.ui.components.VerticalScrollbar
import com.jhaiian.lucky.ui.glass.insideGlass
import com.jhaiian.lucky.ui.home.formatDuration
import com.jhaiian.lucky.ui.settings.fold
import com.jhaiian.lucky.ui.theme.LocalLuckyColors
import kotlinx.coroutines.launch

private fun searchPattern(query: String): Regex? {
    val words = fold(query).text.split(' ').filter { it.isNotEmpty() }
    return if (words.isEmpty()) null else Regex(words.joinToString(" +") { Regex.escape(it) })
}

private fun highlighted(row: ScriptRow, pattern: Regex, style: SpanStyle): AnnotatedString = buildAnnotatedString {
    append(row.text)
    pattern.findAll(row.folded.text).forEach { match ->
        val last = row.folded.map[match.range.last]
        addStyle(style, row.folded.map[match.range.first], last + Character.charCount(row.text.codePointAt(last)))
    }
}

private suspend fun LazyListState.reveal(rows: List<ScriptRow>, key: String?) {
    val index = rows.indexOfFirst { it.key == key }
    if (index >= 0) animateScrollToItem(index, -layoutInfo.viewportSize.height / 3)
}

@Composable
internal fun ScriptPanel(
    script: SubtitleScript,
    current: ScriptRow?,
    repeating: Boolean,
    videoTime: (Long) -> Long,
    onLine: (ScriptRow) -> Unit,
    onRepeat: (ScriptRow) -> Unit,
    onScreenshot: ((ScriptRow) -> Unit)?,
    onMoment: (ScriptRow) -> Unit,
    onChooseSubtitles: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalLuckyColors.current
    val query = rememberTextFieldState()
    val typed = query.text.toString()
    val pattern = remember(typed) { searchPattern(typed) }
    var searching by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val searchLabel = stringResource(R.string.player_script_search)
    val rows = script.rows
    val searchShown = searching && rows.isNotEmpty()
    val typing = focused && searchShown
    SidePanelFrame(
        title = stringResource(R.string.player_script),
        onDismiss = onDismiss,
        actions = {
            if (rows.isNotEmpty()) {
                IconButton(
                    onClick = {
                        searching = !searching
                        focused = false
                        query.clearText()
                    },
                    modifier = Modifier.semantics { toggleableState = ToggleableState(searching) }
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = searchLabel, tint = if (searching) colors.primary else colors.secondaryText)
                }
            }
        },
        header = if (searchShown) {
            { ScriptSearchField(query, searchLabel, onFocused = { focused = it }) }
        } else {
            null
        },
        typing = typing
    ) { bottomInset ->
        Column(
            Modifier
                .weight(1f)
                .then(bottomInset)
                .imePadding()
        ) {
            val problem = script.problem
            when {
                problem != null -> ScriptNotice(stringResource(problem.messageRes), onChooseSubtitles)
                rows.isEmpty() -> ReadingStatus(script.progress, labelled = true)
                else -> {
                    if (script.reading) ReadingStatus(script.progress, labelled = false)
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        if (pattern != null) {
                            SearchResults(rows, pattern, typed, current, videoTime, onLine)
                        } else {
                            ScriptLines(rows, current, chosen = script.target != null, videoTime = videoTime, onLine = onLine)
                        }
                    }
                    if (!typing) {
                        HorizontalDivider(color = colors.divider)
                        LineControls(rows, current, repeating, onLine, onRepeat, onScreenshot, onMoment)
                    }
                }
            }
        }
    }
}

@Composable
private fun ScriptSearchField(state: TextFieldState, label: String, onFocused: (Boolean) -> Unit) {
    val colors = LocalLuckyColors.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(focused, windowFocused) {
        if (focused && windowFocused) keyboard?.show()
    }
    Row(
        Modifier
            .padding(start = 12.dp, end = 12.dp, top = 4.dp)
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(insideGlass(colors.surfaceVariant))
            .padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f)) {
            if (state.text.isEmpty()) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                state = state,
                lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                onKeyboardAction = KeyboardActionHandler { focusManager.clearFocus() },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .onFocusChanged {
                        if (it.isFocused != focused) {
                            focused = it.isFocused
                            onFocused(it.isFocused)
                        }
                    }
                    .semantics { contentDescription = label }
            )
        }
        if (state.text.isNotEmpty()) {
            IconButton(onClick = { state.clearText() }) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.search_clear), tint = colors.secondaryText)
            }
        }
    }
}

@Composable
private fun ReadingStatus(progress: Float, labelled: Boolean) {
    val colors = LocalLuckyColors.current
    val label = stringResource(R.string.player_script_reading)
    if (labelled) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.secondaryText,
            modifier = Modifier
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }
        )
    }
    LinearProgressIndicator(
        progress = { progress },
        color = colors.primary,
        trackColor = colors.primary.copy(alpha = 0.16f),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = label }
    )
}

@Composable
private fun ScriptNotice(message: String, onChooseSubtitles: () -> Unit) {
    val colors = LocalLuckyColors.current
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        Icon(Icons.Rounded.ClosedCaptionDisabled, contentDescription = null, tint = colors.secondaryText, modifier = Modifier.size(48.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.secondaryText,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .widthIn(max = 420.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }
        )
        LuckyActionButton(stringResource(R.string.player_script_choose), onClick = onChooseSubtitles, icon = Icons.Rounded.ClosedCaption)
    }
}

@Composable
private fun ScriptLines(rows: List<ScriptRow>, current: ScriptRow?, chosen: Boolean, videoTime: (Long) -> Long, onLine: (ScriptRow) -> Unit) {
    val colors = LocalLuckyColors.current
    val scope = rememberCoroutineScope()
    val currentKey = current?.key
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (rows.indexOfFirst { it.key == currentKey } - 1).coerceAtLeast(0))
    val dragged by list.interactionSource.collectIsDraggedAsState()
    var followed by remember { mutableStateOf(currentKey) }
    val away by remember(currentKey) {
        derivedStateOf {
            val shown = list.layoutInfo.visibleItemsInfo
            currentKey != null && shown.isNotEmpty() && shown.none { it.key == currentKey }
        }
    }
    LaunchedEffect(currentKey) {
        val following = chosen || followed == null || list.layoutInfo.visibleItemsInfo.any { it.key == followed }
        followed = currentKey
        if (following && !dragged) list.reveal(rows, currentKey)
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
            items(rows, key = { it.key }) { row ->
                LineRow(AnnotatedString(row.text), formatDuration(videoTime(row.startMs)), selected = row.key == currentKey) { onLine(row) }
            }
        }
        VerticalScrollbar(list, colors.primary)
        AnimatedVisibility(
            visible = away,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(12.dp)
        ) {
            LuckyActionButton(
                stringResource(R.string.player_script_current),
                onClick = { scope.launch { list.reveal(rows, currentKey) } },
                icon = Icons.Rounded.MyLocation,
                compact = true
            )
        }
    }
}

@Composable
private fun SearchResults(
    rows: List<ScriptRow>,
    pattern: Regex,
    query: String,
    current: ScriptRow?,
    videoTime: (Long) -> Long,
    onLine: (ScriptRow) -> Unit
) {
    val colors = LocalLuckyColors.current
    val matchStyle = SpanStyle(color = colors.primary, fontWeight = FontWeight.Bold)
    val found = remember(rows, pattern) { rows.filter { pattern.containsMatchIn(it.folded.text) } }
    val focusManager = LocalFocusManager.current
    val list = rememberLazyListState()
    LaunchedEffect(pattern) { list.scrollToItem(0) }
    if (found.isEmpty()) {
        Text(
            stringResource(R.string.search_no_results_message, query.trim()),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.secondaryText,
            modifier = Modifier
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }
        )
        return
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
            items(found, key = { it.key }) { row ->
                val text = remember(row, pattern, matchStyle) { highlighted(row, pattern, matchStyle) }
                LineRow(text, formatDuration(videoTime(row.startMs)), selected = row.key == current?.key) {
                    focusManager.clearFocus()
                    onLine(row)
                }
            }
        }
        VerticalScrollbar(list, colors.primary)
    }
}

@Composable
private fun LineRow(text: AnnotatedString, time: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalLuckyColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .background(if (selected) colors.primary.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .semantics { if (selected) this.selected = true }
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            time,
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            color = if (selected) colors.primary else colors.secondaryText,
            modifier = Modifier.widthIn(min = 52.dp)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) colors.primary else colors.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun LineControls(
    rows: List<ScriptRow>,
    current: ScriptRow?,
    repeating: Boolean,
    onLine: (ScriptRow) -> Unit,
    onRepeat: (ScriptRow) -> Unit,
    onScreenshot: ((ScriptRow) -> Unit)?,
    onMoment: (ScriptRow) -> Unit
) {
    val previous = remember(rows, current) { current?.let { now -> rows.lastOrNull { it.startMs < now.startMs } } }
    val next = remember(rows, current) { rows.firstOrNull { it.startMs > (current?.startMs ?: Long.MIN_VALUE) } }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        LineButton(Icons.Rounded.SkipPrevious, stringResource(R.string.player_script_previous), previous, onLine)
        LineButton(Icons.Rounded.RepeatOne, stringResource(R.string.player_script_repeat), current, onRepeat, active = repeating)
        LineButton(Icons.Rounded.SkipNext, stringResource(R.string.player_script_next), next, onLine)
        if (onScreenshot != null) {
            LineButton(Icons.Rounded.PhotoCamera, stringResource(R.string.player_script_screenshot), current, onScreenshot)
        }
        LineButton(Icons.Rounded.BookmarkAdd, stringResource(R.string.player_script_moment), current, onMoment)
    }
}

@Composable
private fun LineButton(icon: ImageVector, label: String, row: ScriptRow?, onClick: (ScriptRow) -> Unit, active: Boolean? = null) {
    val colors = LocalLuckyColors.current
    val tint = if (active == true) colors.primary else colors.onSurface
    IconButton(
        onClick = { row?.let(onClick) },
        enabled = row != null,
        modifier = Modifier.semantics { if (active != null) toggleableState = ToggleableState(active) }
    ) {
        Icon(icon, contentDescription = label, tint = if (row != null) tint else tint.copy(alpha = 0.38f))
    }
}
