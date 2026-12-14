package com.example.familylocator.utils

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

@Serializable
data class ApkPackageMeta(
    val filePath: String,
    val fileName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val sizeBytes: Long,
    val timestampMs: Long
)

object AppUpdateManager {

    private const val PREFS_NAME = "app_update_prefs"
    private const val KEY_DOWNLOAD_URL = "download_url"
    private const val KEY_STAGED_APK = "staged_apk_json"
    private const val KEY_ROLLBACK_LIST = "rollback_list_json"
    private const val DEFAULT_UPDATE_URL = "https://github.com/releases/latest"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun getInstalledVersion(context: Context): Pair<String, Long> {
        return try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val vName = info.versionName ?: "1.0"
            val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            Pair(vName, vCode)
        } catch (_: Exception) {
            Pair("1.0", 1L)
        }
    }

    fun getSavedDownloadUrl(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_DOWNLOAD_URL, DEFAULT_UPDATE_URL) ?: DEFAULT_UPDATE_URL
    }

    fun saveDownloadUrl(context: Context, url: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DOWNLOAD_URL, url.trim())
            .apply()
    }

    /**
     * Downloads an APK directly via DownloadManager when URL ends in .apk,
     * or opens the release download page in the browser.
     */
    fun downloadLatestVersion(context: Context, url: String): Result<String> {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
            return Result.failure(IllegalArgumentException("Enter a valid http/https download URL."))
        }
        saveDownloadUrl(context, cleanUrl)

        return try {
            if (cleanUrl.lowercase().substringBefore("?").endsWith(".apk")) {
                val request = DownloadManager.Request(Uri.parse(cleanUrl)).apply {
                    setTitle("SafePath Update")
                    setDescription("Downloading latest APK version...")
                    setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    setDestinationInExternalPublicDir(
                        Environment.DIRECTORY_DOWNLOADS,
                        "SafePath-latest.apk"
                    )
                    setMimeType("application/vnd.android.package-archive")
                }
                val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                dm.enqueue(request)
                Result.success("Downloading APK to Downloads folder. Once complete, tap 'Upload APK File' below.")
            } else {
                val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(cleanUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(browserIntent)
                Result.success("Opened download page. After downloading the .apk, tap 'Upload APK File' below.")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun getStagedUpdate(context: Context): ApkPackageMeta? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_STAGED_APK, null) ?: return null
        return try {
            val meta = json.decodeFromString<ApkPackageMeta>(raw)
            if (File(meta.filePath).exists()) meta else null
        } catch (_: Exception) {
            null
        }
    }

    fun clearStagedUpdate(context: Context) {
        val staged = getStagedUpdate(context)
        staged?.let { File(it.filePath).delete() }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_STAGED_APK)
            .apply()
    }

    /**
     * Copies a user-selected APK file into internal updates storage and reads its version info.
     */
    fun stageUploadedApk(context: Context, uri: Uri): Result<ApkPackageMeta> {
        return try {
            val updatesDir = File(context.filesDir, "updates").apply { mkdirs() }
            val destFile = File(updatesDir, "manual_update_${System.currentTimeMillis()}.apk")

            // Clean old staged files
            updatesDir.listFiles()?.forEach { it.delete() }

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return Result.failure(IllegalStateException("Unable to open selected file."))

            val pm = context.packageManager
            val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(destFile.absolutePath, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(destFile.absolutePath, 0)
            } ?: run {
                destFile.delete()
                return Result.failure(IllegalArgumentException("Selected file is not a valid Android APK."))
            }

            val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                archiveInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                archiveInfo.versionCode.toLong()
            }

            val meta = ApkPackageMeta(
                filePath = destFile.absolutePath,
                fileName = destFile.name,
                packageName = archiveInfo.packageName ?: context.packageName,
                versionName = archiveInfo.versionName ?: "Unknown",
                versionCode = vCode,
                sizeBytes = destFile.length(),
                timestampMs = System.currentTimeMillis()
            )

            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_STAGED_APK, json.encodeToString(meta))
                .apply()

            Result.success(meta)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Saves a copy of the currently running APK into rollback storage so the user can restore it.
     */
    fun backupCurrentApkForRollback(context: Context): Result<ApkPackageMeta> {
        return try {
            val sourcePath = context.applicationInfo.sourceDir
            val sourceFile = File(sourcePath)
            if (!sourceFile.exists()) {
                return Result.failure(IllegalStateException("Installed APK source not found."))
            }

            val (vName, vCode) = getInstalledVersion(context)
            val rollbackDir = File(context.filesDir, "rollback").apply { mkdirs() }
            val backupFile = File(rollbackDir, "SafePath_v${vName}_c${vCode}.apk")

            FileInputStream(sourceFile).use { input ->
                FileOutputStream(backupFile).use { output ->
                    input.copyTo(output)
                }
            }

            val meta = ApkPackageMeta(
                filePath = backupFile.absolutePath,
                fileName = backupFile.name,
                packageName = context.packageName,
                versionName = vName,
                versionCode = vCode,
                sizeBytes = backupFile.length(),
                timestampMs = System.currentTimeMillis()
            )

            val existing = getRollbackBackups(context).filterNot { it.versionCode == vCode && it.versionName == vName }
            val updated = (listOf(meta) + existing).take(5)
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_ROLLBACK_LIST, json.encodeToString(updated))
                .apply()

            Result.success(meta)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun getRollbackBackups(context: Context): List<ApkPackageMeta> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_ROLLBACK_LIST, null) ?: return emptyList()
        return try {
            json.decodeFromString<List<ApkPackageMeta>>(raw).filter { File(it.filePath).exists() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else true
    }

    fun openUnknownSourcesSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun launchApkInstaller(context: Context, apkPath: String): Result<Unit> {
        val file = File(apkPath)
        if (!file.exists()) {
            return Result.failure(IllegalStateException("APK file not found."))
        }
        if (!canInstallPackages(context)) {
            openUnknownSourcesSettings(context)
            return Result.failure(IllegalStateException("Please allow installing unknown apps for SafePath, then tap Install again."))
        }

        return try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Exports a rollback APK to the public Downloads folder so it remains accessible
     * if the user needs to uninstall a newer version before installing an older versionCode.
     */
    fun exportBackupToDownloads(context: Context, backup: ApkPackageMeta): Result<String> {
        val file = File(backup.filePath)
        if (!file.exists()) return Result.failure(IllegalStateException("Backup APK file not found."))

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, backup.fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return Result.failure(IllegalStateException("Failed to create file in Downloads."))

                resolver.openOutputStream(itemUri)?.use { out ->
                    FileInputStream(file).use { input -> input.copyTo(out) }
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)
                Result.success("Saved ${backup.fileName} to Downloads.")
            } else {
                @Suppress("DEPRECATION")
                val dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                val outFile = File(dlDir, backup.fileName)
                FileInputStream(file).use { input ->
                    FileOutputStream(outFile).use { out -> input.copyTo(out) }
                }
                Result.success("Saved ${backup.fileName} to Downloads.")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun launchUninstallCurrentApp(context: Context) {
        val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:${context.packageName}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
