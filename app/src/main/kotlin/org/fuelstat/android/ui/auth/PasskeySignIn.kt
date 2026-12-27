package org.fuelstat.android.ui.auth

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import org.fuelstat.android.R
import org.fuelstat.android.ui.UiText

/** Asks Android's Credential Manager for the answer to a passkey challenge. */
internal object PasskeySignIn {
    sealed interface Answer {
        data class Signed(val responseJson: String) : Answer
        data object Cancelled : Answer
        data class Failed(val text: UiText) : Answer
    }

    /**
     * Before Android 14 passkeys need a provider library, usually Google Play Services, which this app does not
     * use. From 14 on the system finds the providers the user installed.
     */
    fun isAvailable(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_CREDENTIALS)

    /** [context] must be an activity, the system shows its sheet above it. */
    suspend fun answer(context: Context, optionsJson: String): Answer = try {
        val request = GetCredentialRequest(listOf(GetPublicKeyCredentialOption(optionsJson)))
        when (val credential = CredentialManager.create(context).getCredential(context, request).credential) {
            is PublicKeyCredential -> Answer.Signed(credential.authenticationResponseJson)
            else -> Answer.Failed(UiText(R.string.auth_error_passkey_failed))
        }
    } catch (_: GetCredentialCancellationException) {
        Answer.Cancelled
    } catch (_: NoCredentialException) {
        Answer.Failed(UiText(R.string.auth_error_passkey_none))
    } catch (_: GetCredentialException) {
        Answer.Failed(UiText(R.string.auth_error_passkey_failed))
    }
}
