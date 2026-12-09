package com.loanly.app.ui

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.loanly.app.AppContainer
import com.loanly.app.LoanlyApp
import com.loanly.app.cloud.AccountManager
import com.loanly.app.cloud.PhoneStep
import com.loanly.app.data.AppSettings
import com.loanly.app.data.ThemeMode
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SignInUiState(
    val busy: Boolean = false,
    val error: String? = null,
    val info: String? = null,
    /** Set once an OTP was sent; the screen then asks for the code. */
    val verificationId: String? = null,
    val resendToken: PhoneAuthProvider.ForceResendingToken? = null,
)

/** Account, cloud sync, Pro purchase and app settings. */
class AccountViewModel(private val c: AppContainer) : ViewModel() {
    val accountsAvailable = c.accounts.available
    val user = c.accounts.user
    val sync = c.sync.state
    val pro = c.billing.state
    val settings: StateFlow<AppSettings> = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    private val _signIn = MutableStateFlow(SignInUiState())
    val signIn: StateFlow<SignInUiState> = _signIn.asStateFlow()

    fun signInWithGoogle(activity: Activity) = auth { c.accounts.signInWithGoogle(activity) }
    fun signInWithEmail(email: String, password: String) = auth { c.accounts.signInWithEmail(email, password) }
    fun createEmailAccount(email: String, password: String) = auth { c.accounts.createEmailAccount(email, password) }

    fun sendPasswordReset(email: String) = viewModelScope.launch {
        _signIn.update { it.copy(busy = true, error = null, info = null) }
        val result = c.accounts.sendPasswordReset(email)
        _signIn.update {
            it.copy(busy = false, error = result.exceptionOrNull()?.message, info = if (result.isSuccess) "Reset link sent to $email" else null)
        }
    }

    fun sendPhoneCode(activity: Activity, phone: String) {
        _signIn.update { it.copy(busy = true, error = null, info = null) }
        c.accounts.startPhoneSignIn(activity, phone, _signIn.value.resendToken) { step ->
            when (step) {
                is PhoneStep.CodeSent -> _signIn.update {
                    it.copy(busy = false, verificationId = step.verificationId, resendToken = step.resendToken, info = "Code sent to $phone")
                }
                PhoneStep.Verified -> onSignedIn()
                is PhoneStep.Failed -> _signIn.update { it.copy(busy = false, error = step.message) }
            }
        }
    }

    fun verifyPhoneCode(code: String) {
        val id = _signIn.value.verificationId ?: return
        auth { c.accounts.verifyPhoneCode(id, code) }
    }

    fun resetSignIn() = _signIn.update { SignInUiState() }

    fun signOut() = c.accounts.signOut()

    fun syncNow() = withUser { c.sync.syncNow(it) }
    fun onAppStart() = withUser { c.sync.pullIfNewer(it) }
    fun resolveConflict(keepCloud: Boolean) = withUser { c.sync.resolveConflict(it, keepCloud) }

    /** Deletes the cloud copy and the account; data on this phone stays. */
    fun deleteAccount(onDone: (String?) -> Unit) = withUser { uid ->
        c.sync.deleteRemote(uid)
        val result = c.accounts.deleteUser()
        onDone(result.exceptionOrNull()?.message)
    }

    fun buyPro(activity: Activity) = c.billing.buy(activity)
    fun restorePro() = viewModelScope.launch { c.billing.refresh() }
    fun clearProMessage() = c.billing.clearMessage()

    val privacyOptionsRequired: Boolean get() = c.ads.privacyOptionsRequired
    fun showPrivacyOptions(activity: Activity) = c.ads.showPrivacyOptions(activity)

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { c.settings.setThemeMode(mode) }
    fun setDynamicColor(on: Boolean) = viewModelScope.launch { c.settings.setDynamicColor(on) }
    fun setAppLock(on: Boolean) = viewModelScope.launch { c.settings.setAppLock(on) }
    fun setAutoSync(on: Boolean) = viewModelScope.launch { c.settings.setAutoSync(on) }
    fun setLoanAccount(loanId: Long, accountKey: String?) = viewModelScope.launch { c.settings.setLoanAccount(loanId, accountKey) }
    fun setBudget(key: String, amount: Double?) = viewModelScope.launch { c.settings.setBudgets(mapOf(key to amount)) }
    fun setBudgets(budgets: Map<String, Double>) = viewModelScope.launch { c.settings.setBudgets(budgets) }
    fun setRegion(region: com.loanly.app.data.Region) = viewModelScope.launch {
        c.settings.setRegion(region)
        com.loanly.app.metrics.Metrics.event(com.loanly.app.metrics.Metrics.REGION_CHANGED) { putString("region", region.flagCode) }
    }
    fun setAnalyticsConsent(on: Boolean) = viewModelScope.launch { c.settings.setAnalyticsConsent(on) }

    private fun auth(block: suspend () -> Result<Unit>) = viewModelScope.launch {
        _signIn.update { it.copy(busy = true, error = null, info = null) }
        val result = block()
        val error = result.exceptionOrNull()?.takeUnless { it is AccountManager.CancelledException }?.message
        if (result.isSuccess) onSignedIn() else _signIn.update { it.copy(busy = false, error = error) }
    }

    private fun onSignedIn() {
        com.loanly.app.metrics.Metrics.event(com.loanly.app.metrics.Metrics.SIGN_IN)
        _signIn.update { SignInUiState(info = "Signed in") }
        withUser { c.sync.onSignedIn(it) }
    }

    private fun withUser(block: suspend (String) -> Unit) {
        val uid = c.accounts.currentUid() ?: return
        c.appScope.launch { block(uid) }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as LoanlyApp
                AccountViewModel(app.container)
            }
        }
    }
}
