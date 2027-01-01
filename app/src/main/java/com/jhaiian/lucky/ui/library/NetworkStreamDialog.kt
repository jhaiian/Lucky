package com.jhaiian.lucky.ui.library

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jhaiian.lucky.R
import com.jhaiian.lucky.data.NetworkStream
import com.jhaiian.lucky.data.NetworkStreams
import com.jhaiian.lucky.torrent.TorrentLinks
import com.jhaiian.lucky.ui.components.DialogButtonRole
import com.jhaiian.lucky.ui.components.DialogCard
import com.jhaiian.lucky.ui.components.LuckyDialog
import com.jhaiian.lucky.ui.components.LuckyIconButton
import com.jhaiian.lucky.ui.components.LuckyTextButton
import com.jhaiian.lucky.ui.glass.insideGlass
import com.jhaiian.lucky.ui.settings.DialogActions
import com.jhaiian.lucky.ui.theme.LocalLuckyColors
import kotlinx.coroutines.delay

private const val RECENT_SHOWN = 8

private fun clipboardText(context: Context): String? = runCatching {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return null
    val clip = clipboard.primaryClip?.takeIf { it.itemCount > 0 } ?: return null
    clip.getItemAt(0).coerceToText(context)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
}.getOrNull()

private fun String.orNullIfBlank(): String? = trim().takeIf { it.isNotEmpty() }

@Composable
fun NetworkStreamDialog(visible: Boolean, onDismiss: () -> Unit, onPlay: (NetworkStream) -> Unit, onTorrent: (Uri) -> Unit) {
    LuckyDialog(visible = visible, onDismiss = onDismiss) {
        val context = LocalContext.current
        val colors = LocalLuckyColors.current
        val recent by NetworkStreams.recent(context).collectAsState()
        val link = rememberTextFieldState()
        val userAgent = rememberTextFieldState()
        val referer = rememberTextFieldState()
        val headers = rememberTextFieldState()
        var showOptions by rememberSaveable { mutableStateOf(false) }
        val linkText = link.text.toString()
        var attemptedFor by remember { mutableStateOf<String?>(null) }
        val normalized = remember(linkText) { NetworkStreams.normalize(linkText) }
        val magnet = remember(linkText) { TorrentLinks.findMagnet(linkText) }
        val invalid = attemptedFor == linkText && linkText.isNotBlank() && normalized == null && magnet == null
        val torrentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked -> picked?.let(onTorrent) }
        val focus = remember { FocusRequester() }
        val chevron by animateFloatAsState(if (showOptions) 180f else 0f, label = "chevron")
        LaunchedEffect(Unit) {
            delay(150)
            focus.requestFocus()
        }
        val submit: () -> Unit = {
            attemptedFor = linkText
            val target = normalized
            if (magnet != null) {
                onTorrent(Uri.parse(magnet))
            } else if (target != null) {
                val saved = recent.firstOrNull { it.url == target }
                onPlay(
                    NetworkStream(
                        url = target,
                        title = saved?.title ?: NetworkStreams.titleFor(target),
                        userAgent = userAgent.text.toString().orNullIfBlank(),
                        referer = referer.text.toString().orNullIfBlank(),
                        headers = headers.text.toString().orNullIfBlank()
                    )
                )
            }
        }
        DialogCard(
            icon = Icons.Rounded.Link,
            title = stringResource(R.string.stream_dialog_title),
            onClose = onDismiss,
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.ime))
                .padding(vertical = 16.dp)
        ) {
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(top = 14.dp)
            ) {
                StreamField(
                    label = stringResource(R.string.stream_url_label),
                    error = invalid,
                    trailing = {
                        LuckyIconButton(
                            onClick = {
                                val pasted = clipboardText(context) ?: return@LuckyIconButton
                                link.setTextAndPlaceCursorAtEnd(pasted)
                                attemptedFor = null
                            }
                        ) {
                            Icon(
                                Icons.Rounded.ContentPaste,
                                contentDescription = stringResource(R.string.stream_paste),
                                tint = colors.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                ) {
                    BasicTextField(
                        state = link,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                        cursorBrush = SolidColor(colors.primary),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                        onKeyboardAction = KeyboardActionHandler { submit() },
                        decorator = TextFieldDecorator { inner -> FieldPlaceholder(linkText.isEmpty(), stringResource(R.string.stream_url_hint), inner) },
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 14.dp)
                            .focusRequester(focus)
                    )
                }
                Text(
                    stringResource(if (invalid) R.string.stream_invalid_url else R.string.stream_formats_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (invalid) colors.colorError else colors.secondaryText,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp)
                )
                TorrentFileRow(onClick = { torrentPicker.launch(arrayOf("*/*")) })
                Row(
                    Modifier
                        .padding(horizontal = 10.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { showOptions = !showOptions }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
                    Column(
                        Modifier
                            .weight(1f)
                            .padding(start = 14.dp, end = 8.dp)
                    ) {
                        Text(
                            stringResource(R.string.stream_options_title),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface
                        )
                        Text(
                            stringResource(R.string.stream_options_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.secondaryText
                        )
                    }
                    Icon(
                        Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = colors.secondaryText,
                        modifier = Modifier.rotate(chevron)
                    )
                }
                AnimatedVisibility(
                    visible = showOptions,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column {
                        StreamField(label = stringResource(R.string.stream_user_agent_label)) {
                            OptionText(
                                state = userAgent,
                                placeholder = NetworkStreams.defaultUserAgent()
                            )
                        }
                        StreamField(label = stringResource(R.string.stream_referer_label)) {
                            OptionText(
                                state = referer,
                                placeholder = stringResource(R.string.stream_referer_hint),
                                keyboardType = KeyboardType.Uri
                            )
                        }
                        StreamField(label = stringResource(R.string.stream_headers_label)) {
                            OptionText(
                                state = headers,
                                placeholder = stringResource(R.string.stream_headers_hint),
                                singleLine = false
                            )
                        }
                    }
                }
                if (recent.isNotEmpty()) {
                    Row(
                        Modifier.padding(start = 24.dp, end = 10.dp, top = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.stream_recent_title),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primary,
                            modifier = Modifier.weight(1f)
                        )
                        LuckyTextButton(
                            label = stringResource(R.string.stream_recent_clear),
                            onClick = { NetworkStreams.clear(context) },
                            role = DialogButtonRole.SECONDARY
                        )
                    }
                    recent.take(RECENT_SHOWN).forEach { stream ->
                        RecentStreamRow(
                            stream = stream,
                            onClick = { if (TorrentLinks.isTorrent(stream.url)) onTorrent(Uri.parse(stream.url)) else onPlay(stream) },
                            onRemove = { NetworkStreams.remove(context, stream.url) }
                        )
                    }
                }
            }
            DialogActions {
                LuckyTextButton(
                    label = stringResource(R.string.settings_action_cancel),
                    onClick = onDismiss,
                    role = DialogButtonRole.SECONDARY
                )
                LuckyTextButton(
                    label = stringResource(R.string.stream_play),
                    onClick = submit,
                    enabled = linkText.isNotBlank()
                )
            }
        }
    }
}

