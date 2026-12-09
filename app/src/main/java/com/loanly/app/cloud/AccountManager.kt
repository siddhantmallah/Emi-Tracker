package com.loanly.app.cloud

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.loanly.app.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

data class AccountUser(
    val uid: String,
    val name: String?,
    val email: String?,
    val phone: String?,
) {
    val label: String get() = name?.takeIf { it.isNotBlank() } ?: email ?: phone ?: "Signed in"
}

/** Progress of a phone-number sign-in. */
sealed interface PhoneStep {
    data class CodeSent(val verificationId: String, val resendToken: PhoneAuthProvider.ForceResendingToken) : PhoneStep
    /** Android read the SMS code itself and signed in. */
    data object Verified : PhoneStep
    data class Failed(val message: String) : PhoneStep
}

/**
 * Firebase Authentication: Google, email + password and phone OTP.
 *
 * Firebase is only set up when the build had app/google-services.json; without it [available]
 * is false and every sign-in call fails with a clear message instead of crashing.
 */
class AccountManager(private val context: Context, scope: CoroutineScope) {
    val available: Boolean = BuildConfig.FIREBASE_CONFIGURED && FirebaseApp.getApps(context).isNotEmpty()

    private val auth: FirebaseAuth? get() = if (available) FirebaseAuth.getInstance() else null

    val user: StateFlow<AccountUser?> = callbackFlow {
        val a = auth
        if (a == null) {
            trySend(null)
            awaitClose()
            return@callbackFlow
        }
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser?.toAccountUser()) }
        a.addAuthStateListener(listener)
        awaitClose { a.removeAuthStateListener(listener) }
    }.stateIn(scope, SharingStarted.Eagerly, auth?.currentUser?.toAccountUser())

    /** Read straight from Firebase: [user] updates a moment after a sign-in completes. */
    fun currentUid(): String? = auth?.currentUser?.uid

    suspend fun signInWithGoogle(activity: Activity): Result<Unit> = attempt {
        val clientId = webClientId() ?: error("Google sign-in isn't set up for this build")
        val manager = CredentialManager.create(activity)
        // One tap: a bottom sheet with the phone's Google accounts (auto-selects a returning user).
        val oneTap = GetCredentialRequest.Builder()
            .addCredentialOption(
                GetGoogleIdOption.Builder()
                    .setServerClientId(clientId)
                    .setFilterByAuthorizedAccounts(false)
                    .setAutoSelectEnabled(true)
                    .build(),
            )
            .build()
        // Fallback: Google's full account picker, which can also add an account.
        val picker = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(clientId).build())
            .build()
        val credential = try {
            manager.getCredential(activity, oneTap).credential
        } catch (e: GetCredentialCancellationException) {
            throw CancelledException()
        } catch (e: NoCredentialException) {
            try {
                manager.getCredential(activity, picker).credential
            } catch (e: GetCredentialCancellationException) {
                throw CancelledException()
            } catch (e: NoCredentialException) {
                error("Add a Google account to this phone first, or sign in with email or phone")
            }
        }
        check(credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            "Google didn't return an account"
        }
        val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
        requireAuth().signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
    }

    suspend fun signInWithEmail(email: String, password: String): Result<Unit> = attempt {
        requireAuth().signInWithEmailAndPassword(email.trim(), password).await()
    }

    suspend fun createEmailAccount(email: String, password: String): Result<Unit> = attempt {
        requireAuth().createUserWithEmailAndPassword(email.trim(), password).await()
    }

    suspend fun sendPasswordReset(email: String): Result<Unit> = attempt {
        requireAuth().sendPasswordResetEmail(email.trim()).await()
    }

    /** Sends an OTP to [phone] (E.164, e.g. +919876543210); [onStep] reports what happened. */
    fun startPhoneSignIn(
        activity: Activity,
        phone: String,
        resendToken: PhoneAuthProvider.ForceResendingToken? = null,
        onStep: (PhoneStep) -> Unit,
    ) {
        val a = auth ?: return onStep(PhoneStep.Failed(UNAVAILABLE))
        val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
            override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                a.signInWithCredential(credential)
                    .addOnSuccessListener { onStep(PhoneStep.Verified) }
                    .addOnFailureListener { onStep(PhoneStep.Failed(friendly(it))) }
            }

            override fun onVerificationFailed(e: FirebaseException) = onStep(PhoneStep.Failed(friendly(e)))

            override fun onCodeSent(id: String, token: PhoneAuthProvider.ForceResendingToken) =
                onStep(PhoneStep.CodeSent(id, token))
        }
        val options = PhoneAuthOptions.newBuilder(a)
            .setPhoneNumber(phone)
            .setTimeout(60L, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(callbacks)
            .apply { resendToken?.let(::setForceResendingToken) }
            .build()
        PhoneAuthProvider.verifyPhoneNumber(options)
    }

    suspend fun verifyPhoneCode(verificationId: String, code: String): Result<Unit> = attempt {
        requireAuth().signInWithCredential(PhoneAuthProvider.getCredential(verificationId, code.trim())).await()
    }

    fun signOut() {
        auth?.signOut()
    }

    /** Deletes the Firebase user. Firebase asks for a fresh sign-in if the last one is old. */
    suspend fun deleteUser(): Result<Unit> = attempt {
        val u = requireAuth().currentUser ?: error("Not signed in")
        try {
            u.delete().await()
        } catch (e: FirebaseAuthRecentLoginRequiredException) {
            error("For your security, sign out, sign in again, then delete your account")
        }
    }

    private fun requireAuth(): FirebaseAuth = auth ?: error(UNAVAILABLE)

    @SuppressLint("DiscouragedApi")
    private fun webClientId(): String? {
        // Generated by the google-services plugin from google-services.json.
        val id = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        return if (id != 0) context.getString(id) else null
    }

    private suspend fun attempt(block: suspend () -> Unit): Result<Unit> = try {
        block()
        Result.success(Unit)
    } catch (e: CancelledException) {
        Result.failure(e)
    } catch (e: Exception) {
        Result.failure(IllegalStateException(friendly(e), e))
    }

    /** Thrown when the user backs out of a sign-in sheet; callers show nothing for it. */
    class CancelledException : Exception("Cancelled")

    companion object {
        private const val UNAVAILABLE = "Accounts aren't set up in this build yet"

        fun friendly(e: Throwable): String = when ((e as? FirebaseAuthException)?.errorCode) {
            "ERROR_INVALID_EMAIL" -> "That email address doesn't look right"
            "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL" -> "Email or password is incorrect"
            "ERROR_USER_NOT_FOUND" -> "No account with that email. Create one instead"
            "ERROR_EMAIL_ALREADY_IN_USE" -> "An account already uses this email. Sign in instead"
            "ERROR_WEAK_PASSWORD" -> "Use a password of at least 6 characters"
            "ERROR_INVALID_PHONE_NUMBER" -> "Enter the number with country code, e.g. +91 98765 43210"
            "ERROR_INVALID_VERIFICATION_CODE" -> "That code is incorrect"
            "ERROR_SESSION_EXPIRED" -> "The code expired. Send a new one"
            "ERROR_TOO_MANY_REQUESTS" -> "Too many attempts. Try again later"
            "ERROR_NETWORK_REQUEST_FAILED" -> "No internet connection"
            else -> e.message ?: "Something went wrong"
        }
    }
}

private fun FirebaseUser.toAccountUser() = AccountUser(uid, displayName, email, phoneNumber?.takeIf { it.isNotBlank() })
