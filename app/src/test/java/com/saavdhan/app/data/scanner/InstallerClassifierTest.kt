package com.saavdhan.app.data.scanner

import com.saavdhan.app.domain.model.InstallSource
import org.junit.Assert.assertEquals
import org.junit.Test

/** Characterization tests for the installer package → InstallSource mapping. Pure logic, no PackageManager. */
class InstallerClassifierTest {

    @Test
    fun `Google Play Store is PLAY_STORE`() {
        assertEquals(InstallSource.PLAY_STORE, InstallerClassifier.classify("com.android.vending"))
    }

    @Test
    fun `null installer (direct APK installation) is SIDELOADED`() {
        assertEquals(InstallSource.SIDELOADED, InstallerClassifier.classify(null))
    }

    @Test
    fun `Android package installer is SIDELOADED`() {
        assertEquals(InstallSource.SIDELOADED, InstallerClassifier.classify("com.android.packageinstaller"))
    }

    @Test
    fun `Google package installer is SIDELOADED`() {
        assertEquals(InstallSource.SIDELOADED, InstallerClassifier.classify("com.google.android.packageinstaller"))
    }

    @Test
    fun `Xiaomi (MIUI) package installer is SIDELOADED`() {
        assertEquals(InstallSource.SIDELOADED, InstallerClassifier.classify("com.miui.packageinstaller"))
    }

    @Test
    fun `Samsung package installer is SIDELOADED`() {
        assertEquals(InstallSource.SIDELOADED, InstallerClassifier.classify("com.samsung.android.packageinstaller"))
    }

    @Test
    fun `Oppo file manager installer is SIDELOADED`() {
        assertEquals(InstallSource.SIDELOADED, InstallerClassifier.classify("com.coloros.filemanager"))
    }

    @Test
    fun `Tecno file manager installer is SIDELOADED`() {
        assertEquals(InstallSource.SIDELOADED, InstallerClassifier.classify("com.transsion.packageinstaller"))
    }

    @Test
    fun `well-known stores are OTHER_STORE`() {
        listOf("com.amazon.venezia", "com.sec.android.app.samsungapps", "org.fdroid.fdroid").forEach {
            assertEquals(it, InstallSource.OTHER_STORE, InstallerClassifier.classify(it))
        }
    }

    @Test
    fun `an app installed by another ordinary app is SIDELOADED (two-stage scam)`() {
        // The fake wedding invite installs the real spyware: the "installer" is the scam app.
        assertEquals(InstallSource.SIDELOADED, InstallerClassifier.classify("com.wedding.invite"))
    }

    @Test
    fun `an unlisted installer built into the phone is OTHER_STORE (maker's own store)`() {
        assertEquals(InstallSource.OTHER_STORE, InstallerClassifier.classify("com.maker.store", installerIsSystemApp = true))
    }

    @Test
    fun `built-in file openers and installers are SIDELOADED even though they are system apps`() {
        listOf("com.google.android.apps.nbu.files", "com.android.shell", "com.miui.global.packageinstaller").forEach {
            assertEquals(it, InstallSource.SIDELOADED, InstallerClassifier.classify(it, installerIsSystemApp = true))
        }
    }

    @Test
    fun `WhatsApp as installer is SIDELOADED (messenger)`() {
        assertEquals(InstallSource.SIDELOADED, InstallerClassifier.classify("com.whatsapp"))
    }

    @Test
    fun `WhatsApp Business as installer is SIDELOADED`() {
        assertEquals(InstallSource.SIDELOADED, InstallerClassifier.classify("com.whatsapp.w4b"))
    }
}
