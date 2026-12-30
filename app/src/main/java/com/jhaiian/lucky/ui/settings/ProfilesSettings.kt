package com.jhaiian.lucky.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.SettingsSuggest
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.jhaiian.lucky.R
import com.jhaiian.lucky.data.LibraryStore
import com.jhaiian.lucky.data.LuckyPrefs
import com.jhaiian.lucky.data.Profile
import com.jhaiian.lucky.data.ProfileField
import com.jhaiian.lucky.data.Profiles
import com.jhaiian.lucky.ui.components.ChoiceRow
import com.jhaiian.lucky.ui.components.DialogButtonRole
import com.jhaiian.lucky.ui.components.DialogCard
import com.jhaiian.lucky.ui.components.EmptyState
import com.jhaiian.lucky.ui.components.LuckyDialog
import com.jhaiian.lucky.ui.components.LuckyTextButton
import com.jhaiian.lucky.ui.components.RowArrow
import com.jhaiian.lucky.ui.components.RowDivider
import com.jhaiian.lucky.ui.components.SettingsRow
import com.jhaiian.lucky.ui.components.SubPage
import com.jhaiian.lucky.ui.components.rememberHaptics
import com.jhaiian.lucky.ui.components.section
import com.jhaiian.lucky.ui.glass.insideGlass
import com.jhaiian.lucky.ui.library.ActionRow
import com.jhaiian.lucky.ui.library.folderGroups
import com.jhaiian.lucky.ui.theme.LocalLuckyColors

