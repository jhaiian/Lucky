package com.jhaiian.lucky.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.byValue
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jhaiian.lucky.R
import com.jhaiian.lucky.customtheme.CustomPalette
import com.jhaiian.lucky.customtheme.CustomTheme
import com.jhaiian.lucky.customtheme.CustomThemeRepository
import com.jhaiian.lucky.customtheme.MAX_CUSTOM_THEME_DESCRIPTION_LENGTH
import com.jhaiian.lucky.customtheme.MAX_CUSTOM_THEME_NAME_LENGTH
import com.jhaiian.lucky.customtheme.ThemeSlot
import com.jhaiian.lucky.customtheme.ThemeSlotGroup
import com.jhaiian.lucky.customtheme.customAccentFor
import com.jhaiian.lucky.data.LuckyPrefs
import com.jhaiian.lucky.ui.components.BackButton
import com.jhaiian.lucky.ui.components.DialogButtonRole
import com.jhaiian.lucky.ui.components.DialogCard
import com.jhaiian.lucky.ui.components.EmptyState
import com.jhaiian.lucky.ui.components.LocalBottomContentPadding
import com.jhaiian.lucky.ui.components.LuckyDialog
import com.jhaiian.lucky.ui.components.LuckyIconButton
import com.jhaiian.lucky.ui.components.LuckyTextButton
import com.jhaiian.lucky.ui.components.RowDivider
import com.jhaiian.lucky.ui.components.SegmentedChoice
import com.jhaiian.lucky.ui.components.SettingsRow
import com.jhaiian.lucky.ui.components.SettingsSection
import com.jhaiian.lucky.ui.components.SubPage
import com.jhaiian.lucky.ui.components.rememberHaptics
import com.jhaiian.lucky.ui.components.section
import com.jhaiian.lucky.ui.glass.insideGlass
import com.jhaiian.lucky.ui.library.ActionRow
import com.jhaiian.lucky.ui.theme.LocalLuckyColors

private class EditorSession(val theme: CustomTheme, val isNew: Boolean)

private const val WIDE_EDITOR_WIDTH_DP = 840

@Composable
internal fun CustomThemesSettings(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val activity = rememberLuckyActivity()
    val haptics = rememberHaptics()
    val accent = rememberStringPref(LuckyPrefs.ACCENT, MATERIAL_YOU_ACCENT)
    val themes = remember { mutableStateListOf<CustomTheme>().apply { addAll(CustomThemeRepository.all(context)) } }
    var session by remember { mutableStateOf<EditorSession?>(null) }
    var target by remember { mutableStateOf<CustomTheme?>(null) }
    var actionsVisible by remember { mutableStateOf(false) }
    var deleteVisible by remember { mutableStateOf(false) }

    fun reload() {
        themes.clear()
        themes.addAll(CustomThemeRepository.all(context))
    }

    val editing = session
    if (editing != null) {
        CustomThemeEditor(
            initial = editing.theme,
            isNew = editing.isNew,
            takenNames = themes.filter { it.id != editing.theme.id }.map { it.name },
            modifier = modifier,
            onSave = { saved ->
                if (CustomThemeRepository.save(context, saved)) {
                    reload()
                    session = null
                    if (accent.value == customAccentFor(saved.id)) activity?.captureAndRecreateForCustomTheme()
                }
            },
            onExit = { session = null }
        )
    } else {
        CustomThemesList(
            themes = themes,
            activeAccent = accent.value,
            modifier = modifier,
            onBack = onBack,
            onCreate = {
                haptics.tick()
                var index = themes.size + 1
                var name = context.getString(R.string.custom_theme_default_name, index)
                while (CustomThemeRepository.isNameTaken(context, name)) {
                    index++
                    name = context.getString(R.string.custom_theme_default_name, index)
                }
                session = EditorSession(CustomThemeRepository.createFromCurrent(context, name), true)
            },
            onApply = { theme ->
                haptics.tick()
                activity?.captureAndApplyAccentColor(customAccentFor(theme.id))
            },
            onEdit = { theme -> session = EditorSession(theme, false) },
            onMore = { theme ->
                target = theme
                actionsVisible = true
            }
        )
    }

    val actionTarget = target
    SettingsDialog(
        visible = actionsVisible,
        icon = Icons.Rounded.Palette,
        title = actionTarget?.name.orEmpty(),
        onDismiss = { actionsVisible = false }
    ) {
        ActionRow(Icons.Rounded.Edit, stringResource(R.string.custom_theme_edit)) {
            actionsVisible = false
            actionTarget?.let { session = EditorSession(it, false) }
        }
        ActionRow(Icons.Rounded.ContentCopy, stringResource(R.string.custom_theme_duplicate)) {
            actionsVisible = false
            actionTarget?.let { theme ->
                val name = CustomThemeRepository.uniqueName(context, context.getString(R.string.custom_theme_copy_name, theme.name))
                CustomThemeRepository.save(context, theme.copy(id = CustomThemeRepository.newId(), name = name))
                reload()
            }
        }
        ActionRow(Icons.Rounded.Delete, stringResource(R.string.custom_theme_delete), destructive = true) {
            actionsVisible = false
            deleteVisible = true
        }
    }

    ConfirmDialog(
        visible = deleteVisible,
        icon = Icons.Rounded.Delete,
        title = stringResource(R.string.custom_theme_delete_title),
        message = stringResource(R.string.custom_theme_delete_message, actionTarget?.name.orEmpty()),
        confirmLabel = stringResource(R.string.custom_theme_delete),
        onConfirm = {
            deleteVisible = false
            actionTarget?.let { theme ->
                val wasActive = accent.value == customAccentFor(theme.id)
                CustomThemeRepository.delete(context, theme.id)
                reload()
                if (wasActive) activity?.captureAndApplyAccentColor(if (materialYouSupported) MATERIAL_YOU_ACCENT else "default")
            }
        },
        onDismiss = { deleteVisible = false }
    )
}

