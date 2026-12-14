package com.example.familylocator.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.familylocator.model.UserProfile

@Composable
fun TopCircleBar(
    userProfile: UserProfile,
    circleName: String,
    memberCount: Int,
    onCircleClick: () -> Unit,
    onProfileClick: () -> Unit,
    onPairingClick: () -> Unit,
    onAddMemberClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shortCircleName = when {
        circleName.startsWith("Connected:") -> circleName.removePrefix("Connected:").trim()
        circleName == "My Live Map" -> "Live Map"
        else -> circleName
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            shadowElevation = 4.dp,
            modifier = Modifier
                .weight(1f)
                .clickable(role = Role.Button, onClick = onCircleClick)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Group,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(7.dp))
                Text(
                    text = "$shortCircleName ($memberCount)",
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = "Select circle",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = userProfile.themeColor,
                shadowElevation = 3.dp,
                modifier = Modifier
                    .size(42.dp)
                    .clickable(role = Role.Button, onClick = onProfileClick)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = userProfile.avatarInitials.take(2),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }

            CircleIconAction(
                label = "Scan and pair QR",
                container = if (userProfile.isPaired) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.primary,
                content = if (userProfile.isPaired) MaterialTheme.colorScheme.primary else Color.White,
                icon = { tint ->
                    Icon(
                        imageVector = Icons.Default.QrCodeScanner,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(20.dp)
                    )
                },
                onClick = onPairingClick
            )

            CircleIconAction(
                label = "Settings",
                container = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                content = MaterialTheme.colorScheme.onSurface,
                icon = { tint ->
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(19.dp)
                    )
                },
                onClick = onSettingsClick
            )

            CircleIconAction(
                label = "Refresh app",
                container = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                content = MaterialTheme.colorScheme.primary,
                icon = { tint ->
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(19.dp)
                    )
                },
                onClick = onRefreshClick
            )
        }
    }
}

@Composable
private fun CircleIconAction(
    label: String,
    container: Color,
    content: Color,
    icon: @Composable (Color) -> Unit,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = container,
        shadowElevation = 3.dp
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(42.dp)
                .semantics { contentDescription = label }
        ) {
            Box(contentAlignment = Alignment.Center) {
                icon(content)
            }
        }
    }
}
