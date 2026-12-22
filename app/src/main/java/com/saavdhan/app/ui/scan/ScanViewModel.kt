package com.saavdhan.app.ui.scan

import android.app.Application
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.saavdhan.app.data.scanner.AppScanner
import com.saavdhan.app.data.scanner.AssessedApp
import com.saavdhan.app.data.scanner.ScanResult
import com.saavdhan.app.data.trust.UserTrustStore
import com.saavdhan.app.domain.model.RiskLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The scan states the home screen can be in. */
sealed interface ScanState {
    data object Idle : ScanState
    data object Scanning : ScanState
    data class Done(val result: ScanResult) : ScanState
    data object Error : ScanState
}

/** What the detail screen can show for one app. */
sealed interface DetailState {
    data object Loading : DetailState
    data class Found(val item: AssessedApp) : DetailState

    /** Android confirmed the app is no longer installed. */
    data object Gone : DetailState

    /** Installed, but the phone wouldn't let us read it. */
    data object Unreadable : DetailState
}

/**
 * Drives scanning. Uses [AndroidViewModel] so it can reach the app context to read packages.
 * The scan runs on a background thread (Dispatchers.Default) so the screen stays responsive.
 */
class ScanViewModel(application: Application) : AndroidViewModel(application) {

    var state by mutableStateOf<ScanState>(ScanState.Idle)
        private set

    /** Mild apps the user said they know (and that haven't changed since). */
    var trusted by mutableStateOf<Set<String>>(emptySet())
        private set

    private val scanner = AppScanner(application)
    private val trustStore = UserTrustStore(application)

    // Fresh single-app readings for the detail screen; they win over the last full scan.
    private val details = mutableStateMapOf<String, DetailState>()
    private var scanJob: Job? = null
    private var detailJob: Job? = null

    /** The user asked for a scan: show progress. */
    fun scan() {
        state = ScanState.Scanning
        startScan(minVisibleMs = MIN_SCAN_VISIBLE_MS)
    }

    /**
     * Home is on screen. The first time, scan straight away: opening the app IS the request. After
     * that re-check quietly behind the old result, so an app removed a moment ago is not still
     * listed as a threat.
     */
    fun onHomeShown() {
        when (state) {
            ScanState.Idle -> scan()
            is ScanState.Done -> startScan(minVisibleMs = 0)
            ScanState.Scanning, ScanState.Error -> Unit
        }
    }

    private fun startScan(minVisibleMs: Long) {
        if (scanJob?.isActive == true) return // its result will be fresh enough for everyone
        scanJob = viewModelScope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            try {
                val result = withContext(Dispatchers.Default) { scanner.scan() }
                val nowTrusted = trustStore.trusted(result.apps)
                // A scan that ends in a blink looks like a button that did nothing.
                delay(minVisibleMs - (SystemClock.elapsedRealtime() - startedAt))
                // The scan is newer, except about apps it didn't list: keep "it's gone" for those.
                result.apps.forEach { details.remove(it.app.packageName) }
                trusted = nowTrusted
                state = ScanState.Done(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Offline app, no crash reporting by design — log for local diagnostics only.
                android.util.Log.w("Saavdhan", "Scan failed", e)
                if (state !is ScanState.Done) state = ScanState.Error
            }
        }
    }

    private fun scanned(): List<AssessedApp> = (state as? ScanState.Done)?.result?.apps.orEmpty()

    /** What we know about one app right now (used by the detail screen). */
    fun detail(packageName: String): DetailState =
        details[packageName]
            ?: scanned().firstOrNull { it.app.packageName == packageName }?.let { DetailState.Found(it) }
            ?: DetailState.Loading

    /**
     * Re-read one app. Needed when a warning notification opens its page before any scan has run,
     * and when the user comes back from a Settings screen. Android can take a few seconds to finish
     * an uninstall after our screen is back, so look more than once.
     */
    fun refreshDetail(packageName: String) {
        // Opened from a warning: also check everything else, so cleanup knows about other threats.
        if (state == ScanState.Idle) scan()
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            repeat(DETAIL_LOOKS) { look ->
                if (look > 0) delay(DETAIL_LOOK_GAP_MS)
                val fresh = withContext(Dispatchers.Default) { readDetail(packageName) } ?: return@launch
                details[packageName] = fresh
                if (fresh == DetailState.Gone) return@launch
                if (fresh is DetailState.Found) refreshTrust(fresh.item)
            }
        }
    }

    /** Null for the emulator's pretend apps: they aren't really installed, so keep what we have. */
    private suspend fun readDetail(packageName: String): DetailState? {
        val item = try {
            scanner.assessSingle(packageName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        return when {
            item != null -> DetailState.Found(item)
            scanner.isDemoFixture(packageName) -> null
            scanner.isInstalled(packageName) -> DetailState.Unreadable
            else -> DetailState.Gone
        }
    }

    private fun refreshTrust(item: AssessedApp) {
        val pkg = item.app.packageName
        trusted = if (trustStore.trusted(listOf(item)).isEmpty()) trusted - pkg else trusted + pkg
    }

    fun trust(item: AssessedApp) {
        trustStore.trust(item)
        refreshTrust(item)
    }

    fun forgetTrust(packageName: String) {
        trustStore.forget(packageName)
        trusted = trusted - packageName
    }

    /** Is there another dangerous app on the phone besides [packageName]? */
    fun hasOtherThreats(packageName: String): Boolean =
        scanned().any { it.assessment.level >= RiskLevel.HIGH && it.app.packageName != packageName }

    private companion object {
        const val MIN_SCAN_VISIBLE_MS = 700L
        const val DETAIL_LOOKS = 4
        const val DETAIL_LOOK_GAP_MS = 1_500L
    }
}
