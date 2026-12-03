package com.example.ui.auth

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import java.security.MessageDigest
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.example.ui.theme.studioPalette
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.OAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@SuppressLint("DiscouragedApi")
private fun resolveDefaultWebClientId(context: Context): String? {
    return try {
        val resId = context.resources.getIdentifier(
            "default_web_client_id",
            "string",
            context.packageName
        )
        if (resId != 0) context.getString(resId).takeIf { it.isNotBlank() } else null
    } catch (_: Exception) {
        null
    }
}

internal fun ensureFirebaseInitialized(context: Context): Boolean {
    if (FirebaseApp.getApps(context).isNotEmpty()) return true
    return runCatching { FirebaseApp.initializeApp(context) != null }.getOrDefault(false)
}

internal const val EXPECTED_FIREBASE_SHA1_COLON =
    "CB:68:5A:E7:4D:38:97:CF:9A:4F:C5:A1:7A:1A:4F:3E:29:DF:BA:C0"

@Suppress("DEPRECATION")
internal fun readInstalledSigningSha1(context: Context): String? {
    return runCatching {
        val pm = context.packageManager
        val pkg = context.packageName
        val signatureBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
            val signingInfo = info.signingInfo
            val certs = if (signingInfo?.hasMultipleSigners() == true) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo?.signingCertificateHistory
            }
            certs?.firstOrNull()?.toByteArray()
        } else {
            val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES)
            info.signatures?.firstOrNull()?.toByteArray()
        } ?: return@runCatching null

        val digest = MessageDigest.getInstance("SHA-1").digest(signatureBytes)
        digest.joinToString(":") { "%02X".format(it) }
    }.getOrNull()
}

internal fun formatCertificateHashErrorMessage(
    rawError: String?,
    installedSha1: String?
): String {
    val msg = rawError.orEmpty()
    if (!msg.contains("certificate hash", ignoreCase = true) &&
        !msg.contains("28444") &&
        !msg.contains("developer", ignoreCase = true)
    ) {
        return msg.ifBlank { "Google Sign-In failed" }
    }
    return when {
        installedSha1 == null ->
            "$msg (Could not read installed APK SHA-1 fingerprint. Ensure DEBUG_KEYSTORE_BASE64 is set in GitHub Secrets.)"
        !installedSha1.equals(EXPECTED_FIREBASE_SHA1_COLON, ignoreCase = true) ->
            "APK signing mismatch: this APK was signed with $installedSha1 instead of $EXPECTED_FIREBASE_SHA1_COLON. Add DEBUG_KEYSTORE_BASE64 to GitHub Secrets and rebuild, or tap \"Continue without signing in\"."
        else ->
            "$msg (Installed APK SHA-1 matches $installedSha1 — verify Firebase backend provisioning or tap \"Continue without signing in\".)"
    }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    if (!ensureFirebaseInitialized(context)) {
        onUnauthenticated()
        return
    }
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val clientId = resolveDefaultWebClientId(context)
    if (clientId == null) {
        onUnauthenticated()
        return
    }

    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()

    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    scope.launch {
        try {
            val pending = Firebase.auth.pendingAuthResult
            if (pending != null) {
                pending.await()
                if (Firebase.auth.currentUser != null) {
                    onAuthSuccess()
                    return@launch
                }
            }
            val result = credentialManager.getCredential(context.findActivity() ?: context, request)
            val credential = result.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleIdToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                val authCredential = GoogleAuthProvider.getCredential(googleIdToken, null)
                Firebase.auth.signInWithCredential(authCredential).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d("Auth", "Silent auto sign-in unavailable: ${e.message}")
            onUnauthenticated()
        }
    }
}

internal fun isCredentialManagerConfigOrBlockedError(error: Throwable): Boolean {
    if (error is NoCredentialException ||
        error is GetCredentialProviderConfigurationException ||
        error is GetCredentialUnsupportedException
    ) {
        return true
    }
    val msg = error.message.orEmpty().lowercase()
    return msg.contains("28444") ||
        msg.contains("[16]") ||
        msg.contains("16:") ||
        msg.contains("temporarily blocked") ||
        msg.contains("developer") ||
        msg.contains("reauth") ||
        msg.contains("configuration") ||
        msg.contains("provider") ||
        msg.contains("unsupported") ||
        msg.contains("no credentials")
}

