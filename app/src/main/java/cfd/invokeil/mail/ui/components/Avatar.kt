package cfd.invokeil.mail.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cfd.invokeil.mail.core.common.AvatarColors

/** Initial avatar: deterministic palette color + initials (DESIGN_SYSTEM §1.3). */
@Composable
fun InitialAvatar(name: String?, email: String?, sizeDp: Int, modifier: Modifier = Modifier) {
    val swatch = AvatarColors.forAddress(email)
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .background(androidx.compose.ui.graphics.Color(swatch.bg), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            AvatarColors.initials(name, email),
            color = androidx.compose.ui.graphics.Color.White,
            style = MaterialTheme.typography.titleSmall,
        )
    }
}
