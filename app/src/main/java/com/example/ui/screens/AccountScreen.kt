package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.auth.Account
import com.example.auth.AuthError
import com.example.auth.AuthState
import com.example.ui.components.AccountAvatar
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientButton
import com.example.ui.components.SectionLabel
import com.example.ui.components.adShieldFieldColors
import com.example.ui.strings.UiStrings
import com.example.ui.theme.CoralBlocked
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.NavySurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun AccountScreen(
    strings: UiStrings,
    auth: AuthState,
    plan: com.example.plan.PlanUiState,
    onBack: () -> Unit,
    onAddAccount: () -> Unit,
    onLogout: () -> Unit,
    onSwitch: (String, String?, (AuthError) -> Unit) -> Unit,
    onDelete: (String) -> Unit
) {
    val current = auth.current
    var switchTarget by remember { mutableStateOf<Account?>(null) }
    var switchPassword by remember { mutableStateOf("") }
    var switchError by remember { mutableStateOf<AuthError?>(null) }
    var deleteTarget by remember { mutableStateOf<Account?>(null) }

    if (switchTarget != null) {
        val target = switchTarget!!
        AlertDialog(
            onDismissRequest = { switchTarget = null; switchPassword = ""; switchError = null },
            containerColor = NavySurface,
            shape = RoundedCornerShape(28.dp),
            title = { Text(strings.t("Enter password to switch"), color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(target.email, color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(
                        value = switchPassword,
                        onValueChange = { switchPassword = it; switchError = null },
                        label = { Text(strings.t("Password")) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        shape = RoundedCornerShape(16.dp),
                        colors = adShieldFieldColors(),
                        modifier = Modifier.fillMaxWidth().testTag("switch_password")
                    )
                    switchError?.let { Text(strings.t(it.en), color = CoralBlocked) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onSwitch(target.id, switchPassword) { err -> switchError = err }
                }) { Text(strings.t("Switch"), color = EmeraldBright) }
            },
            dismissButton = {
                TextButton(onClick = { switchTarget = null; switchPassword = ""; switchError = null }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }
    // Close the dialog once the switch succeeded (current account changed).
    LaunchedEffect(current?.id) {
        switchTarget = null
        switchPassword = ""
    }

    if (deleteTarget != null) {
        val target = deleteTarget!!
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = NavySurface,
            shape = RoundedCornerShape(28.dp),
            title = { Text(strings.t("Delete this account?"), color = TextPrimary) },
            text = {
                Text(
                    strings.t("This account will be removed from this device. Your protection settings are not affected."),
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(target.id)
                    deleteTarget = null
                }) { Text(strings.t("Delete"), color = CoralBlocked) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text(strings.cancel, color = TextSecondary) }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SubScreenScaffoldHeader(title = strings.t("Account"), onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            PlanInfoCard(plan)
            // ---- profile card
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 30.dp,
                contentPadding = 22.dp
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AccountAvatar(account = current, size = 88.dp)
                    if (current != null) {
                        Text(current.name, style = MaterialTheme.typography.headlineMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                        Text(current.email, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Pill(if (current.isGoogle) strings.t("Google account") else strings.t("Email account"))
                            Pill(strings.t("Stored only on this device"))
                        }
                    } else {
                        Text(strings.t("Guest mode"), style = MaterialTheme.typography.headlineMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                        Text(
                            strings.t("Sign in to personalize your experience"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        Spacer(modifier = Modifier.size(4.dp))
                        GradientButton(
                            text = strings.t("Sign In / Sign Up"),
                            onClick = onAddAccount,
                            modifier = Modifier.fillMaxWidth().testTag("account_signin")
                        )
                    }
                }
            }

            // ---- registered accounts
            if (auth.accounts.isNotEmpty()) {
                SectionLabel(strings.t("Registered accounts"))
                auth.accounts.forEach { acc ->
                    val isCurrent = acc.id == current?.id
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 20.dp,
                        accent = if (isCurrent) EmeraldPrimary else null,
                        contentPadding = 12.dp
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AccountAvatar(account = acc, size = 44.dp)
                            Spacer(modifier = Modifier.size(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(acc.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary, maxLines = 1)
                                Text(acc.email, style = MaterialTheme.typography.labelMedium, color = TextSecondary, maxLines = 1)
                            }
                            if (isCurrent) {
                                Pill(strings.t("Current"))
                            } else {
                                TextButton(onClick = {
                                    if (acc.isGoogle) {
                                        onSwitch(acc.id, null) { }
                                    } else {
                                        switchTarget = acc
                                        switchPassword = ""
                                        switchError = null
                                    }
                                }) { Text(strings.t("Switch"), color = EmeraldBright, fontWeight = FontWeight.Bold) }
                            }
                            IconButton(onClick = { deleteTarget = acc }) {
                                Icon(Icons.Default.Delete, contentDescription = strings.t("Delete Account"), tint = TextMuted)
                            }
                        }
                    }
                }
            }

            // ---- actions
            OutlinedButton(
                onClick = onAddAccount,
                modifier = Modifier.fillMaxWidth().testTag("account_add"),
                shape = RoundedCornerShape(18.dp)
            ) {
                Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.size(8.dp))
                Text(strings.t("Add Another Account"), modifier = Modifier.padding(vertical = 6.dp))
            }
            if (current != null) {
                OutlinedButton(
                    onClick = onLogout,
                    modifier = Modifier.fillMaxWidth().testTag("account_signout"),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, tint = CoralBlocked, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(strings.t("Sign Out"), color = CoralBlocked, modifier = Modifier.padding(vertical = 6.dp))
                }
            }
            Spacer(modifier = Modifier.size(12.dp))
        }
    }
}

@Composable
private fun Pill(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = EmeraldBright,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(EmeraldContainer)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}
