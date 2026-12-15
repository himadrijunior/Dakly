package cfd.invokeil.mail.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors
import cfd.invokeil.mail.ui.theme.LocalDaklyShapes
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.TextFieldValue

/**
 * 6-box OTP entry (§4.8): 52×60dp boxes, auto-advance, paste fills all,
 * auto-submit on 6th digit. A single invisible field drives all boxes
 * (TalkBack-friendly).
 */
@Composable
fun OtpBoxes(
    code: String,
    onCodeChange: (String) -> Unit,
    onComplete: (String) -> Unit,
    modifier: Modifier = Modifier,
    boxCount: Int = 6,
    error: Boolean = false,
) {
    val x = LocalDaklyExtraColors.current
    val focusRequester = remember { FocusRequester() }
    val field = remember(code) {
        TextFieldValue(text = code, selection = TextRange(code.length))
    }

    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    LaunchedEffect(code) { if (code.length == boxCount) onComplete(code) }

    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(boxCount) { i ->
                val char = code.getOrNull(i)?.toString() ?: ""
                val isCursor = code.length == i
                Box(
                    modifier = Modifier
                        .size(width = 52.dp, height = 60.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            when {
                                error -> x.error.copy(alpha = 0.10f)
                                char.isNotEmpty() -> MaterialTheme.colorScheme.surface
                                else -> x.surfaceSunken
                            }
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        char,
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                        ),
                        color = if (error) x.error else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        // single invisible field capturing all input + paste
        OutlinedTextField(
            value = field,
            onValueChange = { v ->
                val filtered = v.text.filter { it.isDigit() }.take(boxCount)
                onCodeChange(filtered)
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = Color.Transparent,
                focusedContainerColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent,
                focusedBorderColor = Color.Transparent,
                cursorColor = Color.Transparent,
            ),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = androidx.compose.ui.unit.TextUnit(1f, androidx.compose.ui.unit.TextUnitType.Sp)),
            modifier = Modifier
                .size(width = 8.dp, height = 8.dp)
                .alphaZero()
                .focusRequester(focusRequester),
        )
    }
}

private fun Modifier.alphaZero(): Modifier = this.then(
    Modifier.background(Color.Transparent).padding(0.dp)
)

/** Black capsule snackbar with undo action (§4.11). */
@Composable
fun DaklySnackbar(
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val x = LocalDaklyExtraColors.current
    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(x.navPill)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Text(
                message,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                modifier = Modifier.weight(1f),
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.width(12.dp))
                Text(
                    actionLabel,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = x.snackbarAction,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { onAction(); onDismiss() }
                        .padding(horizontal = 4.dp),
                )
            }
        }
    }
}