@Composable
private fun TorrentFileRow(onClick: () -> Unit) {
    val colors = LocalLuckyColors.current
    Row(
        Modifier
            .padding(start = 10.dp, end = 10.dp, top = 12.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.FileOpen, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
        Text(
            stringResource(R.string.torrent_open_file),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = colors.onSurface,
            modifier = Modifier.padding(start = 14.dp)
        )
    }
}

@Composable
internal fun StreamField(
    label: String,
    error: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable RowScope.() -> Unit
) {
    val colors = LocalLuckyColors.current
    Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (error) colors.colorError else colors.secondaryText,
            modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)
        )
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(if (error) colors.colorError.copy(alpha = 0.12f) else insideGlass(colors.surfaceVariant))
                .padding(start = 14.dp, end = if (trailing != null) 2.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            content()
            trailing?.invoke()
        }
    }
}

@Composable
private fun FieldPlaceholder(empty: Boolean, placeholder: String, inner: @Composable () -> Unit) {
    val colors = LocalLuckyColors.current
    Box {
        if (empty) {
            Text(
                placeholder,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.secondaryText.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        inner()
    }
}

@Composable
private fun RowScope.OptionText(
    state: TextFieldState,
    placeholder: String,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    val colors = LocalLuckyColors.current
    BasicTextField(
        state = state,
        lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(minHeightInLines = 3),
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = if (singleLine) ImeAction.Next else ImeAction.Default,
            autoCorrectEnabled = false
        ),
        decorator = TextFieldDecorator { inner -> FieldPlaceholder(state.text.isEmpty(), placeholder, inner) },
        modifier = Modifier
            .weight(1f)
            .heightIn(min = 24.dp)
            .padding(vertical = 12.dp)
    )
}

@Composable
private fun RecentStreamRow(stream: NetworkStream, onClick: () -> Unit, onRemove: () -> Unit) {
    val colors = LocalLuckyColors.current
    Row(
        Modifier
            .padding(horizontal = 10.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (stream.hasOptions) Icons.Rounded.Tune else Icons.Rounded.History,
            contentDescription = null,
            tint = colors.secondaryText,
            modifier = Modifier.size(20.dp)
        )
        Column(
            Modifier
                .weight(1f)
                .padding(start = 14.dp, end = 4.dp)
        ) {
            Text(
                stream.title ?: NetworkStreams.titleFor(stream.url),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (TorrentLinks.isTorrent(stream.url)) stringResource(R.string.stream_recent_torrent) else stream.url.substringAfter("://"),
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        LuckyIconButton(onClick = onRemove) {
            Icon(
                Icons.Rounded.Close,
                contentDescription = stringResource(R.string.stream_recent_remove),
                tint = colors.secondaryText,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
