package com.saavdhan.app.data.scanner

import com.saavdhan.app.domain.allowlist.KnownApps
import com.saavdhan.app.domain.model.InstallSource

/**
 * Pure logic for classifying app install source from the installer package name.
 * Extracted here so the mapping is testable without PackageManager.
 */
object InstallerClassifier {

    /** Real app stores a user may have installed themselves. Phone makers' own stores are listed
     *  too, although [classify] also accepts any installer that came built into the phone. */
    private val KNOWN_STORES = setOf(
        "com.amazon.venezia", // Amazon Appstore
        "com.sec.android.app.samsungapps", // Samsung Galaxy Store
        "com.xiaomi.mipicks", // Xiaomi GetApps (global)
        "com.xiaomi.market", // Xiaomi GetApps
        "com.heytap.market", // Oppo / Realme / OnePlus App Market
        "com.oppo.market", // older Oppo App Market
        "com.vivo.appstore", // Vivo V-Appstore
        "com.huawei.appmarket", // Huawei AppGallery
        "com.indus.appstore", // Indus Appstore (PhonePe, India)
        "org.fdroid.fdroid", // F-Droid
        "org.fdroid.basic", // F-Droid Basic
        "com.aurora.store" // Aurora Store
    )

    /** Built-in tools that open an APK file the user already has: sideloading, not a store. */
    private val FILE_OPENERS = setOf(
        "com.android.shell", // adb install
        "com.android.chrome",
        "com.google.android.documentsui",
        "com.android.documentsui",
        "com.google.android.apps.nbu.files", // Files by Google
        "com.sec.android.app.myfiles", // Samsung My Files
        "com.mi.android.globalFileexplorer", // Xiaomi File Manager
        "com.coloros.filemanager" // Oppo/Realme file manager
    )

    /**
     * Map an installer package name to an InstallSource.
     *
     * Anything we don't recognise counts as SIDELOADED. That matters: a two-stage scam uses its
     * harmless-looking first app to install the real spyware, so the spyware's "installer" is the
     * scam app itself. Calling that a store would switch off most of the danger checks.
     *
     * @param installer the package that installed the app (from pm.getInstallSourceInfo() or null)
     * @param installerIsSystemApp true if that installer came built into the phone (maker's store)
     */
    fun classify(installer: String?, installerIsSystemApp: Boolean = false): InstallSource = when {
        installer == null -> InstallSource.SIDELOADED
        installer == "com.android.vending" -> InstallSource.PLAY_STORE
        installer in KnownApps.MESSENGERS -> InstallSource.SIDELOADED
        "packageinstaller" in installer -> InstallSource.SIDELOADED // the "install this APK?" screen, every maker
        installer in FILE_OPENERS -> InstallSource.SIDELOADED
        installer in KNOWN_STORES || installerIsSystemApp -> InstallSource.OTHER_STORE
        else -> InstallSource.SIDELOADED
    }
}
