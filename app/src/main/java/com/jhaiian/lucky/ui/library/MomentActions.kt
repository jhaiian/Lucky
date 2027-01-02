package com.jhaiian.lucky.ui.library

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.jhaiian.lucky.R
import com.jhaiian.lucky.data.Moment
import com.jhaiian.lucky.data.Moments
import com.jhaiian.lucky.ui.components.DialogButtonRole
import com.jhaiian.lucky.ui.components.DialogCard
import com.jhaiian.lucky.ui.components.LuckyDialog
import com.jhaiian.lucky.ui.components.LuckyTextButton
import com.jhaiian.lucky.ui.components.rememberHaptics
import com.jhaiian.lucky.ui.glass.insideGlass
import com.jhaiian.lucky.ui.home.formatDuration
import com.jhaiian.lucky.ui.settings.DialogActions
import com.jhaiian.lucky.ui.theme.LocalLuckyColors
import kotlinx.coroutines.delay

private enum class MomentStage { MENU, NOTE, DELETE }

internal fun momentTiles(moments: List<Moment>): List<LibraryTile> {
    val now = System.currentTimeMillis()
    return moments.map { moment ->
        val subtitle = if (moment.note.isEmpty()) {
            DateUtils.getRelativeTimeSpanString(moment.createdAt, now, DateUtils.MINUTE_IN_MILLIS).toString()
        } else {
            moment.title
        }
        val time = formatDuration(moment.positionMs)
        LibraryTile(
            id = moment.id,
            title = moment.heading,
            listSubtitle = subtitle,
            gridSubtitle = subtitle,
            thumbUri = moment.thumbnail,
            icon = Icons.Rounded.Bookmark,
            progress = 0f,
            meta = time,
            chips = emptyList(),
            badge = time
        )
    }
}

@Composable
internal fun MomentActionsHost(target: Moment?, onDismiss: () -> Unit, onPlay: (Moment) -> Unit) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val retained = remember { arrayOfNulls<Moment>(1) }
    if (target != null) retained[0] = target
    val moment = retained[0]
    var stage by remember(target?.id) { mutableStateOf(if (target != null) MomentStage.MENU else null) }

    LuckyDialog(visible = stage == MomentStage.MENU, onDismiss = onDismiss) {
        if (moment != null) {
            VideoActionMenuCard(
                title = moment.heading,
                meta = listOfNotNull(formatDuration(moment.positionMs), moment.title.takeIf { moment.note.isNotEmpty() }).joinToString(" • "),
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .padding(horizontal = 32.dp, vertical = 16.dp),
                thumbnail = { VideoThumbnail(uri = moment.thumbnail, corner = 12.dp, modifier = it) }
            ) {
                ActionRow(Icons.Rounded.PlayArrow, stringResource(R.string.player_play)) {
                    onDismiss()
                    onPlay(moment)
                }
                ActionRow(Icons.Rounded.EditNote, stringResource(noteActionRes(moment))) { stage = MomentStage.NOTE }
                ActionRow(Icons.Rounded.Delete, stringResource(R.string.video_action_delete), destructive = true) { stage = MomentStage.DELETE }
            }
        }
    }

    MomentNoteDialog(
        moment = moment.takeIf { stage == MomentStage.NOTE },
        onDismiss = onDismiss,
        onSave = { edited, note ->
            Moments.setNote(context, edited.id, note)
            onDismiss()
        }
    )

    LuckyDialog(visible = stage == MomentStage.DELETE, onDismiss = onDismiss) {
        if (moment != null) {
            DialogCard(
                icon = Icons.Rounded.Delete,
                title = stringResource(R.string.moment_delete_title),
                onClose = onDismiss,
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .padding(vertical = 16.dp)
            ) {
                Text(
                    stringResource(R.string.moment_delete_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = LocalLuckyColors.current.secondaryText,
                    modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 16.dp)
                )
                DialogActions {
                    LuckyTextButton(stringResource(R.string.settings_action_cancel), onClick = onDismiss, role = DialogButtonRole.SECONDARY)
                    LuckyTextButton(
                        label = stringResource(R.string.video_action_delete),
                        onClick = {
                            haptics.longPress()
                            Moments.remove(context, moment.id)
                            onDismiss()
                        },
                        role = DialogButtonRole.DESTRUCTIVE
                    )
                }
            }
        }
    }
}

internal fun noteActionRes(moment: Moment): Int = if (moment.note.isEmpty()) R.string.moment_note_add else R.string.moment_note_edit

@Composable
internal fun MomentNoteDialog(moment: Moment?, onDismiss: () -> Unit, onSave: (Moment, String) -> Unit) {
    val retained = remember { arrayOfNulls<Moment>(1) }
    if (moment != null) retained[0] = moment
    val shown = retained[0]
    LuckyDialog(visible = moment != null, onDismiss = onDismiss) {
        if (shown != null) MomentNoteCard(shown, onDismiss, onSave)
    }
}

@Composable
private fun MomentNoteCard(moment: Moment, onDismiss: () -> Unit, onSave: (Moment, String) -> Unit) {
    val colors = LocalLuckyColors.current
    val field = rememberTextFieldState(moment.note)
    val focus = remember { FocusRequester() }
    val title = stringResource(noteActionRes(moment))
    val note = field.text.toString().trim()
    val changed = note != moment.note
    LaunchedEffect(Unit) {
        delay(150)
        focus.requestFocus()
    }
    val submit: () -> Unit = { if (changed) onSave(moment, note) else onDismiss() }
    DialogCard(
        icon = Icons.Rounded.EditNote,
        title = title,
        onClose = onDismiss,
        modifier = Modifier
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.ime))
            .verticalScroll(rememberScrollState())
            .padding(vertical = 16.dp)
    ) {
        Box(
            Modifier
                .padding(start = 18.dp, end = 18.dp, top = 16.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(insideGlass(colors.surfaceVariant))
                .padding(14.dp)
        ) {
            if (field.text.isEmpty()) {
                Text(stringResource(R.string.moment_note_hint), style = MaterialTheme.typography.bodyLarge, color = colors.secondaryText)
            }
            BasicTextField(
                state = field,
                inputTransformation = InputTransformation.maxLengthTrim(Moments.MAX_NOTE_LENGTH),
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 4),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                onKeyboardAction = KeyboardActionHandler { submit() },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .semantics { contentDescription = title }
            )
        }
        DialogActions {
            LuckyTextButton(stringResource(R.string.settings_action_cancel), onClick = onDismiss, role = DialogButtonRole.SECONDARY)
            LuckyTextButton(stringResource(R.string.profile_save), onClick = submit, enabled = changed)
        }
    }
}