@Composable
private fun CustomThemesList(
    themes: List<CustomTheme>,
    activeAccent: String,
    onBack: () -> Unit,
    onCreate: () -> Unit,
    onApply: (CustomTheme) -> Unit,
    onEdit: (CustomTheme) -> Unit,
    onMore: (CustomTheme) -> Unit,
    modifier: Modifier = Modifier
) {
    val pageTitle = stringResource(R.string.custom_themes_title)
    val intro = stringResource(R.string.custom_themes_intro)
    val listTitle = stringResource(R.string.custom_themes_list_title)
    SubPage(title = pageTitle, onBack = onBack, modifier = modifier) {
        section(key = "custom_create", title = null, note = intro) {
            SettingsRow(
                icon = Icons.Rounded.Add,
                title = stringResource(R.string.custom_theme_create),
                subtitle = stringResource(R.string.custom_theme_create_hint),
                onClick = onCreate
            )
        }
        if (themes.isEmpty()) {
            item(key = "custom_empty") {
                EmptyState(
                    icon = Icons.Rounded.ColorLens,
                    title = stringResource(R.string.custom_theme_empty_title),
                    message = stringResource(R.string.custom_theme_empty_message)
                )
            }
        } else {
            section(key = "custom_list", title = listTitle) {
                themes.forEachIndexed { index, theme ->
                    if (index > 0) RowDivider(startInset = 78.dp)
                    ThemeRow(
                        theme = theme,
                        active = activeAccent == customAccentFor(theme.id),
                        onApply = { onApply(theme) },
                        onEdit = { onEdit(theme) },
                        onMore = { onMore(theme) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemeRow(theme: CustomTheme, active: Boolean, onApply: () -> Unit, onEdit: () -> Unit, onMore: () -> Unit) {
    val colors = LocalLuckyColors.current
    val palette = theme.palette(colors.isLight)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onApply)
            .padding(start = 20.dp, top = 8.dp, bottom = 8.dp, end = 4.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.color(ThemeSlot.BACKGROUND))
                .border(BorderStroke(1.dp, colors.divider), RoundedCornerShape(12.dp))
        ) {
            Box(
                Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.color(ThemeSlot.CARD_BACKGROUND))
            )
            Box(
                Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(palette.color(ThemeSlot.PRIMARY))
            )
        }
        Column(
            Modifier
                .weight(1f)
                .padding(horizontal = 14.dp)
        ) {
            Text(
                theme.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (theme.description.isNotBlank()) {
                Text(
                    theme.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryText,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (active || theme.description.isBlank()) {
                Text(
                    stringResource(if (active) R.string.custom_theme_active else R.string.custom_theme_tap_to_apply),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    color = if (active) colors.primary else colors.secondaryText,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        LuckyIconButton(onClick = onEdit) {
            Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.custom_theme_edit), tint = colors.secondaryText)
        }
        LuckyIconButton(onClick = onMore) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.custom_theme_more), tint = colors.secondaryText)
        }
    }
}

@Composable
private fun CustomThemeEditor(
    initial: CustomTheme,
    isNew: Boolean,
    takenNames: List<String>,
    onSave: (CustomTheme) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalLuckyColors.current
    val nameState = remember { TextFieldState(initial.name) }
    val descriptionState = remember { TextFieldState(initial.description) }
    val name = nameState.text.toString()
    val description = descriptionState.text.toString()
    var light by remember { mutableStateOf(initial.light) }
    var dark by remember { mutableStateOf(initial.dark) }
    var editingLight by remember { mutableStateOf(colors.isLight) }
    var tab by remember { mutableIntStateOf(0) }
    var pickerSlot by remember { mutableStateOf<ThemeSlot?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }

    val palette = if (editingLight) light else dark
    val initialPalette = if (editingLight) initial.light else initial.dark
    val nameTaken = takenNames.any { it.trim().equals(name.trim(), ignoreCase = true) }
    val nameInvalid = name.isBlank() || nameTaken
    val dirty = name != initial.name || description != initial.description || light != initial.light || dark != initial.dark
    val modeDirty = palette != initialPalette
    val canSave = !nameInvalid && (dirty || isNew)
    val leave: () -> Unit = { if (dirty) confirmDiscard = true else onExit() }
    val bottomPadding = LocalBottomContentPadding.current + 24.dp

    BackHandler(onBack = leave)

    val fields: @Composable () -> Unit = {
        Column(Modifier.padding(horizontal = 20.dp)) {
            ThemeTextField(
                state = nameState,
                label = stringResource(R.string.custom_theme_name_label),
                error = if (nameInvalid) {
                    stringResource(if (name.isBlank()) R.string.custom_theme_name_required else R.string.custom_theme_name_duplicate)
                } else {
                    null
                },
                singleLine = true,
                inputTransformation = NameInput
            )
            ThemeTextField(
                state = descriptionState,
                label = stringResource(R.string.custom_theme_description_label),
                error = null,
                singleLine = false,
                inputTransformation = DescriptionInput
            )
            SegmentedChoice(
                options = listOf(null to stringResource(R.string.theme_light), null to stringResource(R.string.theme_dark)),
                selected = if (editingLight) 0 else 1,
                onSelect = { editingLight = it == 0 },
                modifier = Modifier.padding(top = 16.dp)
            )
            Text(
                stringResource(R.string.custom_theme_palette_hint),
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondaryText,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
            )
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 12.dp, top = 12.dp, bottom = 8.dp)
        ) {
            BackButton(leave)
            Text(
                stringResource(if (isNew) R.string.custom_theme_editor_new_title else R.string.custom_theme_editor_edit_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 4.dp)
            )
            LuckyIconButton(
                enabled = modeDirty,
                onClick = { if (editingLight) light = initial.light else dark = initial.dark }
            ) {
                Icon(
                    Icons.Rounded.RestartAlt,
                    contentDescription = stringResource(R.string.custom_theme_reset),
                    tint = colors.secondaryText,
                    modifier = Modifier.alpha(if (modeDirty) 1f else 0.38f)
                )
            }
            LuckyTextButton(
                label = stringResource(R.string.custom_theme_save),
                enabled = canSave,
                onClick = { onSave(CustomTheme(initial.id, name.trim(), light, dark, description.trim())) }
            )
        }
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .imePadding()
        ) {
            if (maxWidth >= WIDE_EDITOR_WIDTH_DP.dp) {
                Row(Modifier.fillMaxSize()) {
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = bottomPadding)
                    ) {
                        fields()
                        ColorSlotGroups(palette) { pickerSlot = it }
                    }
                    Column(
                        Modifier
                            .weight(1.1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = bottomPadding)
                    ) {
                        ThemePreviewPage(themeName = name, palette = palette, isLight = editingLight)
                    }
                }
            } else {
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = bottomPadding),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Column(
                        Modifier
                            .widthIn(max = 680.dp)
                            .fillMaxWidth()
                    ) {
                        fields()
                        SegmentedChoice(
                            options = listOf(
                                null to stringResource(R.string.custom_theme_tab_colors),
                                null to stringResource(R.string.custom_theme_tab_preview)
                            ),
                            selected = tab,
                            onSelect = { tab = it },
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                        )
                        if (tab == 0) {
                            ColorSlotGroups(palette) { pickerSlot = it }
                        } else {
                            ThemePreviewPage(themeName = name, palette = palette, isLight = editingLight)
                        }
                    }
                }
            }
        }
    }

    val slot = pickerSlot
    ColorPickerDialog(
        visible = slot != null,
        title = slot?.let { stringResource(it.titleRes) }.orEmpty(),
        initial = slot?.let { palette[it] } ?: 0xFF808080.toInt(),
        restoreLabel = stringResource(R.string.custom_theme_color_restore),
        onPick = { argb ->
            slot?.let { if (editingLight) light = light.with(it, argb) else dark = dark.with(it, argb) }
            pickerSlot = null
        },
        onRestore = {
            slot?.let {
                if (editingLight) light = light.with(it, initial.light[it]) else dark = dark.with(it, initial.dark[it])
            }
            pickerSlot = null
        },
        onDismiss = { pickerSlot = null }
    )

    ConfirmDialog(
        visible = confirmDiscard,
        icon = Icons.Rounded.WarningAmber,
        title = stringResource(R.string.custom_theme_discard_title),
        message = stringResource(R.string.custom_theme_discard_message),
        confirmLabel = stringResource(R.string.custom_theme_discard_action),
        onConfirm = {
            confirmDiscard = false
            onExit()
        },
        onDismiss = { confirmDiscard = false }
    )
}

