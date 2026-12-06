package com.example.auth

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.BuildConfig
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException

/** Google sign-in through Android Credential Manager ("Sign in with Google" bottom sheet). */
object GoogleSignInHelper {

    sealed class Outcome {
        data class Success(val name: String, val email: String, val photoUrl: String?, val idToken: String? = null) : Outcome()
        object NotConfigured : Outcome()
        object Cancelled : Outcome()
        data class Failure(val message: String) : Outcome()
    }

    val isConfigured: Boolean get() = BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()

    /** [activityContext] must be an Activity context so the account chooser can be shown. */
    suspend fun signIn(activityContext: Context): Outcome {
        val clientId = BuildConfig.GOOGLE_WEB_CLIENT_ID
        if (clientId.isBlank()) return Outcome.NotConfigured

        val option = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(false)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(option)
            .build()

        return try {
            val response = CredentialManager.create(activityContext).getCredential(activityContext, request)
            val credential = response.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val google = GoogleIdTokenCredential.createFrom(credential.data)
                Outcome.Success(
                    name = google.displayName ?: google.id.substringBefore('@'),
                    email = google.id,
                    photoUrl = google.profilePictureUri?.toString(),
                    idToken = google.idToken
                )
            } else {
                Outcome.Failure("Unexpected credential type")
            }
        } catch (e: GetCredentialCancellationException) {
            Outcome.Cancelled
        } catch (e: NoCredentialException) {
            Outcome.Failure("No Google account available on this device")
        } catch (e: GetCredentialException) {
            Outcome.Failure(e.message ?: e.type)
        } catch (e: GoogleIdTokenParsingException) {
            Outcome.Failure(e.message ?: "Invalid Google token")
        }
    }
}
