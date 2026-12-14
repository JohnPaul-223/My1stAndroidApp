package com.example.familylocator.ui.components

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.familylocator.model.DestinationTemplate
import com.example.familylocator.model.GeoPoint
import com.example.familylocator.model.Member
import com.example.familylocator.model.UserProfile
import com.example.familylocator.utils.AppUpdateManager
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsDialog(
    members: List<Member>,
    profile: UserProfile,
    templates: List<DestinationTemplate>,
    inviteCode: String = "FL-8924",
    hasLocationPermission: Boolean = true,
    onDismiss: () -> Unit,
    onSaveLocations: (homeAddress: String, homePoint: GeoPoint?, workAddress: String, workPoint: GeoPoint?) -> Unit,
    onAddMemberClick: () -> Unit,
    onRemoveMember: (String) -> Unit,
    onNewTemplateClick: () -> Unit,
    onDeleteTemplate: (String) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val (installedVersionName, installedVersionCode) = remember {
        AppUpdateManager.getInstalledVersion(context)
    }
    var downloadUrl by remember { mutableStateOf(AppUpdateManager.getSavedDownloadUrl(context)) }
    var stagedApk by remember { mutableStateOf(AppUpdateManager.getStagedUpdate(context)) }
    var rollbackBackups by remember { mutableStateOf(AppUpdateManager.getRollbackBackups(context)) }
    var updateMessage by remember { mutableStateOf<String?>(null) }
    var isErrorMsg by remember { mutableStateOf(false) }
    var isDownloadingLatest by remember { mutableStateOf(false) }
    var homeAddress by remember(profile.homeAddress) { mutableStateOf(profile.homeAddress) }
    var workAddress by remember(profile.workAddress) { mutableStateOf(profile.workAddress) }
    var homePoint by remember(profile.homeLat, profile.homeLon) {
        mutableStateOf(
            if (profile.homeLat != null && profile.homeLon != null) {
                GeoPoint(profile.homeLat, profile.homeLon)
            } else null
        )
    }
    var workPoint by remember(profile.workLat, profile.workLon) {
        mutableStateOf(
            if (profile.workLat != null && profile.workLon != null) {
                GeoPoint(profile.workLat, profile.workLon)
            } else null
        )
    }
    var locationsSaved by remember { mutableStateOf(false) }

    val apkPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            AppUpdateManager.stageUploadedApk(context, uri)
                .onSuccess { meta ->
                    stagedApk = meta
                    isErrorMsg = meta.packageName != context.packageName
                    updateMessage = if (meta.packageName != context.packageName) {
                        "Warning: Package (${meta.packageName}) differs from ${context.packageName}"
                    } else {
                        "Uploaded APK v${meta.versionName} (code ${meta.versionCode}) ready to install."
                    }
                }
                .onFailure { err ->
                    isErrorMsg = true
                    updateMessage = err.message ?: "Failed to load APK file."
                }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.85f),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 12.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Settings & Config",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "SafePath v$installedVersionName",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Settings"
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(14.dp))

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    // SECTION 1: ADD PEOPLE & CIRCLE MANAGEMENT
                    item {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Default.Group,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Add People & Circle",
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                    }

                                    Button(
                                        onClick = {
                                            onDismiss()
                                            onAddMemberClick()
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.height(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PersonAdd,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Add Member", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                // Circle Code Pill
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(
                                                text = "Circle Join Code",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = inviteCode,
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 18.sp,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }

                                        IconButton(onClick = { /* Copy */ }) {
                                            Icon(
                                                imageVector = Icons.Default.ContentCopy,
                                                contentDescription = "Copy Code",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                Text(
                                    text = "Circle Members (${members.size})",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                Spacer(modifier = Modifier.height(6.dp))

                                members.forEach { member ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(member.color),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = member.avatarInitials,
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = member.name,
                                            fontWeight = FontWeight.SemiBold,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = if (member.isSelf) "You" else "Paired",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        if (!member.isSelf) {
                                            IconButton(
                                                onClick = { onRemoveMember(member.id) },
                                                modifier = Modifier.size(24.dp).padding(start = 4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Delete,
                                                    contentDescription = "Remove Member",
                                                    tint = Color(0xFFD32F2F),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Saved Home and Work addresses also drive the quick destination buttons.
                    item {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Saved Locations",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "These addresses are used by Going Home and Going Out shortcuts.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                LocationAutocompleteField(
                                    value = homeAddress,
                                    onValueChange = {
                                        homeAddress = it
                                        homePoint = null
                                        locationsSaved = false
                                    },
                                    onLocationSelected = { address, point ->
                                        homeAddress = address
                                        homePoint = point
                                        locationsSaved = false
                                    },
                                    label = "Home address",
                                    placeholder = "Search for your home",
                                    leadingIcon = Icons.Default.LocationOn
                                )
                                LocationAutocompleteField(
                                    value = workAddress,
                                    onValueChange = {
                                        workAddress = it
                                        workPoint = null
                                        locationsSaved = false
                                    },
                                    onLocationSelected = { address, point ->
                                        workAddress = address
                                        workPoint = point
                                        locationsSaved = false
                                    },
                                    label = "Work address (optional)",
                                    placeholder = "Search for your workplace",
                                    leadingIcon = Icons.Default.LocationOn
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (locationsSaved) {
                                        Text(
                                            text = "Locations saved",
                                            color = MaterialTheme.colorScheme.primary,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    } else {
                                        Spacer(Modifier.width(1.dp))
                                    }
                                    Button(
                                        onClick = {
                                            onSaveLocations(
                                                homeAddress.trim(),
                                                homePoint,
                                                workAddress.trim(),
                                                workPoint
                                            )
                                            locationsSaved = true
                                        },
                                        enabled = homeAddress.isNotBlank(),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("Save locations")
                                    }
                                }
                            }
                        }
                    }

                    // SECTION 2: DESTINATION TEMPLATES SETUP
                    item {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Default.Place,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Destination Templates",
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            onDismiss()
                                            onNewTemplateClick()
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.height(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Add,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("New", fontSize = 11.sp)
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                templates.forEach { template ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 3.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Text(
                                                    text = "${template.icon} ${template.name}",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp
                                                )
                                                Text(
                                                    text = template.address,
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }

                                            if (template.id !in setOf("home", "work", "school")) {
                                                IconButton(
                                                    onClick = { onDeleteTemplate(template.id) },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Close,
                                                        contentDescription = "Delete destination",
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // SECTION 3: MANUAL VERSION UPDATE & ROLLBACK
                    item {
                        val dateFmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Default.SystemUpdate,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                text = "Manual Version Update & Rollback",
                                                fontWeight = FontWeight.Bold,
                                                style = MaterialTheme.typography.titleSmall
                                            )
                                            Text(
                                                text = "Installed: v$installedVersionName (code $installedVersionCode)",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                // 1. Download Latest Version URL
                                OutlinedTextField(
                                    value = downloadUrl,
                                    onValueChange = { downloadUrl = it },
                                    label = { Text("Latest Version Download URL") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            coroutineScope.launch {
                                                isDownloadingLatest = true
                                                isErrorMsg = false
                                                updateMessage = "Checking GitHub for the latest APK..."
                                                try {
                                                    AppUpdateManager.downloadLatestReleaseApk(context, downloadUrl)
                                                        .onSuccess { meta ->
                                                            stagedApk = meta
                                                            AppUpdateManager.backupCurrentApkForRollback(context)
                                                                .onSuccess {
                                                                    rollbackBackups = AppUpdateManager.getRollbackBackups(context)
                                                                }
                                                            AppUpdateManager.launchApkInstaller(context, meta.filePath)
                                                                .onSuccess {
                                                                    isErrorMsg = false
                                                                    updateMessage = "Downloaded v${meta.versionName}. Confirm the update in Android's installer."
                                                                }
                                                                .onFailure { err ->
                                                                    isErrorMsg = true
                                                                    updateMessage = err.message ?: "Could not open the installer."
                                                                }
                                                        }
                                                        .onFailure { err ->
                                                            isErrorMsg = true
                                                            updateMessage = err.message ?: "Download failed."
                                                        }
                                                } finally {
                                                    isDownloadingLatest = false
                                                }
                                            }
                                        },
                                        enabled = !isDownloadingLatest,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(if (isDownloadingLatest) "Downloading…" else "Download Latest", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }

                                    Button(
                                        onClick = {
                                            apkPickerLauncher.launch(
                                                arrayOf(
                                                    "application/vnd.android.package-archive",
                                                    "application/octet-stream",
                                                    "*/*"
                                                )
                                            )
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.UploadFile,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Upload APK File", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }

                                if (updateMessage != null) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = updateMessage!!,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        color = if (isErrorMsg) Color(0xFFC62828) else Color(0xFF2E7D32)
                                    )
                                }

                                // 2. Staged Uploaded APK Card
                                val staged = stagedApk
                                if (staged != null) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            val sizeMb = String.format(Locale.US, "%.1f MB", staged.sizeBytes / (1024.0 * 1024.0))
                                            Text(
                                                text = "Uploaded Update Ready: v${staged.versionName} (code ${staged.versionCode})",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = "${staged.fileName} • $sizeMb",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Button(
                                                    onClick = {
                                                        AppUpdateManager.backupCurrentApkForRollback(context)
                                                            .onSuccess {
                                                                rollbackBackups = AppUpdateManager.getRollbackBackups(context)
                                                            }
                                                        AppUpdateManager.launchApkInstaller(context, staged.filePath)
                                                            .onSuccess {
                                                                isErrorMsg = false
                                                                updateMessage = "Backed up v$installedVersionName and opened installer for v${staged.versionName}."
                                                            }
                                                            .onFailure { err ->
                                                                isErrorMsg = true
                                                                updateMessage = err.message
                                                            }
                                                    },
                                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.weight(1.4f)
                                                ) {
                                                    Text("Backup & Install", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                }
                                                OutlinedButton(
                                                    onClick = {
                                                        AppUpdateManager.clearStagedUpdate(context)
                                                        stagedApk = null
                                                        updateMessage = "Discarded uploaded APK."
                                                        isErrorMsg = false
                                                    },
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Text("Discard", fontSize = 11.sp)
                                                }
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Spacer(modifier = Modifier.height(10.dp))

                                // 3. Rollback Backups Section
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Default.Restore,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Rollback Backups",
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            AppUpdateManager.backupCurrentApkForRollback(context)
                                                .onSuccess { meta ->
                                                    rollbackBackups = AppUpdateManager.getRollbackBackups(context)
                                                    isErrorMsg = false
                                                    updateMessage = "Backed up v${meta.versionName} (code ${meta.versionCode}) for rollback."
                                                }
                                                .onFailure { err ->
                                                    isErrorMsg = true
                                                    updateMessage = err.message
                                                }
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.height(30.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Backup,
                                            contentDescription = null,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Backup Current", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                if (rollbackBackups.isEmpty()) {
                                    Text(
                                        text = "No rollback backup saved yet. A backup is created automatically before installing an uploaded APK, or tap 'Backup Current'.",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    rollbackBackups.forEach { backup ->
                                        val isLowerCode = backup.versionCode < installedVersionCode
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surface,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 3.dp)
                                        ) {
                                            Column(modifier = Modifier.padding(10.dp)) {
                                                Text(
                                                    text = "v${backup.versionName} (code ${backup.versionCode})",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 12.sp
                                                )
                                                Text(
                                                    text = "Saved ${dateFmt.format(Date(backup.timestampMs))}",
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                if (isLowerCode) {
                                                    Text(
                                                        text = "Note: Android requires saving to Downloads & uninstalling newer v$installedVersionName before downgrading.",
                                                        fontSize = 10.sp,
                                                        color = Color(0xFFE65100)
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(6.dp))
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    OutlinedButton(
                                                        onClick = {
                                                            AppUpdateManager.exportBackupToDownloads(context, backup)
                                                                .onSuccess { msg ->
                                                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                                                    isErrorMsg = false
                                                                    updateMessage = msg
                                                                }
                                                                .onFailure { err ->
                                                                    isErrorMsg = true
                                                                    updateMessage = err.message
                                                                }
                                                        },
                                                        shape = RoundedCornerShape(8.dp),
                                                        modifier = Modifier.weight(1f)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.SaveAlt,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(13.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(3.dp))
                                                        Text("Save APK", fontSize = 10.sp)
                                                    }

                                                    Button(
                                                        onClick = {
                                                            if (isLowerCode) {
                                                                AppUpdateManager.exportBackupToDownloads(context, backup)
                                                                Toast.makeText(
                                                                    context,
                                                                    "Saved ${backup.fileName} to Downloads. Uninstall current version then install from Downloads.",
                                                                    Toast.LENGTH_LONG
                                                                ).show()
                                                                AppUpdateManager.launchUninstallCurrentApp(context)
                                                            } else {
                                                                AppUpdateManager.launchApkInstaller(context, backup.filePath)
                                                                    .onFailure { err ->
                                                                        isErrorMsg = true
                                                                        updateMessage = err.message
                                                                    }
                                                            }
                                                        },
                                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE65100)),
                                                        shape = RoundedCornerShape(8.dp),
                                                        modifier = Modifier.weight(1f)
                                                    ) {
                                                        Text("Rollback", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // SECTION 4: LOCATION PERMISSIONS STATUS
                    item {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.LocationOn,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Location & Permissions",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                PermissionStatusRow(label = "GPS Location Permission", isActive = hasLocationPermission)
                                PermissionStatusRow(label = "Background Location Sync", isActive = hasLocationPermission)
                                PermissionStatusRow(label = "Supabase Realtime Sync", isActive = true)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Done", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun ChangelogItem(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = null,
            tint = Color(0xFF2E7D32),
            modifier = Modifier.size(14.dp).padding(top = 2.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun PermissionStatusRow(label: String, isActive: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (isActive) Color(0xFFE8F5E9) else Color(0xFFFFEBEE)
        ) {
            Text(
                text = if (isActive) "Active ✅" else "Off ❌",
                color = if (isActive) Color(0xFF2E7D32) else Color(0xFFC62828),
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}
