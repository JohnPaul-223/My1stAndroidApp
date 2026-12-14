package com.example.familylocator.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.familylocator.model.GeoPoint
import com.example.familylocator.model.UserProfile

val avatarColorOptions = listOf("#EC407A", "#42A5F5", "#66BB6A", "#AB47BC", "#FFA726")

@Composable
fun ProfileDialog(
    userProfile: UserProfile,
    onDismiss: () -> Unit,
    onSaveProfile: (
        name: String,
        mobile: String,
        homeAddress: String,
        homePoint: GeoPoint?,
        workAddress: String,
        workPoint: GeoPoint?,
        schoolAddress: String,
        schoolPoint: GeoPoint?,
        bio: String,
        initials: String,
        colorHex: String
    ) -> Unit,
    onOpenPairing: () -> Unit
) {
    var name by remember { mutableStateOf(userProfile.name) }
    var mobile by remember { mutableStateOf(userProfile.mobile) }
    var homeAddress by remember { mutableStateOf(userProfile.homeAddress) }
    var homePoint by remember {
        mutableStateOf(
            if (userProfile.homeLat != null && userProfile.homeLon != null) {
                GeoPoint(userProfile.homeLat, userProfile.homeLon)
            } else null
        )
    }
    var workAddress by remember { mutableStateOf(userProfile.workAddress) }
    var workPoint by remember {
        mutableStateOf(
            if (userProfile.workLat != null && userProfile.workLon != null) {
                GeoPoint(userProfile.workLat, userProfile.workLon)
            } else null
        )
    }
    var schoolAddress by remember { mutableStateOf(userProfile.schoolAddress) }
    var schoolPoint by remember {
        mutableStateOf(
            if (userProfile.schoolLat != null && userProfile.schoolLon != null) {
                GeoPoint(userProfile.schoolLat, userProfile.schoolLon)
            } else null
        )
    }
    var bio by remember { mutableStateOf(userProfile.bio) }
    var initials by remember { mutableStateOf(userProfile.avatarInitials) }
    var selectedColorHex by remember { mutableStateOf(userProfile.colorHex) }
    val scrollState = rememberScrollState()

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(
                        try {
                            Color(android.graphics.Color.parseColor(selectedColorHex))
                        } catch (e: Exception) {
                            MaterialTheme.colorScheme.primary
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initials.take(2).uppercase(),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp
                )
            }
        },
        title = {
            Text(
                text = "Your Profile",
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState),
                horizontalAlignment = Alignment.Start
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        if (it.isNotBlank()) {
                            val parts = it.trim().split("\\s+".toRegex()).filter { p -> p.isNotBlank() }
                            initials = if (parts.size >= 2) {
                                "${parts[0].take(1)}${parts[1].take(1)}".uppercase()
                            } else {
                                it.take(2).uppercase()
                            }
                        }
                    },
                    label = { Text("Display Name") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(8.dp))

                LocationAutocompleteField(
                    value = homeAddress,
                    onValueChange = {
                        homeAddress = it
                        homePoint = null
                    },
                    onLocationSelected = { address, point ->
                        homeAddress = address
                        homePoint = point
                    },
                    label = "Home Address",
                    leadingIcon = Icons.Default.Home
                )

                Spacer(modifier = Modifier.height(8.dp))

                LocationAutocompleteField(
                    value = workAddress,
                    onValueChange = {
                        workAddress = it
                        workPoint = null
                    },
                    onLocationSelected = { address, point ->
                        workAddress = address
                        workPoint = point
                    },
                    label = "Work Address (Optional)",
                    leadingIcon = Icons.Default.Work
                )

                Spacer(modifier = Modifier.height(8.dp))

                LocationAutocompleteField(
                    value = schoolAddress,
                    onValueChange = {
                        schoolAddress = it
                        schoolPoint = null
                    },
                    onLocationSelected = { address, point ->
                        schoolAddress = address
                        schoolPoint = point
                    },
                    label = "School Address (Optional)",
                    leadingIcon = Icons.Default.School
                )

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = mobile,
                    onValueChange = { mobile = it },
                    label = { Text("Mobile Number (Optional)") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = bio,
                    onValueChange = { bio = it },
                    label = { Text("Status / Note") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Theme Color",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    avatarColorOptions.forEach { hex ->
                        val colorVal = try {
                            Color(android.graphics.Color.parseColor(hex))
                        } catch (e: Exception) {
                            Color.Gray
                        }
                        val isSelected = hex == selectedColorHex

                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(colorVal)
                                .border(
                                    width = if (isSelected) 3.dp else 0.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { selectedColorHex = hex }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenPairing() }
                ) {
                    Row(
                        modifier = Modifier
                            .padding(12.dp)
                            .fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.QrCode,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (userProfile.isPaired) "Paired with ${userProfile.partnerName ?: "Partner"}" else "Share Location via QR",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (userProfile.isPaired) "Tap to manage partner connection" else "Code: ${userProfile.pairingCode} • Tap to Send / Scan QR",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onSaveProfile(
                            name,
                            mobile,
                            homeAddress,
                            homePoint,
                            workAddress,
                            workPoint,
                            schoolAddress,
                            schoolPoint,
                            bio,
                            initials,
                            selectedColorHex
                        )
                    }
                },
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Save Profile", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Cancel")
            }
        }
    )
}
