package cfd.invokeil.mail.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cfd.invokeil.mail.ui.theme.DaklyExtraColors
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors
import cfd.invokeil.mail.ui.theme.LocalDaklyShapes
import cfd.invokeil.mail.ui.theme.LocalDaklyTypeExtras

/**
 * Shared component kit, built strictly from DESIGN_SYSTEM.md (§4) + the light
 * reference look. Premium = restraint: strict grid, hairlines, one focal point.
 */

/** White 24dp-radius card with the spec's soft shadow (§3 elevation). */
@Composable
fun DaklyCard(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val x = LocalDaklyExtraColors.current
    val shapes = LocalDaklyShapes.current
    androidx.compose.material3.Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shapes.card,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        content = { Column(content = content) },
    )
}

/** Primary CTA: brand gradient (or accent solid when monochrome), 52dp (§4.7). */
@Composable
fun GradientPrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    onClick: () -> Unit,
) {
    val x = LocalDaklyExtraColors.current
    val gradient = if (LocalAppearanceMonochrome()) {
        null
    } else x.brandGradient
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !loading) 0.97f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "primaryBtnScale",
    )
    val alpha by animateFloatAsState(if (enabled) 1f else 0.5f, label = "primaryBtnAlpha")
    Box(
        modifier = modifier
            .scale(scale)
            .alpha(alpha)
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(50))
            .then(
                if (gradient != null) Modifier.background(gradient)
                else Modifier.background(x.accentSolid)
            )
            .clickable(interactionSource = interactionSource, indication = null, enabled = enabled && !loading) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            androidx.compose.material3.CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                color = Color.White,
                strokeWidth = 2.5.dp,
            )
        } else {
            Text(
                text,
                color = Color.White,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            )
        }
    }
}

@Composable
private fun LocalAppearanceMonochrome(): Boolean =
    cfd.invokeil.mail.ui.theme.LocalAppearance.current.accent ==
        cfd.invokeil.mail.core.datastore.DaklyAccent.MONOCHROME

/** Secondary button: surface.sunken bg, primary text (§4.7). */
@Composable
fun SecondaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val x = LocalDaklyExtraColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "secondaryBtnScale",
    )
    Box(
        modifier = modifier
            .scale(scale)
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(x.surfaceSunken)
            .clickable(interactionSource = interactionSource, indication = null, enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelLarge)
    }
}

/** Text button: accent label (§4.7). */
@Composable
fun TextButtonDakly(text: String, modifier: Modifier = Modifier, destructive: Boolean = false, onClick: () -> Unit) {
    val x = LocalDaklyExtraColors.current
    Text(
        text,
        color = if (destructive) x.error else x.accentSolid,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

/** Filled input per §4.8: sunken bg, 56dp, label above, accent focus ring. */
@Composable
fun DaklyTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    error: String? = null,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    leadingIcon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val x = LocalDaklyExtraColors.current
    val shapes = LocalDaklyShapes.current
    var focused by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth()) {
        if (label.isNotBlank()) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
            )
        }
        androidx.compose.material3.OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            placeholder = { if (placeholder.isNotBlank()) Text(placeholder, color = x.textTertiary) },
            visualTransformation = if (password && !shown) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            leadingIcon = leadingIcon?.let { { Icon(it, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) } },
            trailingIcon = if (password) {
                {
                    Text(
                        if (shown) "Hide" else "Show",
                        color = x.accentSolid,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.clickable { shown = !shown }.padding(horizontal = 6.dp),
                    )
                }
            } else trailing,
            isError = error != null,
            shape = shapes.input,
            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = x.surfaceSunken,
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedBorderColor = Color.Transparent,
                focusedBorderColor = x.accentSolid,
                focusedTextColor = MaterialTheme.colorScheme.onBackground,
                unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
                cursorColor = x.accentSolid,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        if (error != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp),
            ) {
                Icon(
                    cfd.invokeil.mail.ui.components.IconsDakly.errorOutline,
                    contentDescription = null,
                    tint = x.error,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(error, color = x.error, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** Segmented control per §4.9: sunken capsule track, white selected card. */
@Composable
fun DaklySegmented(
    options: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) {
    val x = LocalDaklyExtraColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(x.surfaceSunken)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { i, option ->
            val isSelected = i == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent)
                    .clickable { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    option,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else x.textSecondary,
                )
            }
        }
    }
}

/** Settings row (§4.13): tinted icon square, label + description, value/chevron/switch. */
@Composable
fun SettingsRow(
    icon: ImageVector,
    title: String,
    description: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    destructive: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val x = LocalDaklyExtraColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(x.accentContainerTint),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = x.onAccentContainerTint, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (destructive) x.error else MaterialTheme.colorScheme.onSurface,
            )
            if (!description.isNullOrBlank()) {
                Text(description, style = MaterialTheme.typography.bodySmall, color = x.textSecondary, maxLines = 2)
            }
        }
        trailing?.invoke()
    }
}

/** Quiet overline section label above grouped cards (§4.13). */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    val x = LocalDaklyExtraColors.current
    Text(
        text.uppercase(),
        style = androidx.compose.ui.text.TextStyle(
            fontFamily = cfd.invokeil.mail.ui.theme.DaklyFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            letterSpacing = 0.08.sp * 2,
        ),
        color = x.textSecondary,
        modifier = modifier.padding(start = 24.dp, top = 20.dp, bottom = 8.dp),
    )
}

/** Material 3 Switch with accent track (§4.9). */
@Composable
fun DaklySwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val x = LocalDaklyExtraColors.current
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedTrackColor = x.accentSolid,
            checkedThumbColor = Color.White,
            uncheckedTrackColor = x.surfaceSunken,
            uncheckedThumbColor = x.textTertiary,
        ),
    )
}

/** Accent slider (§4.9). */
@Composable
fun DaklySlider(value: Float, onValueChange: (Float) -> Unit, valueLabel: String, steps: Int = 0, range: ClosedFloatingPointRange<Float> = 0f..1f) {
    val x = LocalDaklyExtraColors.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        androidx.compose.material3.Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = x.accentSolid,
                activeTrackColor = x.accentSolid,
                inactiveTrackColor = x.surfaceSunken,
            ),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Text(valueLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Simple modal sheet shell (§4.10): 28dp top radius, drag handle, scrim. */
@Composable
fun DaklyModalSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    if (!visible) return
    val x = LocalDaklyExtraColors.current
    Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f))) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(LocalDaklyShapes.current.sheet)
                .background(MaterialTheme.colorScheme.surface)
                .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { /* swallow */ },
        ) {
            Column(Modifier.padding(bottom = 24.dp)) {
                Box(
                    Modifier
                        .padding(top = 8.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .align(Alignment.CenterHorizontally)
                        .clip(RoundedCornerShape(50))
                        .background(x.divider),
                )
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                )
                Column(Modifier.padding(horizontal = 20.dp), content = content)
            }
        }
    }
}