@Composable
internal fun ProfilesSettings(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember { LuckyPrefs.get(context) }
    val haptics = rememberHaptics()
    val colors = LocalLuckyColors.current
    val activePref = rememberStringPref(LuckyPrefs.ACTIVE_PROFILE, "")
    val profiles = Profiles.list
    val activeId = activePref.value.takeIf { id -> profiles.any { it.id == id } }
    var target by remember { mutableStateOf<Profile?>(null) }
    var editorVisible by remember { mutableStateOf(false) }
    var editorSession by remember { mutableIntStateOf(0) }
    var editorProfile by remember { mutableStateOf<Profile?>(null) }
    var actionsVisible by remember { mutableStateOf(false) }
    var deleteVisible by remember { mutableStateOf(false) }
    var foldersVisible by remember { mutableStateOf(false) }
    val current = target?.let { Profiles.find(it.id) } ?: target
    val introNote = stringResource(R.string.profiles_intro)
    val listTitle = stringResource(R.string.profiles_list_title)

    SubPage(title = stringResource(R.string.settings_profiles_page), onBack = onBack, modifier = modifier) {
        section(key = "profiles_create", title = null, note = introNote) {
            SettingsRow(
                icon = Icons.Rounded.Add,
                title = stringResource(R.string.profiles_create),
                subtitle = stringResource(
                    if (Profiles.full) R.string.profiles_full else R.string.profiles_count,
                    profiles.size,
                    Profiles.MAX_PROFILES
                ),
                enabled = !Profiles.full,
                onClick = {
                    haptics.tick()
                    editorProfile = null
                    editorSession++
                    editorVisible = true
                }
            )
        }
        if (profiles.isEmpty()) {
            item(key = "profiles_empty") {
                EmptyState(
                    icon = Icons.Rounded.SettingsSuggest,
                    title = stringResource(R.string.profiles_empty_title),
                    message = stringResource(R.string.profiles_empty_message)
                )
            }
        } else {
            section(key = "profiles_list", title = listTitle) {
                profiles.forEachIndexed { index, profile ->
                    if (index > 0) RowDivider()
                    val folderCount = Profiles.foldersOf(profile.id).size
                    val summary = listOfNotNull(
                        profile.fields.map { stringResource(it.labelRes) }.joinToString(", "),
                        if (folderCount > 0) pluralStringResource(R.plurals.library_folder_count, folderCount, folderCount) else null
                    ).joinToString(" · ")
                    SettingsRow(
                        icon = Icons.Rounded.SettingsSuggest,
                        title = profile.name,
                        subtitle = summary,
                        onClick = {
                            target = profile
                            actionsVisible = true
                        },
                        trailing = {
                            if (profile.id == activeId) {
                                Text(
                                    stringResource(R.string.profile_default_badge),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.primary,
                                    modifier = Modifier.padding(end = 8.dp)
                                )
                            }
                            RowArrow()
                        }
                    )
                }
            }
        }
    }

    SettingsDialog(
        visible = actionsVisible,
        icon = Icons.Rounded.SettingsSuggest,
        title = current?.name.orEmpty(),
        onDismiss = { actionsVisible = false }
    ) {
        ActionRow(Icons.Rounded.Edit, stringResource(R.string.profile_action_edit)) {
            actionsVisible = false
            editorProfile = current
            editorSession++
            editorVisible = true
        }
        ActionRow(Icons.Rounded.FolderOpen, stringResource(R.string.profile_action_folders)) {
            actionsVisible = false
            foldersVisible = true
        }
        val isDefault = current?.id == activeId
        ActionRow(
            if (isDefault) Icons.Rounded.StarBorder else Icons.Rounded.Star,
            stringResource(if (isDefault) R.string.profile_action_default_off else R.string.profile_action_default)
        ) {
            actionsVisible = false
            Profiles.setActive(prefs, if (isDefault) null else current?.id)
        }
        ActionRow(Icons.Rounded.Delete, stringResource(R.string.profile_action_delete), destructive = true) {
            actionsVisible = false
            deleteVisible = true
        }
    }

    ProfileEditorDialog(
        visible = editorVisible,
        session = editorSession,
        profile = editorProfile,
        onDismiss = { editorVisible = false },
        onSave = { name, fields ->
            val existing = editorProfile
            val kept = existing?.values.orEmpty()
            val fresh = fields.filterNot { it.isIn(kept) }
            val values = LinkedHashMap<String, Any>()
            fields.filter { it.isIn(kept) }.forEach { field -> field.keys.forEach { key -> kept[key.pref]?.let { values[key.pref] = it } } }
            values.putAll(Profiles.snapshot(prefs, fresh))
            if (existing == null) Profiles.create(context, name, values) else Profiles.update(context, existing.id, name, values)
            editorVisible = false
        }
    )

    ProfileFoldersDialog(
        visible = foldersVisible,
        profile = current,
        onDismiss = { foldersVisible = false }
    )

    LuckyDialog(visible = deleteVisible, onDismiss = { deleteVisible = false }) {
        DialogCard(
            icon = Icons.Rounded.Delete,
            title = stringResource(R.string.profile_delete_title),
            onClose = { deleteVisible = false },
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.systemBars)
                .padding(vertical = 16.dp)
        ) {
            Text(
                stringResource(R.string.profile_delete_message, current?.name.orEmpty()),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.secondaryText,
                modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 14.dp, bottom = 6.dp)
            )
            DialogActions {
                LuckyTextButton(
                    label = stringResource(R.string.settings_action_cancel),
                    role = DialogButtonRole.SECONDARY,
                    onClick = { deleteVisible = false }
                )
                LuckyTextButton(
                    label = stringResource(R.string.profile_action_delete),
                    role = DialogButtonRole.DESTRUCTIVE,
                    onClick = {
                        deleteVisible = false
                        current?.let { Profiles.delete(context, it.id) }
                    }
                )
            }
        }
    }
}

