package com.example.agent

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract

data class SystemScanSnapshot(
    val deviceName: String,
    val androidVersion: String,
    val cpuAbi: String,
    val batterySummary: String,
    val ramSummary: String,
    val storageSummary: String,
    val networkSummary: String,
    val visibleAppsCount: Int,
    val sampleAppNames: List<String>,
    val scannedFolderFiles: Int = 0,
    val scannedFolderBytes: Long = 0L,
    val scannedFolderName: String? = null
) {
    fun toCompactContext(): String = buildString {
        appendLine("Device: $deviceName ($androidVersion, ABI: $cpuAbi)")
        appendLine("Battery: $batterySummary")
        appendLine("RAM: $ramSummary")
        appendLine("Storage: $storageSummary")
        appendLine("Network: $networkSummary")
        appendLine("Launchable Apps Indexed: $visibleAppsCount${if (sampleAppNames.isNotEmpty()) " (e.g. ${sampleAppNames.take(6).joinToString(", ")})" else ""}")
        if (scannedFolderName != null) {
            val mb = scannedFolderBytes / (1024 * 1024)
            append("User-Authorized Folder \"$scannedFolderName\": $scannedFolderFiles file(s) (~$mb MB)")
        }
    }
}

/**
 * Reads genuine Android hardware, storage, network, launchable app index (via Play-compliant
 * `<queries>` launcher intent), and optional user-selected SAF folder metadata.
 * Zero mock values, zero broad storage or QUERY_ALL_PACKAGES permissions.
 */
object DeviceTelemetryHelper {

    fun collectSummary(context: Context): String = runFullScan(context).toCompactContext()

    fun runFullScan(
        context: Context,
        folderUri: Uri? = null,
        folderLabel: String? = null
    ): SystemScanSnapshot {
        val (appsCount, sampleApps) = scanLaunchableApps(context)
        val (fileCount, totalBytes) = if (folderUri != null) {
            scanSafFolder(context, folderUri)
        } else {
            0 to 0L
        }
        return SystemScanSnapshot(
            deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            cpuAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown",
            batterySummary = readBattery(context),
            ramSummary = readRam(context),
            storageSummary = readStorage(),
            networkSummary = readNetwork(context),
            visibleAppsCount = appsCount,
            sampleAppNames = sampleApps,
            scannedFolderFiles = fileCount,
            scannedFolderBytes = totalBytes,
            scannedFolderName = folderLabel
        )
    }

    private fun scanLaunchableApps(context: Context): Pair<Int, List<String>> {
        return try {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
            val names = resolved
                .mapNotNull { runCatching { it.loadLabel(pm).toString() }.getOrNull() }
                .filter { it.isNotBlank() }
                .distinct()
                .sorted()
            names.size to names.take(12)
        } catch (_: Exception) {
            0 to emptyList()
        }
    }

    private fun scanSafFolder(context: Context, treeUri: Uri): Pair<Int, Long> {
        var count = 0
        var bytes = 0L
        return try {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val queue = ArrayDeque<String>()
            queue.add(rootDocId)
            var visitedDirs = 0
            val maxDirs = 24
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE
            )
            while (queue.isNotEmpty() && visitedDirs < maxDirs && count < 1000) {
                val currentId = queue.removeFirst()
                visitedDirs += 1
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentId)
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val mimeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
                    while (cursor.moveToNext()) {
                        val docId = cursor.getString(idIdx)
                        val mime = cursor.getString(mimeIdx)
                        val size = if (cursor.isNull(sizeIdx)) 0L else cursor.getLong(sizeIdx)
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            queue.add(docId)
                        } else {
                            count += 1
                            bytes += size.coerceAtLeast(0L)
                        }
                    }
                }
            }
            count to bytes
        } catch (_: Exception) {
            count to bytes
        }
    }

    private fun readBattery(context: Context): String {
        return try {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            if (level >= 0 && scale > 0) {
                val pct = (level * 100) / scale
                val stateLabel = if (isCharging) "charging" else "on battery"
                "$pct% ($stateLabel)"
            } else {
                "unavailable"
            }
        } catch (_: Exception) {
            "unavailable"
        }
    }

    private fun readRam(context: Context): String {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            val availMb = info.availMem / (1024 * 1024)
            val totalMb = info.totalMem / (1024 * 1024)
            val lowFlag = if (info.lowMemory) ", LOW MEMORY" else ""
            "$availMb MB free / $totalMb MB total$lowFlag"
        } catch (_: Exception) {
            "unavailable"
        }
    }

    private fun readStorage(): String {
        return try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val freeGb = (stat.availableBlocksLong * stat.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)
            val totalGb = (stat.blockCountLong * stat.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)
            "%.1f GB free / %.1f GB total".format(freeGb, totalGb)
        } catch (_: Exception) {
            "unavailable"
        }
    }

    private fun readNetwork(context: Context): String {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val active = cm.activeNetwork ?: return "offline"
            val caps = cm.getNetworkCapabilities(active) ?: return "offline"
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi connected"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data connected"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet connected"
                else -> "connected"
            }
        } catch (_: Exception) {
            "unavailable"
        }
    }
}