private val NameInput = InputTransformation.maxLengthReject(MAX_CUSTOM_THEME_NAME_LENGTH)

private val DescriptionInput = InputTransformation.byValue { current, proposed ->
    val clean = proposed.toString().replace('\n', ' ')
    if (clean.length <= MAX_CUSTOM_THEME_DESCRIPTION_LENGTH) clean else current
}

@Composable
private fun ThemeTextField(
    state: TextFieldState,
    label: String,
    error: String?,
    singleLine: Boolean,
    inputTransformation: InputTransformation
) {
    val colors = LocalLuckyColors.current
    val invalid = error != null
    Column(Modifier.padding(top = 12.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (invalid) colors.colorError else colors.secondaryText,
            modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)
        )
        BasicTextField(
            state = state,
            inputTransformation = inputTransformation,
            lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(minHeightInLines = 2, maxHeightInLines = 3),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = if (singleLine) ImeAction.Next else ImeAction.Default),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(if (invalid) colors.colorError.copy(alpha = 0.12f) else insideGlass(colors.surfaceVariant))
                .padding(horizontal = 14.dp, vertical = 14.dp)
        )
        if (error != null) {
            Text(
                error,
                style = MaterialTheme.typography.bodySmall,
                color = colors.colorError,
                modifier = Modifier.padding(start = 6.dp, top = 4.dp)
            )
        }
    }
}