@Composable
private fun ProfileEditorDialog(
    visible: Boolean,
    session: Int,
    profile: Profile?,
    onDismiss: () -> Unit,
    onSave: (String, Set<ProfileField>) -> Unit
) {
    val colors = LocalLuckyColors.current
    val nameState = remember(session) { TextFieldState(profile?.name.orEmpty().take(Profiles.MAX_NAME_LENGTH)) }
    val name = nameState.text.toString()
    var fields by remember(session) { mutableStateOf(profile?.fields?.toSet().orEmpty()) }
    val taken = name.isNotBlank() && Profiles.isNameTaken(name, profile?.id)
    val valid = name.isNotBlank() && !taken && fields.isNotEmpty()
    LuckyDialog(visible = visible, onDismiss = onDismiss) {
        DialogCard(
            icon = Icons.Rounded.SettingsSuggest,
            title = stringResource(if (profile == null) R.string.profile_editor_create_title else R.string.profile_editor_edit_title),
            onClose = onDismiss,
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.systemBars)
                .padding(vertical = 16.dp)
        ) {
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp)
            ) {
                ProfileNameField(
                    state = nameState,
                    label = stringResource(R.string.profile_name_label),
                    error = if (taken) stringResource(R.string.profile_name_taken) else null
                )
                Text(
                    stringResource(R.string.profile_fields_label),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.secondaryText,
                    modifier = Modifier.padding(start = 6.dp, top = 18.dp, bottom = 4.dp)
                )
                ProfileField.entries.forEach { field ->
                    ProfileCheckRow(
                        label = stringResource(field.labelRes),
                        checked = field in fields,
                        onCheckedChange = { checked -> fields = if (checked) fields + field else fields - field }
                    )
                }
                Text(
                    stringResource(R.string.profile_fields_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryText,
                    modifier = Modifier.padding(start = 6.dp, top = 10.dp, bottom = 4.dp)
                )
            }
            DialogActions {
                LuckyTextButton(
                    label = stringResource(R.string.settings_action_cancel),
                    role = DialogButtonRole.SECONDARY,
                    onClick = onDismiss
                )
                LuckyTextButton(
                    label = stringResource(R.string.profile_save),
                    enabled = valid,
                    onClick = { onSave(name.trim(), fields) }
                )
            }
        }
    }
}

@Composable
private fun ProfileFoldersDialog(visible: Boolean, profile: Profile?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val groups = remember(LibraryStore.videos) { LibraryStore.videos.folderGroups() }
    val assignments = Profiles.folders
    SettingsDialog(
        visible = visible,
        icon = Icons.Rounded.FolderOpen,
        title = stringResource(R.string.profile_folders_title),
        onDismiss = onDismiss,
        header = profile?.let { stringResource(R.string.profile_folders_header, it.name) }
    ) {
        if (groups.isEmpty()) {
            Text(
                stringResource(R.string.profile_folders_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = LocalLuckyColors.current.secondaryText,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp)
            )
        }
        groups.forEach { group ->
            val owner = assignments[group.id]
            val mine = profile != null && owner == profile.id
            val other = owner?.takeIf { !mine }?.let { Profiles.find(it)?.name }
            ChoiceRow(
                label = group.name.ifEmpty { group.path },
                selected = mine,
                detail = other?.let { stringResource(R.string.profile_folder_used_by, it) } ?: group.path.takeIf { it.isNotEmpty() && it != group.name },
                onClick = {
                    if (profile != null) Profiles.assign(context, group.id, if (mine) null else profile.id)
                }
            )
        }
    }
}

@Composable
private fun ProfileCheckRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val colors = LocalLuckyColors.current
    val haptics = rememberHaptics()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .toggleable(value = checked, role = Role.Checkbox) {
                haptics.tick()
                onCheckedChange(it)
            }
            .padding(horizontal = 6.dp, vertical = 11.dp)
    ) {
        Icon(
            if (checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
            contentDescription = null,
            tint = if (checked) colors.primary else colors.secondaryText,
            modifier = Modifier.size(24.dp)
        )
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurface,
            modifier = Modifier.padding(start = 14.dp)
        )
    }
}

@Composable
private fun ProfileNameField(state: TextFieldState, label: String, error: String?) {
    val colors = LocalLuckyColors.current
    val invalid = error != null
    Column(Modifier.padding(top = 14.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (invalid) colors.colorError else colors.secondaryText,
            modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)
        )
        BasicTextField(
            state = state,
            lineLimits = TextFieldLineLimits.SingleLine,
            inputTransformation = InputTransformation.maxLengthTrim(Profiles.MAX_NAME_LENGTH),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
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
