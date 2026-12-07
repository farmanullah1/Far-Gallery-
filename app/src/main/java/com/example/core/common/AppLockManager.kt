package com.example.core.common

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.R
import com.example.ui.glass.GlassKind
import com.example.ui.glass.editorialBackdrop
import com.example.ui.glass.glass
import com.example.ui.glass.rememberGlass
import com.example.ui.theme.FarIcons
import com.example.ui.theme.FarSpacing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppLockTimeout(val seconds: Int, val labelRes: Int) {
    Immediate(0, R.string.app_lock_timeout_immediate),
    ThirtySeconds(30, R.string.app_lock_timeout_30s),
    OneMinute(60, R.string.app_lock_timeout_1m),
    FiveMinutes(300, R.string.app_lock_timeout_5m);

    companion object {
        fun fromSeconds(sec: Int): AppLockTimeout =
            entries.firstOrNull { it.seconds == sec } ?: Immediate
    }
}

/**
 * Process-wide whole-app lock state covering both MainActivity and CameraActivity.
 * Tracks elapsed realtime across foreground/background transitions while ignoring configuration
 * changes and in-app activity transitions.
 */
object AppLockStateHolder {
    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    private val _authMessage = MutableStateFlow<String?>(null)
    val authMessage: StateFlow<String?> = _authMessage.asStateFlow()

    private val _noCredential = MutableStateFlow(false)
    val noCredential: StateFlow<Boolean> = _noCredential.asStateFlow()

    private var unlockedAtElapsedMs: Long? = null
    private var backgroundedAtElapsedMs: Long? = null
    private var suppressNextBackground: Boolean = false
    @Volatile
    private var authenticating: Boolean = false

    @Synchronized
    fun syncSettingsLoaded(enabled: Boolean) {
        if (!enabled) {
            onSettingDisabled()
        } else if (unlockedAtElapsedMs == null) {
            _locked.value = true
        }
    }

    /**
     * Suppresses locking on the immediate next return from an in-app system picker or
     * permission sheet so picking a folder or granting media permissions doesn't re-prompt mid-flow.
     */
    @Synchronized
    fun suppressNextBackgroundLock() {
        suppressNextBackground = true
    }

    /**
     * Marks an active system BiometricPrompt / ConfirmDeviceCredentialActivity session so
     * OS credential confirmation UI transitioning our Activity through onStop/onStart does
     * not overwrite background timestamps or re-lock immediately when unlocked with 0s timeout.
     */
    @Synchronized
    fun setAuthenticating(active: Boolean) {
        authenticating = active
        if (active) {
            backgroundedAtElapsedMs = null
        }
    }

    @Synchronized
    fun onForegroundEntered(
        enabled: Boolean,
        timeoutSec: Int,
        nowElapsedMs: Long = SystemClock.elapsedRealtime(),
    ) {
        if (!enabled) {
            suppressNextBackground = false
            authenticating = false
            backgroundedAtElapsedMs = null
            _locked.value = false
            _authMessage.value = null
            _noCredential.value = false
            return
        }
        if (authenticating) {
            backgroundedAtElapsedMs = null
            return
        }
        if (suppressNextBackground) {
            suppressNextBackground = false
            backgroundedAtElapsedMs = null
            return
        }
        if (unlockedAtElapsedMs == null) {
            _locked.value = true
            return
        }
        val bgAt = backgroundedAtElapsedMs
        backgroundedAtElapsedMs = null
        if (bgAt != null) {
            val awayMs = (nowElapsedMs - bgAt).coerceAtLeast(0L)
            val limitMs = timeoutSec.coerceAtLeast(0).toLong() * 1000L
            if (timeoutSec <= 0 || awayMs >= limitMs) {
                _locked.value = true
                _authMessage.value = null
                _noCredential.value = false
            }
        }
    }

    @Synchronized
    fun onBackgroundEntered(
        isChangingConfigurations: Boolean,
        nowElapsedMs: Long = SystemClock.elapsedRealtime(),
    ) {
        if (isChangingConfigurations) return
        if (!suppressNextBackground && !authenticating) {
            backgroundedAtElapsedMs = nowElapsedMs
        }
    }

    @Synchronized
    fun onUnlocked(nowElapsedMs: Long = SystemClock.elapsedRealtime()) {
        unlockedAtElapsedMs = nowElapsedMs
        backgroundedAtElapsedMs = null
        suppressNextBackground = false
        authenticating = false
        _locked.value = false
        _authMessage.value = null
        _noCredential.value = false
    }

    @Synchronized
    fun onSettingEnabled(nowElapsedMs: Long = SystemClock.elapsedRealtime()) {
        onUnlocked(nowElapsedMs)
    }

    @Synchronized
    fun onSettingDisabled() {
        unlockedAtElapsedMs = null
        backgroundedAtElapsedMs = null
        suppressNextBackground = false
        authenticating = false
        _locked.value = false
        _authMessage.value = null
        _noCredential.value = false
    }

    @Synchronized
    fun setAuthFailure(message: String?, noDeviceCredential: Boolean = false) {
        _authMessage.value = message
        _noCredential.value = noDeviceCredential
    }

