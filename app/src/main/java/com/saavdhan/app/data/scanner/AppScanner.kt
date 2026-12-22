package com.saavdhan.app.data.scanner

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import com.saavdhan.app.BuildConfig
import com.saavdhan.app.domain.allowlist.KnownApps
import com.saavdhan.app.domain.model.InstallSource
import com.saavdhan.app.domain.model.RiskAssessment
import com.saavdhan.app.domain.model.ScannedApp
import com.saavdhan.app.domain.risk.RiskEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One app plus the verdict the brain reached about it. */
data class AssessedApp(
    val app: ScannedApp,
    val assessment: RiskAssessment
)

/** The outcome of a whole scan: every app assessed (scariest first), and whether the scan was limited. */
data class ScanResult(
    val apps: List<AssessedApp>,
    val partial: Boolean
)

/** Result of [resilientPackageFetch]: the items we got, and whether we had to give up on some. */
internal data class FetchOutcome<T>(val items: List<T>, val partial: Boolean)

/**
 * Resilient package listing — the fix for a silent total scan failure on cheap phones with many apps.
 *
 * The fast path is one bulk call ([bulk]) that loads every app with heavy data (permissions,
 * signatures, activities). On a budget phone with hundreds of apps that single Binder reply can
 * exceed the 1 MB limit and fail in TWO ways: it throws (AOSP), OR some OEM ROMs (MIUI/ColorOS)
 * SILENTLY truncate the list and return fewer apps with no error — the worst case for a security
 * scanner, because it looks like success.
 *
 * So we take a cheap [names] count first (flags=0 → tiny per-app payload, fits the limit), then try
 * [bulk]. We trust the bulk result only if it didn't throw AND returned at least [trustRatio] of the
 * names. Otherwise we fall back to fetching each app individually via [perName] (one bounded Binder
 * call each), skipping any that fail and reporting `partial = true`. When [nameOf] is given, the few
 * apps a trusted bulk result left out are fetched one by one, so none is dropped in silence.
 *
 * Pure and Android-free (generic over T) so every branch is unit-tested on the JVM without a device.
 */
internal fun <T> resilientPackageFetch(
    names: () -> List<String>,
    bulk: () -> List<T>,
    perName: (String) -> T?,
    trustRatio: Double = 0.95,
    nameOf: ((T) -> String)? = null
): FetchOutcome<T> {
    val keys = try {
        names()
    } catch (e: Exception) {
        // Even the cheap listing failed; we can't see the apps. Report nothing, but flag it.
        return FetchOutcome(emptyList(), partial = true)
    }
    val bulkItems = try {
        bulk()
    } catch (e: Exception) {
        null
    }
    if (bulkItems != null && bulkItems.size >= keys.size * trustRatio) {
        if (nameOf == null) return FetchOutcome(bulkItems, partial = false)
        // "At least 95%" could still hide one scam app on a 300-app phone. Fetch exactly the
        // missing ones. One we still can't read was usually uninstalled a moment ago: not partial.
        val got = bulkItems.mapTo(HashSet()) { nameOf(it) }
        return FetchOutcome(bulkItems + keys.filter { it !in got }.mapNotNull { perName(it) }, partial = false)
    }
    val recovered = keys.mapNotNull { perName(it) }
    return FetchOutcome(recovered, partial = recovered.size < keys.size)
}

/**
 * Reads the real facts about installed apps using Android's public APIs (no root needed) and runs
 * each through [RiskEngine]. This is the only place that talks to Android's package system.
 */
class AppScanner(private val context: Context) {

    private val pm: PackageManager = context.packageManager

