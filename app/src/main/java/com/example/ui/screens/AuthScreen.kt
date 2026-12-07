package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.auth.Account
import com.example.auth.AuthError
import com.example.data.model.AppLanguage
import com.example.ui.components.AccountAvatar
import com.example.ui.components.AuroraBackground
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientButton
import com.example.ui.components.LanguagePickerDialog
import com.example.ui.components.SectionLabel
import com.example.ui.components.adShieldFieldColors
import com.example.ui.strings.UiStrings
import com.example.ui.theme.AccentGold
import com.example.ui.theme.CoralBlocked
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyCardBorder
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavySurfaceVariant
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun AuthScreen(
    strings: UiStrings,
    language: AppLanguage,
    savedAccounts: List<Account>,
    canClose: Boolean,
    onClose: () -> Unit,
    onSetLanguage: (AppLanguage) -> Unit,
    onLogin: (String, String, (AuthError) -> Unit) -> Unit,
    onRegister: (String, String, String, String, (AuthError) -> Unit) -> Unit,
    onGoogle: () -> Unit,
    onGuest: () -> Unit,
    busy: Boolean = false
) {
    var tab by remember { mutableIntStateOf(0) } // 0 = sign in, 1 = sign up
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<AuthError?>(null) }
    var showLanguageDialog by remember { mutableStateOf(false) }

    if (showLanguageDialog) {
        LanguagePickerDialog(
            current = language,
            strings = strings,
            onSelect = onSetLanguage,
            onDismiss = { showLanguageDialog = false }
        )
    }

    val passwordTransformation: VisualTransformation =
        if (showPassword) VisualTransformation.None else PasswordVisualTransformation()
    val fieldColors = adShieldFieldColors()

    AuroraBackground(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ---- top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (canClose) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.t("Back"), tint = TextPrimary)
                    }
                } else {
                    Spacer(modifier = Modifier.size(48.dp))
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(NavySurfaceVariant.copy(alpha = 0.8f))
                        .border(1.dp, NavyCardBorder, RoundedCornerShape(50))
                        .clickable { showLanguageDialog = true }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(language.flag, fontSize = 16.sp)
                    Text(
                        text = language.nativeName,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = EmeraldBright
                    )
                }
            }

            // ---- brand
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(EmeraldPrimary, AccentGold))),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Shield, contentDescription = null, tint = NavyDeep, modifier = Modifier.size(46.dp))
            }
            Text(
                text = strings.t("Welcome to ADSHIELD"),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                text = strings.t("Sign in to your account or create a new one"),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center
            )

            // ---- form card
            GlassCard(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth(),
                cornerRadius = 28.dp,
                contentPadding = 18.dp
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // segmented tabs
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(NavyDeep.copy(alpha = 0.55f))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(strings.t("Sign In"), strings.t("Sign Up")).forEachIndexed { index, label ->
                            val selected = tab == index
                            val bg by animateColorAsState(
                                targetValue = if (selected) EmeraldContainer else Color.Transparent,
                                label = "auth_tab_bg"
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(bg)
                                    .clickable {
                                        tab = index
                                        error = null
                                    }
                                    .padding(vertical = 11.dp)
                                    .testTag(if (index == 0) "auth_tab_signin" else "auth_tab_signup"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) EmeraldBright else TextSecondary
                                )
                            }
                        }
                    }

                    if (tab == 1) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it; error = null },
                            label = { Text(strings.t("Full name")) },
                            leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth().testTag("auth_name")
                        )
                    }
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it; error = null },
                        label = { Text(strings.t("Email")) },
                        leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        shape = RoundedCornerShape(16.dp),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth().testTag("auth_email")
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; error = null },
                        label = { Text(strings.t("Password")) },
                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = null
                                )
                            }
                        },
                        singleLine = true,
                        visualTransformation = passwordTransformation,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        shape = RoundedCornerShape(16.dp),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth().testTag("auth_password")
                    )
                    if (tab == 1) {
                        OutlinedTextField(
                            value = confirm,
                            onValueChange = { confirm = it; error = null },
                            label = { Text(strings.t("Confirm password")) },
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                            singleLine = true,
                            visualTransformation = passwordTransformation,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth().testTag("auth_confirm")
                        )
                    }

                    error?.let {
                        Text(
                            text = strings.t(it.en),
                            color = CoralBlocked,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    GradientButton(
                        text = when {
                            busy -> "Memproses..."
                            tab == 0 -> strings.t("Sign In")
                            else -> strings.t("Create Account")
                        },
                        enabled = !busy,
                        loading = busy,
                        onClick = {
                            error = null
                            if (tab == 0) {
                                onLogin(email, password) { error = it }
                            } else {
                                onRegister(name, email, password, confirm) { error = it }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("auth_submit")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HorizontalDivider(modifier = Modifier.weight(1f), color = NavyCardBorder)
                        Text(strings.t("or"), color = TextMuted, style = MaterialTheme.typography.labelMedium)
                        HorizontalDivider(modifier = Modifier.weight(1f), color = NavyCardBorder)
                    }

                    // Google button
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White)
                            .clickable(enabled = !busy, onClick = onGoogle)
                            .testTag("auth_google"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "G",
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp,
                            color = Color(0xFF4285F4),
                            fontFamily = JetBrainsMono
                        )
                        Spacer(modifier = Modifier.size(10.dp))
                        Text(
                            text = strings.t("Continue with Google"),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color(0xFF1F2937),
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    TextButton(
                        onClick = onGuest,
                        modifier = Modifier.fillMaxWidth().testTag("auth_guest")
                    ) {
                        Text(strings.t("Continue as guest"), color = EmeraldBright, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // ---- saved accounts
            if (savedAccounts.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 480.dp)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SectionLabel(strings.t("Saved accounts"))
                    Text(
                        text = strings.t("Tap an account to sign in quickly"),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextMuted,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                    savedAccounts.forEach { acc ->
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 20.dp,
                            onClick = {
                                if (acc.isGoogle) {
                                    onGoogle()
                                } else {
                                    tab = 0
                                    email = acc.email
                                    error = null
                                }
                            },
                            contentPadding = 12.dp
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AccountAvatar(account = acc, size = 40.dp)
                                Spacer(modifier = Modifier.size(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(acc.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary, maxLines = 1)
                                    Text(acc.email, style = MaterialTheme.typography.labelMedium, color = TextSecondary, maxLines = 1)
                                }
                                Text(
                                    text = if (acc.isGoogle) "G" else "@",
                                    fontFamily = JetBrainsMono,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldBright
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