fun onBrowserGoogleSignInClicked(
    context: Context,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope
) {
    if (!ensureFirebaseInitialized(context)) {
        onAuthError(
            "Firebase is not configured in this APK build (missing google-services.json). " +
                "Tap \"Continue without signing in\" for local editing, or include app/google-services.json " +
                "(or the GOOGLE_SERVICES_JSON GitHub Actions secret) when building."
        )
        return
    }
    val activity = context.findActivity()
    if (activity == null) {
        onAuthError("Unable to open Google Sign-In screen from this context.")
        return
    }
    val provider = OAuthProvider.newBuilder("google.com").apply {
        addCustomParameter("prompt", "select_account")
    }.build()

    scope.launch {
        try {
            val auth = Firebase.auth
            val pending = auth.pendingAuthResult
            if (pending != null) {
                pending.await()
            } else {
                auth.startActivityForSignInWithProvider(activity, provider).await()
            }
            if (auth.currentUser != null) {
                onAuthSuccess()
            } else {
                onAuthError("Google Sign-In did not return an authenticated account. Please try again.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Browser Google OAuth sign-in failed", e)
            val installedSha1 = readInstalledSigningSha1(context)
            onAuthError(formatCertificateHashErrorMessage(e.localizedMessage, installedSha1))
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: (String?) -> Unit = {}
) {
    if (!ensureFirebaseInitialized(context)) {
        onAuthError(
            "Firebase is not configured in this APK build (missing google-services.json). " +
                "Tap \"Continue without signing in\" for local editing, or include app/google-services.json " +
                "(or the GOOGLE_SERVICES_JSON GitHub Actions secret) when building."
        )
        return
    }
    val clientId = resolveDefaultWebClientId(context)
    if (clientId == null) {
        onAuthError("Google Sign-In configuration missing: default_web_client_id not found")
        return
    }

    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val result = credentialManager.getCredential(context.findActivity() ?: context, request)
            val credential = result.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleIdToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                val authCredential = GoogleAuthProvider.getCredential(googleIdToken, null)
                Firebase.auth.signInWithCredential(authCredential).await()
                onAuthSuccess()
            } else {
                onAuthError("Unexpected credential type returned by Credential Manager")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            if (isCredentialManagerConfigOrBlockedError(e)) {
                Log.w("Auth", "Credential Manager blocked/misconfigured; falling back to browser Google OAuth")
                onBrowserGoogleSignInClicked(
                    context = context,
                    onAuthSuccess = onAuthSuccess,
                    onAuthError = onAuthError,
                    scope = scope
                )
            } else {
                onAuthCancelled(e.message?.takeIf { it.isNotBlank() })
            }
        } catch (e: GetCredentialException) {
            Log.w("Auth", "Credential Manager failed (${e::class.java.simpleName}): ${e.message}", e)
            if (isCredentialManagerConfigOrBlockedError(e)) {
                onBrowserGoogleSignInClicked(
                    context = context,
                    onAuthSuccess = onAuthSuccess,
                    onAuthError = onAuthError,
                    scope = scope
                )
            } else {
                onAuthError(e.localizedMessage ?: "Google Sign-In failed")
            }
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            onAuthError(e.localizedMessage ?: "Google Sign-In failed")
        }
    }
}

fun signOutGoogle(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit,
    modifier: Modifier = Modifier,
    onContinueWithoutSignIn: () -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var isCheckingSession by remember { mutableStateOf(true) }
    var isSigningIn by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                isCheckingSession = false
                onAuthSuccess()
            },
            onUnauthenticated = {
                isCheckingSession = false
            },
            scope = coroutineScope
        )
    }

    val palette = studioPalette()
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.darkBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("auth_screen"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Compact Cosmic Brand Header (no landscape photo)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .border(
                        1.dp,
                        Brush.horizontalGradient(listOf(palette.accentPrimary.copy(alpha = 0.55f), palette.border)),
                        RoundedCornerShape(20.dp)
                    ),
                color = palette.surface
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    palette.accentPrimary.copy(alpha = 0.18f),
                                    palette.accentSecondary.copy(alpha = 0.08f),
                                    palette.surface
                                )
                            )
                        )
                        .padding(20.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.Transparent,
                            border = androidx.compose.foundation.BorderStroke(1.dp, palette.accentPrimary.copy(alpha = 0.7f)),
                            modifier = Modifier.size(54.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.novacut_app_icon),
                                contentDescription = "NovaCut Logo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(14.dp))
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "NovaCut",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = palette.textPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = palette.accentContainer,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, palette.border)
                                ) {
                                    Text(
                                        text = "CLOUD PRO",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.onAccentContainer,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Keyframe, Color & 3D Motion Studio",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Sign-In Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .border(1.dp, palette.border, RoundedCornerShape(18.dp)),
                color = palette.surface
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Sign in to sync your studio",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Back up your video timelines, keyframe projects, and 3D edits securely to Cloud Firestore under your Google account.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )

                    AuthFeatureRow(
                        icon = Icons.Default.CloudDone,
                        tint = palette.accentPrimary,
                        title = "Real-Time Cloud Sync",
                        subtitle = "Instant project synchronization with local Room caching"
                    )
                    AuthFeatureRow(
                        icon = Icons.Default.AutoAwesome,
                        tint = palette.accentSecondary,
                        title = "Pro Keyframe & FX Studio",
                        subtitle = "Auto cutout, optical camera tracking & 3D extruded layers"
                    )
                    AuthFeatureRow(
                        icon = Icons.Default.Security,
                        tint = palette.accentTertiary,
                        title = "Private Creator Vault",
                        subtitle = "Zero-trust per-user isolation for all saved projects"
                    )

                    AnimatedVisibility(visible = errorMessage != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.danger.copy(alpha = 0.15f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, palette.danger.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = errorMessage.orEmpty(),
                                color = palette.danger,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    val isBusy = isCheckingSession || isSigningIn
                    Button(
                        onClick = {
                            errorMessage = null
                            isSigningIn = true
                            onGoogleSignInClicked(
                                context = context,
                                credentialManager = credentialManager,
                                onAuthSuccess = {
                                    isSigningIn = false
                                    onAuthSuccess()
                                },
                                onAuthError = { msg ->
                                    isSigningIn = false
                                    errorMessage = msg
                                },
                                scope = coroutineScope,
                                onAuthCancelled = { detail ->
                                    isSigningIn = false
                                    errorMessage = if (detail != null) {
                                        "Google Sign-In could not complete ($detail). Try \"Sign in via Browser (Google)\" below or \"Continue without signing in\"."
                                    } else {
                                        "Google Sign-In was dismissed. Try \"Sign in via Browser (Google)\" below or \"Continue without signing in\"."
                                    }
                                }
                            )
                        },
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accentPrimary,
                            contentColor = palette.onAccentPrimary,
                            disabledContainerColor = palette.surfaceVariant,
                            disabledContentColor = palette.textMuted
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("google_sign_in_button")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = palette.accentPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = if (isCheckingSession) "Checking Google session..." else "Signing in...",
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Login,
                                contentDescription = "Sign in with Google",
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Sign in with Google",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            errorMessage = null
                            isSigningIn = true
                            onBrowserGoogleSignInClicked(
                                context = context,
                                onAuthSuccess = {
                                    isSigningIn = false
                                    onAuthSuccess()
                                },
                                onAuthError = { msg ->
                                    isSigningIn = false
                                    errorMessage = msg
                                },
                                scope = coroutineScope
                            )
                        },
                        enabled = !isBusy,
                        border = androidx.compose.foundation.BorderStroke(1.dp, palette.accentPrimary.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("google_browser_sign_in_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Language,
                            contentDescription = "Sign in via Browser (Google)",
                            tint = palette.accentPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Sign in via Browser (Google)",
                            color = palette.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                    }

                    OutlinedButton(
                        onClick = onContinueWithoutSignIn,
                        border = androidx.compose.foundation.BorderStroke(1.dp, palette.border),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("continue_without_sign_in_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PersonOutline,
                            contentDescription = null,
                            tint = palette.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Continue without signing in",
                            color = palette.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Your projects stay private and are scoped strictly to your Google account.",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textMuted,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun AuthFeatureRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String
) {
    val palette = studioPalette()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = tint.copy(alpha = 0.14f),
            border = androidx.compose.foundation.BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
            modifier = Modifier.size(34.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = palette.textPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = palette.textMuted,
                fontSize = 11.sp
            )
        }
    }
}