    /**
     * @param includeDemoFixtures inject the fake demo threats on emulator debug builds (UI
     * exercise). The watchdog passes false: its baseline must contain only REAL packages, or the
     * decoyapp test fixture (same package name as a demo entry) could never alert as "new".
     */
    suspend fun scan(includeDemoFixtures: Boolean = true): ScanResult = withContext(Dispatchers.IO) {
        val accessibilityPackages = orEmpty { enabledAccessibilityPackages() }
        val adminPackages = orEmpty { activeDeviceAdminPackages() }
        val notificationListenerPackages = orEmpty { enabledNotificationListenerPackages() }
        val myPackage = context.packageName

        // Resilient fetch: one fast bulk call, but degrade to a per-package fetch (and mark the scan
        // partial) if that call fails or is silently truncated on a budget phone with many apps.
        val packages = resilientPackageFetch(
            names = { lightweightPackageNames() },
            bulk = { bulkInstalledPackages() },
            perName = { name ->
                try {
                    packageInfo(name)
                } catch (e: Exception) {
                    null
                }
            },
            nameOf = { it.packageName }
        )
        // No phone has zero apps. Fail loudly (the UI offers "try again", the watchdog retries)
        // rather than reporting "no dangerous apps found" about a phone we never saw.
        check(packages.items.isNotEmpty()) { "The phone returned no installed apps" }

        val assessed = packages.items
            .mapNotNull { info ->
                try {
                    assessInfo(info, accessibilityPackages, adminPackages, notificationListenerPackages, myPackage)
                } catch (e: Exception) {
                    // Skip packages that fail to assess; don't crash the whole scan
                    null
                }
            }
            .toMutableList()

        // On an emulator there is no real malware, so add demo threats to exercise the UI.
        if (includeDemoFixtures && BuildConfig.DEBUG && isEmulator()) assessed += demoApps()

        // Scariest first, and de-duplicated by package: a package name must be unique in the list
        // (the UI uses it as a stable key, and a duplicate would otherwise crash the results list).
        val sorted = assessed
            .sortedByDescending { it.assessment.level.ordinal }
            .distinctBy { it.app.packageName }

        // Partial if visibility is restricted (Play policy / OEM) OR the fetch had to skip apps.
        val isPartial = !canQueryAllPackages() || packages.partial
        ScanResult(apps = sorted, partial = isPartial)
    }

    /**
     * Assess ONE app by package name. Used by the background watchdog when a new app is installed.
     * Returns null if the package can't be read or is our own app.
     */
    suspend fun assessSingle(packageName: String): AssessedApp? = withContext(Dispatchers.IO) {
        if (packageName == context.packageName) return@withContext null
        val info = packageInfo(packageName) ?: return@withContext null
        assessInfo(
            info,
            orEmpty { enabledAccessibilityPackages() },
            orEmpty { activeDeviceAdminPackages() },
            orEmpty { enabledNotificationListenerPackages() },
            context.packageName
        )
    }

    /**
     * The one honest answer to "is it gone?". [assessSingle] also returns null when an app merely
     * can't be read, and telling someone their spyware was removed when it wasn't is the worst
     * mistake we could make. So only Android's explicit "no such app" counts as gone.
     */
    fun isInstalled(packageName: String): Boolean = try {
        pm.getPackageInfo(packageName, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    } catch (e: Exception) {
        true
    }

    /** True for the pretend threats [scan] adds on an emulator debug build. */
    fun isDemoFixture(packageName: String): Boolean =
        BuildConfig.DEBUG && isEmulator() && demoApps().any { it.app.packageName == packageName }

    private fun orEmpty(read: () -> Set<String>): Set<String> = try {
        read()
    } catch (e: Exception) {
        emptySet()
    }

    /** Build the facts for one package and run the brain over them. Shared by full and single scans. */
    private fun assessInfo(
        info: PackageInfo,
        accessibilityPackages: Set<String>,
        adminPackages: Set<String>,
        notificationListenerPackages: Set<String>,
        myPackage: String
    ): AssessedApp? {
        val appInfo = info.applicationInfo ?: return null
        val pkg = info.packageName
        if (pkg == myPackage) return null // never flag ourselves

        val label = pm.getApplicationLabel(appInfo).toString()
        val isSystem = isSystemApp(appInfo)
        var src = installSource(pkg)
        val originatingPkg = getOriginatingPackage(pkg)

        val rawInstaller = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(pkg).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(pkg)
            }
        } catch (e: Exception) {
            null
        }

        val isMessenger = originatingPkg in KnownApps.MESSENGERS || rawInstaller in KnownApps.MESSENGERS

        if (isMessenger && src != InstallSource.PLAY_STORE) {
            src = InstallSource.SIDELOADED
        }

        val hashes = getSignatureHashes(info)

        var impersonates = KnownApps.isImpersonating(label, pkg, isSystem, src)

        // Task Affinity hijacking check (only for sideloaded)
        if (src == InstallSource.SIDELOADED) {
            info.activities?.forEach { activity ->
                val affinity = activity.taskAffinity
                if (affinity != null && affinity != pkg) {
                    if (affinity.startsWith("com.android.settings")) {
                        impersonates = true
                    }
                }
            }
        }