@Composable
internal fun ColorSlotGroups(palette: CustomPalette, onPick: (ThemeSlot) -> Unit) {
    ThemeSlotGroup.entries.forEach { group ->
        val slots = ThemeSlot.entries.filter { it.group == group && it != ThemeSlot.ADDRESS_BAR }
        SettingsSection(title = stringResource(group.titleRes)) {
            slots.forEachIndexed { index, slot ->
                if (index > 0) RowDivider(startInset = 74.dp)
                ColorRow(title = stringResource(slot.titleRes), argb = palette[slot], onClick = { onPick(slot) })
            }
        }
    }
}

@Composable
private fun ConfirmDialog(
    visible: Boolean,
    icon: ImageVector,
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalLuckyColors.current
    LuckyDialog(visible = visible, onDismiss = onDismiss) {
        DialogCard(
            icon = icon,
            title = title,
            onClose = onDismiss,
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.systemBars)
                .padding(vertical = 16.dp)
        ) {
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.secondaryText,
                modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 14.dp, bottom = 6.dp)
            )
            DialogActions {
                LuckyTextButton(label = stringResource(R.string.settings_action_cancel), role = DialogButtonRole.SECONDARY, onClick = onDismiss)
                LuckyTextButton(label = confirmLabel, role = DialogButtonRole.DESTRUCTIVE, onClick = onConfirm)
            }
        }
    }
}
