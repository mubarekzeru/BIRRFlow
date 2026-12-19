package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.catalog.EthiopianInstitutionDirectory
import com.example.data.catalog.FinancialInstitution
import com.example.data.catalog.InstitutionKind

/**
 * Consistent, distortion-free official institution logo component.
 *
 * - Renders an official bundled drawable asset (ContentScale.Fit) inside a clean white container
 *   with a subtle outline border so dark-ink and transparent logos remain legible in both light
 *   and dark themes without stretching or clipping.
 * - Falls back cleanly to a neutral icon (AccountBalance or AccountBalanceWallet) only when an
 *   official logo asset is genuinely unavailable or the institution is "Other Bank".
 */
@Composable
fun InstitutionLogo(
    institutionId: String?,
    fallbackName: String = "",
    size: Dp = 42.dp,
    modifier: Modifier = Modifier
) {
    val institution = EthiopianInstitutionDirectory.findById(institutionId)
        ?: EthiopianInstitutionDirectory.findByNameOrAlias(fallbackName)
    InstitutionLogoBadge(
        institution = institution,
        fallbackName = fallbackName,
        size = size,
        modifier = modifier
    )
}

@Composable
fun InstitutionLogoBadge(
    institution: FinancialInstitution?,
    fallbackName: String = "",
    size: Dp = 42.dp,
    modifier: Modifier = Modifier
) {
    val cornerRadius = (size.value * 0.26f).coerceIn(4f, 14f).dp
    val logoPadding = when {
        size <= 20.dp -> 2.dp
        size <= 28.dp -> 3.dp
        size <= 38.dp -> 4.dp
        else -> 5.dp
    }
    val logoRes = institution?.logoResId
    if (logoRes != null) {
        val containerColor = institution.logoContainerColorHex?.let { Color(it) } ?: Color.White
        Surface(
            modifier = modifier.size(size),
            shape = RoundedCornerShape(cornerRadius),
            color = containerColor,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
        ) {
            Image(
                painter = painterResource(id = logoRes),
                contentDescription = institution.officialName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(logoPadding)
            )
        }
    } else {
        val isWallet = institution?.kind == InstitutionKind.WALLET ||
            fallbackName.contains("wallet", ignoreCase = true) ||
            fallbackName.contains("birr", ignoreCase = true) ||
            fallbackName.contains("pay", ignoreCase = true) ||
            fallbackName.contains("cash", ignoreCase = true)
        val contentDesc = institution?.officialName ?: fallbackName.ifBlank { "Financial institution" }
        Surface(
            modifier = modifier.size(size),
            shape = RoundedCornerShape(cornerRadius),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isWallet) Icons.Rounded.AccountBalanceWallet else Icons.Rounded.AccountBalance,
                    contentDescription = contentDesc,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size((size.value * 0.56f).dp)
                )
            }
        }
    }
}

