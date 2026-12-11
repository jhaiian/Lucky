package com.jhaiian.lucky.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jhaiian.lucky.R
import com.jhaiian.lucky.data.LuckyPrefs
import com.jhaiian.lucky.engine.ScreenCalibration
import com.jhaiian.lucky.ui.components.DialogButtonRole
import com.jhaiian.lucky.ui.components.LuckyActionButton
import com.jhaiian.lucky.ui.components.LuckyCard
import com.jhaiian.lucky.ui.components.LuckyTextButton
import com.jhaiian.lucky.ui.components.SegmentedChoice
import com.jhaiian.lucky.ui.components.SubPage
import com.jhaiian.lucky.ui.components.rememberHaptics
import com.jhaiian.lucky.ui.findActivity
import com.jhaiian.lucky.ui.player.stripeThickness
import com.jhaiian.lucky.ui.theme.LocalLuckyColors
import java.util.Locale
import kotlin.math.roundToInt

private enum class CalibrationStep(
    val title: Int,
    val target: Int,
    val instructions: List<Int>
) {
    SHADOWS(
        R.string.calibration_shadows,
        0,
        listOf(R.string.calibration_step_start, R.string.calibration_step_raise, R.string.calibration_shadows_stop)
    ),
    HIGHLIGHTS(
        R.string.calibration_highlights,
        4,
        listOf(R.string.calibration_step_start, R.string.calibration_step_raise, R.string.calibration_highlights_stop)
    ),
    MIDTONES(
        R.string.calibration_midtones,
        -1,
        listOf(R.string.calibration_midtones_blur, R.string.calibration_midtones_compare, R.string.calibration_midtones_stop)
    )
}

private val ShadowLevels = listOf(0.02f, 0.04f, 0.06f, 0.08f, 0.10f)
private val HighlightLevels = listOf(0.90f, 0.92f, 0.94f, 0.96f, 0.98f)
private const val MidtoneLevel = 0.7297f
private val BodyMaxWidth = 960.dp

private fun grey(value: Float): Color = Color(value, value, value)

private fun signed(value: Int): String = when {
    value > 0 -> String.format(Locale.getDefault(), "+%d", value)
    else -> String.format(Locale.getDefault(), "%d", value)
}

