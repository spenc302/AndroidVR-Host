package com.androidvrhost.apps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build

/** Lists launcher apps and detects activities advertising the Khronos immersive-HMD category. */
class InstalledAppCatalog(private val context: Context) {
    fun listLaunchableApps(): List<InstalledAndroidApp> {
        val packageManager = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val xrIntent = Intent(Intent.ACTION_MAIN).addCategory(IMMERSIVE_HMD_CATEGORY)
        val xrPackages = query(packageManager, xrIntent)
            .mapNotNull { it.activityInfo?.packageName }
            .toSet()

        return query(packageManager, launcherIntent).mapNotNull { resolveInfo ->
            val activity = resolveInfo.activityInfo ?: return@mapNotNull null
            val packageName = activity.packageName
            if (packageName == context.packageName) return@mapNotNull null
            val label = resolveInfo.loadLabel(packageManager)?.toString()?.trim()
                ?.takeIf { it.isNotEmpty() } ?: packageName
            InstalledAndroidApp(
                packageName,
                label,
                resolveInfo.loadIcon(packageManager),
                packageName in xrPackages
            )
        }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
    }

    private fun query(packageManager: PackageManager, intent: Intent): List<ResolveInfo> =
        if (Build.VERSION.SDK_INT >= 33) {
            packageManager.queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }

    companion object {
        private const val IMMERSIVE_HMD_CATEGORY =
            "org.khronos.openxr.intent.category.IMMERSIVE_HMD"
    }
}
