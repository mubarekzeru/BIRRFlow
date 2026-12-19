package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.catalog.EthiopianInstitutionDirectory
import com.example.data.catalog.InstitutionKind
import com.example.data.db.AccountEntity
import com.example.data.db.AccountStatus
import com.example.data.db.BalanceSource
import com.example.ui.components.BadgePill
import com.example.ui.components.InstitutionLogo
import com.example.ui.components.formatCurrency
import com.example.ui.theme.AmberPending
import com.example.ui.theme.CoralExpense
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.EmeraldIncome
import com.example.ui.theme.MonoFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AccountDetailsScreen(
    account: AccountEntity,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onUpdateBalance: () -> Unit,
    onToggleIncludeInTotal: (Boolean) -> Unit,
    onToggleHidden: () -> Unit,
    onSetPrimary: () -> Unit,
    onDelete: () -> Unit
) {
    BackHandler(onBack = onBack)

    val institution = remember(account.institutionId, account.institutionName) {
        EthiopianInstitutionDirectory.findById(account.institutionId)
            ?: EthiopianInstitutionDirectory.findByNameOrAlias(account.institutionName)
    }
    val isHidden = account.accountStatus == AccountStatus.HIDDEN
    val hasBalance = account.currentBalance != null
    val verificationLabel = when {
        !hasBalance -> "Balance Unavailable"
        account.balanceSource == BalanceSource.BANK_REPORTED -> "Verified SMS"
        account.balanceSource == BalanceSource.SMS_DERIVED -> "SMS Synced"
        account.balanceSource == BalanceSource.API_SYNCED -> "API Synced"
        account.balanceSource == BalanceSource.MANUAL -> "Manual Entry"
        account.balanceSource == BalanceSource.ESTIMATED -> "Estimated"
        else -> "Balance Unavailable"
    }
    val verificationColor = when {
        !hasBalance -> AmberPending
        account.balanceSource == BalanceSource.BANK_REPORTED || account.balanceSource == BalanceSource.API_SYNCED -> EmeraldIncome
        account.balanceSource == BalanceSource.MANUAL || account.balanceSource == BalanceSource.SMS_DERIVED -> ElectricBlueBright
        else -> AmberPending
    }
    val lastSyncFormatted = remember(account.lastSyncedAt) {
        if (account.lastSyncedAt > 0L) {
            SimpleDateFormat("MMM d, yyyy • HH:mm", Locale.US).format(Date(account.lastSyncedAt))
        } else {
            "Awaiting first bank/wallet SMS"
        }
    }
    val accountTypeLabel = remember(account.accountType) {
        account.accountType.replace('_', ' ').lowercase(Locale.US)
            .split(' ')
            .joinToString(" ") { w -> w.replaceFirstChar { it.titlecase(Locale.US) } }
    }
    val hasDistinctNickname = account.nickname.isNotBlank() &&
        !account.nickname.equals(account.institutionName, ignoreCase = true)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("account_details_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("account_details_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to accounts"
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Account Details",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (account.institutionKind == InstitutionKind.WALLET) "Digital Wallet" else "Bank Account",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Identity & Balance Hero Card
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = if (account.isPrimary && !isHidden) 1.5.dp else 1.dp,
                    color = if (account.isPrimary && !isHidden) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                )
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        InstitutionLogo(
                            institutionId = account.institutionId,
                            fallbackName = account.institutionName,
                            size = 60.dp
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = account.institutionName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (institution != null && institution.amharicName.isNotBlank()) {
                                Text(
                                    text = institution.amharicName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (account.isPrimary && !isHidden) BadgePill("Primary", ElectricBlueBright)
                                if (isHidden) BadgePill("Hidden", AmberPending)
                                BadgePill(verificationLabel, verificationColor)
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Current Balance (${account.currency})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val currentBalance = account.currentBalance
                        if (currentBalance != null) {
                            Text(
                                text = formatCurrency(currentBalance, account.currency),
                                style = MaterialTheme.typography.headlineMedium.copy(fontFamily = MonoFontFamily),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        } else {
                            Text(
                                text = "Balance unavailable",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "Last synced: $lastSyncFormatted",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Account Metadata Card
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Account Information",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    DetailInfoRow("Institution", account.institutionName)
                    if (hasDistinctNickname) {
                        DetailInfoRow("Nickname", account.nickname)
                    }
                    DetailInfoRow(
                        "Account Number",
                        account.maskedAccountNumber.ifBlank { "Not specified" },
                        monospace = account.maskedAccountNumber.isNotBlank()
                    )
                    DetailInfoRow("Account Type", accountTypeLabel)
                    DetailInfoRow("Currency", account.currency)
                    DetailInfoRow("Verification", verificationLabel)
                    DetailInfoRow("Status", if (isHidden) "Hidden from totals" else "Active")
                    if (!isHidden) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Include in Total Balance",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "Count this balance inside your consolidated ${account.currency} total",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = account.includeInTotal,
                                onCheckedChange = onToggleIncludeInTotal,
                                modifier = Modifier.testTag("account_details_include_switch")
                            )
                        }
                    }
                }
            }
        }

        // Account Management Actions Card
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Manage Account",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )

                    if (!isHidden) {
                        Button(
                            onClick = onUpdateBalance,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("account_details_balance_btn")
                        ) {
                            Icon(
                                Icons.Rounded.AccountBalanceWallet,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Update Manual Balance")
                        }
                    }

                    ManagementActionButton(
                        icon = Icons.Rounded.Edit,
                        label = "Edit Account Details",
                        onClick = onEdit,
                        testTag = "account_details_edit_btn"
                    )

                    if (!isHidden) {
                        ManagementActionButton(
                            icon = if (account.isPrimary) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                            label = if (account.isPrimary) "Primary Account" else "Set as Primary Account",
                            tint = if (account.isPrimary) AmberPending else MaterialTheme.colorScheme.onSurface,
                            enabled = !account.isPrimary,
                            onClick = onSetPrimary,
                            testTag = "account_details_primary_btn"
                        )
                    }

                    ManagementActionButton(
                        icon = if (isHidden) Icons.Rounded.Restore else Icons.Rounded.VisibilityOff,
                        label = if (isHidden) "Restore Institution" else "Hide Institution",
                        onClick = onToggleHidden,
                        testTag = "account_details_hide_btn"
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 2.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )

                    OutlinedButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralExpense),
                        border = BorderStroke(1.dp, CoralExpense.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("account_details_delete_btn")
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Remove Account")
                    }
                    Text(
                        text = "Removing an account never deletes your historical transactions or statements.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun DetailInfoRow(
    label: String,
    value: String,
    monospace: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = if (monospace) {
                MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily)
            } else {
                MaterialTheme.typography.bodyMedium
            },
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ManagementActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurface
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) tint else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(label)
    }
}