@Composable
internal fun ScreenCalibrationSettings(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val black = rememberIntPref(LuckyPrefs.CALIBRATION_BLACK, 0)
    val white = rememberIntPref(LuckyPrefs.CALIBRATION_WHITE, 0)
    val gamma = rememberIntPref(LuckyPrefs.CALIBRATION_GAMMA, 0)
    val calibration = ScreenCalibration(black.value, white.value, gamma.value)
    val stripe = remember(context) { stripeThickness(context.findActivity()) }
    var stepIndex by rememberSaveable { mutableIntStateOf(0) }
    val step = CalibrationStep.entries[stepIndex.coerceIn(0, CalibrationStep.entries.lastIndex)]
    val pref = when (step) {
        CalibrationStep.SHADOWS -> black
        CalibrationStep.HIGHLIGHTS -> white
        CalibrationStep.MIDTONES -> gamma
    }
    val steps = CalibrationStep.entries.map { null to stringResource(it.title) }
    val title = stringResource(R.string.calibration_title)
    val intro = stringResource(R.string.calibration_intro)
    val resetAll = stringResource(R.string.calibration_reset_all)
    val colors = LocalLuckyColors.current

    SubPage(title = title, onBack = onBack, modifier = modifier) {
        item(key = "calibration_intro") {
            Text(
                intro,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.secondaryText,
                modifier = Modifier
                    .widthIn(max = BodyMaxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 4.dp)
            )
        }
        item(key = "calibration_steps") {
            SegmentedChoice(
                options = steps,
                selected = step.ordinal,
                onSelect = { index ->
                    if (index != step.ordinal) {
                        haptics.tick()
                        stepIndex = index
                    }
                },
                modifier = Modifier
                    .widthIn(max = BodyMaxWidth)
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            )
        }
        item(key = "calibration_body") {
            BoxWithConstraints(
                Modifier
                    .widthIn(max = BodyMaxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            ) {
                val controls: @Composable (Modifier) -> Unit = { controlsModifier ->
                    CalibrationControls(
                        step = step,
                        value = pref.value,
                        last = step == CalibrationStep.entries.last(),
                        onChange = { value ->
                            if (value != pref.value) {
                                haptics.tick()
                                pref.update(value)
                            }
                        },
                        onReset = {
                            haptics.tick()
                            pref.update(0)
                        },
                        onNext = {
                            haptics.tick()
                            if (step == CalibrationStep.entries.last()) onBack() else stepIndex = step.ordinal + 1
                        },
                        modifier = controlsModifier
                    )
                }
                if (maxWidth >= 600.dp) {
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.Top) {
                        CalibrationPattern(step, calibration, stripe, Modifier.weight(1.2f))
                        controls(Modifier.weight(1f))
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        CalibrationPattern(step, calibration, stripe, Modifier.fillMaxWidth())
                        controls(Modifier.fillMaxWidth())
                    }
                }
            }
        }
        item(key = "calibration_reset_all") {
            Box(
                Modifier
                    .widthIn(max = BodyMaxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                LuckyTextButton(
                    label = resetAll,
                    onClick = {
                        haptics.tick()
                        black.update(0)
                        white.update(0)
                        gamma.update(0)
                        stepIndex = 0
                    },
                    role = DialogButtonRole.DESTRUCTIVE,
                    enabled = !calibration.isNeutral
                )
            }
        }
    }
}

@Composable
private fun CalibrationPattern(step: CalibrationStep, calibration: ScreenCalibration, stripe: Int, modifier: Modifier) {
    val colors = LocalLuckyColors.current
    val shape = RoundedCornerShape(20.dp)
    val description = stringResource(R.string.calibration_pattern_description)
    Box(
        modifier
            .aspectRatio(16f / 10f)
            .clip(shape)
            .border(1.dp, colors.divider, shape)
            .semantics { contentDescription = description }
    ) {
        when (step) {
            CalibrationStep.SHADOWS -> SwatchRow(0f, ShadowLevels, calibration, grey(0.5f), step.target)
            CalibrationStep.HIGHLIGHTS -> SwatchRow(1f, HighlightLevels, calibration, grey(0.4f), step.target)
            CalibrationStep.MIDTONES -> StripePattern(calibration, stripe)
        }
    }
}

@Composable
private fun SwatchRow(background: Float, levels: List<Float>, calibration: ScreenCalibration, label: Color, target: Int) {
    val colors = LocalLuckyColors.current
    Row(
        Modifier
            .fillMaxSize()
            .background(grey(calibration.apply(background)))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        levels.forEachIndexed { index, level ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .background(grey(calibration.apply(level)))
                )
                Text(
                    String.format(Locale.getDefault(), "%d", index + 1),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (index == target) FontWeight.Black else FontWeight.SemiBold,
                    color = if (index == target) colors.primary else label,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun StripePattern(calibration: ScreenCalibration, stripe: Int) {
    val patch = grey(calibration.apply(MidtoneLevel))
    Canvas(Modifier.fillMaxSize()) {
        val width = size.width
        val height = size.height.toInt()
        drawRect(Color.White)
        var y = 0
        while (y < height) {
            drawRect(Color.Black, topLeft = Offset(0f, y.toFloat()), size = Size(width, stripe.toFloat()))
            y += stripe * 2
        }
        val side = (minOf(size.width, size.height) * 0.45f).roundToInt().toFloat()
        val left = ((size.width - side) / 2f).roundToInt().toFloat()
        val top = ((size.height - side) / 2f).roundToInt().toFloat()
        drawRect(patch, topLeft = Offset(left, top), size = Size(side, side))
    }
}

@Composable
private fun CalibrationControls(
    step: CalibrationStep,
    value: Int,
    last: Boolean,
    onChange: (Int) -> Unit,
    onReset: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier
) {
    val colors = LocalLuckyColors.current
    val range = -ScreenCalibration.STEPS..ScreenCalibration.STEPS
    val current = value.coerceIn(range)
    LuckyCard(modifier, horizontalPadding = 0.dp) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(step.title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    signed(current),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (current == 0) colors.secondaryText else colors.primary
                )
            }
            CalibrationInstructions(step, Modifier.padding(top = 12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
            ) {
                StepButton(
                    icon = Icons.Rounded.Remove,
                    description = stringResource(R.string.calibration_decrease),
                    enabled = current > range.first,
                    onClick = { onChange((current - 1).coerceIn(range)) }
                )
                Slider(
                    value = current.toFloat(),
                    onValueChange = { onChange(it.roundToInt().coerceIn(range)) },
                    valueRange = range.first.toFloat()..range.last.toFloat(),
                    steps = range.last - range.first - 1,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.primary,
                        activeTrackColor = colors.primary,
                        inactiveTrackColor = colors.primary.copy(alpha = 0.2f),
                        activeTickColor = Color.Transparent,
                        inactiveTickColor = Color.Transparent
                    ),
                    modifier = Modifier.weight(1f)
                )
                StepButton(
                    icon = Icons.Rounded.Add,
                    description = stringResource(R.string.calibration_increase),
                    enabled = current < range.last,
                    onClick = { onChange((current + 1).coerceIn(range)) }
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                LuckyTextButton(
                    label = stringResource(R.string.calibration_reset),
                    onClick = onReset,
                    role = DialogButtonRole.SECONDARY,
                    enabled = current != 0
                )
                Spacer(Modifier.weight(1f))
                LuckyActionButton(
                    label = stringResource(if (last) R.string.calibration_done else R.string.calibration_next),
                    onClick = onNext,
                    compact = true
                )
            }
        }
    }
}

@Composable
private fun CalibrationInstructions(step: CalibrationStep, modifier: Modifier) {
    val colors = LocalLuckyColors.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(R.string.calibration_how_to),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = colors.secondaryText
        )
        step.instructions.forEachIndexed { index, instruction ->
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(colors.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        String.format(Locale.getDefault(), "%d", index + 1),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onPrimary
                    )
                }
                Text(
                    stringResource(instruction),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp, top = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun StepButton(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = LocalLuckyColors.current
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(colors.buttonBackground)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) colors.buttonIconTint else colors.buttonIconTint.copy(alpha = 0.38f),
            modifier = Modifier.size(22.dp)
        )
    }
}