        val scanned = ScannedApp(
            packageName = pkg,
            label = label,
            installSource = src,
            isSystemApp = isSystem,
            hasAccessibilityEnabled = pkg in accessibilityPackages,
            isDeviceAdmin = pkg in adminPackages,
            requestsSms = requestsSms(info),
            smsGranted = smsGranted(info),
            hasNotificationListener = pkg in notificationListenerPackages,
            hasHiddenIcon = !isSystem && pm.getLaunchIntentForPackage(pkg) == null,
            impersonatesSystemApp = impersonates,
            firstInstallTimeMillis = info.firstInstallTime,
            signatureHashes = hashes,
            originatingPackage = originatingPkg,
            isFromMessenger = isMessenger,
            requestsInstallPackages = requestsInstallPackages(info),
            declaresAccessibilityService = declaresAccessibilityService(info)
        )
        return AssessedApp(scanned, RiskEngine.assess(scanned))
    }

    // --- Reading the phone -------------------------------------------------------------------

    /** Check if we can see all installed packages (QUERY_ALL_PACKAGES is granted and not restricted by OEM/Play). */
    private fun canQueryAllPackages(): Boolean {
        // Package-visibility filtering arrived in Android 11 (API 30). Before that, apps could
        // always see every installed package, and QUERY_ALL_PACKAGES isn't even a known permission
        // (checkSelfPermission would wrongly report DENIED on API < 30). So below R, never partial.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return true
        val permission = ContextCompat.checkSelfPermission(context, Manifest.permission.QUERY_ALL_PACKAGES)
        return permission == PackageManager.PERMISSION_GRANTED
    }

    /** The fast path: one bulk call loading every app with the heavy data the brain needs. */
    @Suppress("DEPRECATION")
    private fun bulkInstalledPackages(): List<PackageInfo> {
        // GET_SERVICES grows the Binder payload, but resilientPackageFetch already degrades to
        // per-package fetches if the bulk reply fails or truncates, so no new failure mode.
        val flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNATURES or PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong() or PackageManager.GET_SIGNING_CERTIFICATES.toLong() or PackageManager.GET_ACTIVITIES.toLong() or PackageManager.GET_SERVICES.toLong())
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getInstalledPackages(PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES)
        } else {
            pm.getInstalledPackages(flags)
        }
    }

    /**
     * The cheap pass: just package names, no heavy data, so the reply stays well under the Binder
     * limit even on a phone with hundreds of apps. Gives us an authoritative count (to spot a
     * silently-truncated bulk call) and the names to fetch one-by-one on the fallback path.
     */
    @Suppress("DEPRECATION")
    private fun lightweightPackageNames(): List<String> {
        val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
        } else {
            pm.getInstalledPackages(0)
        }
        return list.map { it.packageName }
    }

    /**
     * Everything we can read about one app. An app can stuff its manifest until the full answer is
     * too big for Android to deliver; without the retry it would drop out of the scan unseen. So on
     * failure ask for less: permissions only (enough for most signals), then the bare minimum.
     */
    @Suppress("DEPRECATION")
    private fun packageInfo(packageName: String): PackageInfo? = try {
        fullPackageInfo(packageName)
    } catch (e: PackageManager.NameNotFoundException) {
        null
    } catch (e: Exception) {
        try {
            pm.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
        } catch (e: PackageManager.NameNotFoundException) {
            null
        } catch (e: Exception) {
            pm.getPackageInfo(packageName, 0)
        }
    }

    @Suppress("DEPRECATION")
    private fun fullPackageInfo(packageName: String): PackageInfo {
        val flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNATURES or PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong() or PackageManager.GET_SIGNING_CERTIFICATES.toLong() or PackageManager.GET_ACTIVITIES.toLong() or PackageManager.GET_SERVICES.toLong()))
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES)
        } else {
            pm.getPackageInfo(packageName, flags)
        }
    }

    @Suppress("DEPRECATION")
    private fun getSignatureHashes(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo
            if (signingInfo == null) return emptySet()
            if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            }
        } else {
            info.signatures
        }

        if (signatures == null) return emptySet()

        val md = java.security.MessageDigest.getInstance("SHA-256")
        return signatures.map { sig ->
            val hash = md.digest(sig.toByteArray())
            hash.joinToString("") { "%02X".format(it) }
        }.toSet()
    }

    private fun enabledAccessibilityPackages(): Set<String> {
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        return am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .mapNotNull { it.resolveInfo?.serviceInfo?.packageName }
            .toSet()
    }

    private fun activeDeviceAdminPackages(): Set<String> {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        return dpm.activeAdmins?.map { it.packageName }?.toSet() ?: emptySet()
    }

    private fun enabledNotificationListenerPackages(): Set<String> {
        // Colon-separated flattened ComponentNames, e.g. "com.foo/com.foo.Listener:com.bar/..."
        val flat = android.provider.Settings.Secure.getString(
            context.contentResolver, "enabled_notification_listeners"
        ) ?: return emptySet()
        return flat.split(':').mapNotNull {
            android.content.ComponentName.unflattenFromString(it)?.packageName
        }.toSet()
    }

    @Suppress("DEPRECATION")
    private fun installSource(packageName: String): InstallSource {
        val installer: String? = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(packageName).installingPackageName
            } else {
                pm.getInstallerPackageName(packageName)
            }
        } catch (e: Exception) {
            null
        }
        // A maker's own store comes built into the phone; a scam app posing as an installer doesn't.
        val installerIsSystem = installer != null && try {
            isSystemApp(pm.getApplicationInfo(installer, 0))
        } catch (e: Exception) {
            false
        }
        return InstallerClassifier.classify(installer, installerIsSystem)
    }

    @Suppress("DEPRECATION")
    private fun getOriginatingPackage(packageName: String): String? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val info = pm.getInstallSourceInfo(packageName)
                info.originatingPackageName ?: info.initiatingPackageName
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    private val smsPermissions = setOf(
        android.Manifest.permission.RECEIVE_SMS,
        android.Manifest.permission.READ_SMS,
        android.Manifest.permission.SEND_SMS // trojans send fraud SMS/UPI requests from the victim's number
    )

    private fun requestsSms(info: PackageInfo): Boolean =
        info.requestedPermissions?.any { it in smsPermissions } == true

    /** The two-stage dropper tell: the app asks for the power to install OTHER apps. */
    private fun requestsInstallPackages(info: PackageInfo): Boolean =
        info.requestedPermissions?.any {
            it == android.Manifest.permission.REQUEST_INSTALL_PACKAGES ||
                it == android.Manifest.permission.INSTALL_PACKAGES // system-only, but a scam APK requesting it is still a tell
        } == true

    /**
     * True if the manifest declares any Accessibility Service. Whether it's switched ON is a
     * separate, live fact (enabledAccessibilityPackages); this catches the app at install time,
     * before the victim is talked into enabling it.
     */
    private fun declaresAccessibilityService(info: PackageInfo): Boolean =
        info.services?.any {
            it.permission == android.Manifest.permission.BIND_ACCESSIBILITY_SERVICE
        } == true

    private fun smsGranted(info: PackageInfo): Boolean {
        val requested = info.requestedPermissions ?: return false
        val flags = info.requestedPermissionsFlags ?: return false
        for (i in requested.indices) {
            val isSms = requested[i] in smsPermissions
            val granted = (flags[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
            if (isSms && granted) return true
        }
        return false
    }

    private fun isSystemApp(info: ApplicationInfo): Boolean {
        val mask = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
        return (info.flags and mask) != 0
    }

    // --- Emulator detection ------------------------------------------------------------------

    private fun isEmulator(): Boolean {
        return Build.HARDWARE.contains("ranchu") ||
            Build.HARDWARE.contains("goldfish") ||
            Build.FINGERPRINT.startsWith("generic") ||
            Build.PRODUCT.contains("sdk_gphone")
    }

    // --- Demo data (debug builds on emulator only) -------------------------------------------

    private fun demoApps(): List<AssessedApp> {
        val now = System.currentTimeMillis()
        val demo = listOf(
            ScannedApp(
                packageName = "com.demo.systemupdate",
                label = "System Update",
                installSource = InstallSource.SIDELOADED,
                isSystemApp = false,
                hasAccessibilityEnabled = true,
                isDeviceAdmin = true,
                requestsSms = true,
                smsGranted = true,
                hasNotificationListener = true,
                hasHiddenIcon = true,
                impersonatesSystemApp = true,
                firstInstallTimeMillis = now,
                originatingPackage = "com.whatsapp",
                isFromMessenger = true
            ),
            ScannedApp(
                packageName = "com.demo.fastcash",
                label = "Fast Cash Loan",
                installSource = InstallSource.SIDELOADED,
                isSystemApp = false,
                hasAccessibilityEnabled = true,
                isDeviceAdmin = false,
                requestsSms = true,
                smsGranted = true,
                hasHiddenIcon = false,
                impersonatesSystemApp = false,
                firstInstallTimeMillis = now
            ),
            // The 2026 flagship scenario: a wedding-invite APK fresh off WhatsApp, NOTHING
            // granted yet — caught by name, dropper permission, and declared (off) Accessibility.
            ScannedApp(
                packageName = "com.demo.weddinginvite",
                label = "Wedding Invitation",
                installSource = InstallSource.SIDELOADED,
                isSystemApp = false,
                hasAccessibilityEnabled = false,
                isDeviceAdmin = false,
                requestsSms = true,
                smsGranted = false,
                hasHiddenIcon = false,
                impersonatesSystemApp = false,
                firstInstallTimeMillis = now,
                originatingPackage = "com.whatsapp",
                isFromMessenger = true,
                requestsInstallPackages = true,
                declaresAccessibilityService = true
            )
        )
        return demo.map { AssessedApp(it, RiskEngine.assess(it)) }
    }
}
