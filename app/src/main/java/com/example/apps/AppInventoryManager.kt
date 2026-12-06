package com.example.apps

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import com.example.data.db.AppTrafficStatEntity
import com.example.data.model.AppScanLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledAppInfo(
    val packageName: String,
    val appName: String,
    val isSystemApp: Boolean,
    val icon: Drawable?,
    val scanLabel: AppScanLabel = AppScanLabel.NOT_ENOUGH_DATA,
    val observedAdDomains: List<String> = emptyList(),
    val observedTrackerDomains: List<String> = emptyList(),
    val totalRequests: Long = 0L,
    val blockedRequests: Long = 0L
)

class AppInventoryManager(private val context: Context) {

    /**
     * Discovers installed apps compliant with Android 11+ <queries> visibility
     * (without requesting QUERY_ALL_PACKAGES), and enriches each app ONLY with
     * genuinely observed domain statistics — never guessing from package/app names.
     */
    suspend fun scanInstalledApps(
        trafficStats: Map<String, AppTrafficStatEntity>
    ): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val discoveredPackages = LinkedHashMap<String, ApplicationInfo>()

        // 1. Launcher apps
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val launcherActivities = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcherIntent, 0)
        }
        for (ri in launcherActivities) {
            val ai = ri.activityInfo?.applicationInfo ?: continue
            if (ai.packageName != context.packageName) {
                discoveredPackages[ai.packageName] = ai
            }
        }

        // 2. Browsers / HTTP handlers visible via <queries>
        val webIntent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com"))
        val webActivities = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(webIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(webIntent, 0)
        }
        for (ri in webActivities) {
            val ai = ri.activityInfo?.applicationInfo ?: continue
            if (ai.packageName != context.packageName) {
                discoveredPackages[ai.packageName] = ai
            }
        }

        // 3. Also include any visible installed packages returned by getInstalledApplications
        val installed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledApplications(0)
        }
        for (ai in installed) {
            if (ai.packageName != context.packageName) {
                discoveredPackages.putIfAbsent(ai.packageName, ai)
            }
        }

        discoveredPackages.values.map { ai ->
            val pkg = ai.packageName
            val label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(pkg)
            val isSys = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val icon = runCatching { pm.getApplicationIcon(ai) }.getOrNull()
            val stat = trafficStats[pkg]

            val adDomains = stat?.observedAdDomainsCsv
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?: emptyList()
            val trackerDomains = stat?.observedTrackerDomainsCsv
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?: emptyList()

            val total = stat?.totalRequests ?: 0L
            val scanLabel = when {
                adDomains.isNotEmpty() -> AppScanLabel.POSSIBLE_AD_DOMAINS
                trackerDomains.isNotEmpty() -> AppScanLabel.POSSIBLE_TRACKERS
                total >= 5L -> AppScanLabel.NO_KNOWN_AD_DOMAINS_DETECTED
                else -> AppScanLabel.NOT_ENOUGH_DATA
            }

            InstalledAppInfo(
                packageName = pkg,
                appName = label,
                isSystemApp = isSys,
                icon = icon,
                scanLabel = scanLabel,
                observedAdDomains = adDomains,
                observedTrackerDomains = trackerDomains,
                totalRequests = total,
                blockedRequests = stat?.blockedRequests ?: 0L
            )
        }.sortedWith(
            compareByDescending<InstalledAppInfo> { it.blockedRequests }
                .thenBy { it.appName.lowercase() }
        )
    }
}