    @Synchronized
    fun lockNow() {
        unlockedAtElapsedMs = null
        authenticating = false
        _locked.value = true
    }

    @Synchronized
    fun resetForTests() {
        unlockedAtElapsedMs = null
        backgroundedAtElapsedMs = null
        suppressNextBackground = false
        authenticating = false
        _locked.value = false
        _authMessage.value = null
        _noCredential.value = false
    }
}

object AppLockAuthenticator {
    const val AUTHENTICATORS =
        BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL

    fun canAuthenticate(ctx: Context): Int =
        runCatching { BiometricManager.from(ctx).canAuthenticate(AUTHENTICATORS) }
            .getOrDefault(BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED)

    fun isEnrolled(ctx: Context): Boolean = canAuthenticate(ctx) == BiometricManager.BIOMETRIC_SUCCESS

    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onError: (code: Int, message: String, noCredential: Boolean) -> Unit,
    ) {
        val status = canAuthenticate(activity)
        if (status == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED) {
            onError(
                BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL,
                activity.getString(R.string.app_lock_no_credential),
                true,
            )
            return
        }
        if (status != BiometricManager.BIOMETRIC_SUCCESS && status != BiometricManager.BIOMETRIC_STATUS_UNKNOWN) {
            onError(
                BiometricPrompt.ERROR_HW_UNAVAILABLE,
                activity.getString(R.string.app_lock_unavailable),
                status == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED,
            )
            return
        }

        // DEVICE_CREDENTIAL is included in AUTHENTICATORS, so negative button text must NOT be set.
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(AUTHENTICATORS)
            .build()
        runCatching {
            AppLockStateHolder.setAuthenticating(true)
            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt(
                activity,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        AppLockStateHolder.setAuthenticating(false)
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        AppLockStateHolder.setAuthenticating(false)
                        val noCred = errorCode == BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL ||
                            errorCode == BiometricPrompt.ERROR_NO_BIOMETRICS
                        val msg = when {
                            noCred -> activity.getString(R.string.app_lock_no_credential)
                            errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                                errorCode == BiometricPrompt.ERROR_CANCELED ||
                                errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ->
                                activity.getString(R.string.app_lock_cancelled)
                            errString.isNotBlank() -> errString.toString()
                            else -> activity.getString(R.string.app_lock_unavailable)
                        }
                        onError(errorCode, msg, noCred)
                    }
                },
            )
            prompt.authenticate(info)
        }.onFailure { err ->
            AppLockStateHolder.setAuthenticating(false)
            LocalDiagnostics.recordEvent(activity, "FG-LOCK-AUTH", "biometric_prompt", err.javaClass.simpleName)
            onError(
                BiometricPrompt.ERROR_HW_UNAVAILABLE,
                activity.getString(R.string.app_lock_unavailable),
                false,
            )
        }
    }

    fun openDeviceSecuritySettings(ctx: Context) {
        val sec = Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(sec) }.onFailure {
            runCatching {
                ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
}

@Composable
fun SyncWindowSecureFlag(activity: Activity?, secure: Boolean) {
    DisposableEffect(activity, secure) {
        val window = activity?.window
        if (window != null && secure) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (window != null && secure) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
}

@Composable
fun AppLockGateOverlay(
    enabled: Boolean,
    locked: Boolean,
    authMessage: String?,
    noCredential: Boolean,
    onUnlockRequested: () -> Unit,
    onOpenSecuritySettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!enabled || !locked) return

    BackHandler(enabled = true) {
        // Consume back presses while the privacy shield is active.
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnUnlockRequested by rememberUpdatedState(onUnlockRequested)
    var autoPromptedForSession by rememberSaveable(locked) { mutableStateOf(false) }
    LaunchedEffect(enabled, locked, lifecycleOwner) {
        if (!enabled || !locked) {
            autoPromptedForSession = false
            return@LaunchedEffect
        }
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (!autoPromptedForSession) {
                autoPromptedForSession = true
                currentOnUnlockRequested()
            }
        }
    }

    val glass = rememberGlass()
    Box(
        modifier = modifier
            .fillMaxSize()
            .editorialBackdrop()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    }
                }
            }
            .systemBarsPadding()
            .padding(horizontal = FarSpacing.screenPadding)
            .testTag("app_lock_overlay"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 380.dp)
                .glass(glass, RoundedCornerShape(28.dp), GlassKind.Sheet)
                .padding(horizontal = 24.dp, vertical = 28.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(32.dp),
                )
            }
            Text(
                text = stringResource(R.string.app_lock_prompt_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.app_lock_locked_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (!authMessage.isNullOrBlank()) {
                Text(
                    text = authMessage,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("app_lock_error_text"),
                )
            }
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onUnlockRequested,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("app_lock_unlock_button"),
            ) {
                Icon(
                    imageVector = FarIcons.Biometric,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.app_lock_unlock_action))
            }
            if (noCredential) {
                OutlinedButton(
                    onClick = onOpenSecuritySettings,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("app_lock_security_settings_button"),
                ) {
                    Text(stringResource(R.string.app_lock_open_security_settings))
                }
            }
        }
    }
}
