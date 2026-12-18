package au.com.shiftyjelly.pocketcasts.selfupdate

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject

/**
 * Hands a downloaded APK to the system installer. Modern Android never installs
 * silently: the OS always shows its own confirmation screen, so this only ever
 * launches [Intent.ACTION_VIEW] and lets the user tap Install.
 */
class ApkInstaller @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    sealed interface Result {

        /** System installer launched; the user confirms on the system screen. */
        data object Launched : Result

        /** REQUEST_INSTALL_PACKAGES not granted; call [openInstallPermissionSettings], then retry. */
        data object NeedsPermission : Result

        /** Downloaded version is not newer than the installed one — refusing the hand-off. */
        data object Blocked : Result
    }

    fun install(apk: File, downloadedVersion: String): Result {
        val decision = installDecision(
            downloadedVersion = downloadedVersion,
            installedVersion = BuildConfig.VERSION_NAME,
            // Pre-O has no per-app install permission; the system installer handles it.
            canInstall = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                context.packageManager.canRequestPackageInstalls(),
        )
        if (decision != Result.Launched) {
            return decision
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, MIME_APK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return Result.Launched
    }

    /** Opens the system "install unknown apps" screen scoped to this app. */
    fun openInstallPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        )
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private companion object {
        const val MIME_APK = "application/vnd.android.package-archive"
    }
}

/**
 * Pure decision behind [ApkInstaller.install], so the branches are unit-testable
 * without Android. The downgrade guard wins over the permission branch: never ask
 * for install permission for a hand-off that would be blocked anyway.
 */
internal fun installDecision(
    downloadedVersion: String,
    installedVersion: String,
    canInstall: Boolean,
): ApkInstaller.Result = when {
    !VersionComparator.isNewer(downloadedVersion, installedVersion) -> ApkInstaller.Result.Blocked
    !canInstall -> ApkInstaller.Result.NeedsPermission
    else -> ApkInstaller.Result.Launched
}
