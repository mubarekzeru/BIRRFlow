package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.catalog.EthiopianInstitutionDirectory
import com.example.data.catalog.FinancialInstitution

/**
 * Consistent, distortion-free institution logo component.
 *
 * - Renders an official bundled drawable asset (ContentScale.Fit) whenever logoResId is provided.
 * - Falls back cleanly to a standardized, brand-accented monogram badge displaying the institution's
 *   official initials (never substituting unrelated clip-art or fabricated imitations of brand marks).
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
    val cornerRadius = (size.value * 0.28f).dp
    val primary = institution?.let { Color(it.primaryColorHex) } ?: Color(0xFF1D4ED8)
    val secondary = institution?.let { Color(it.secondaryColorHex) } ?: Color(0xFF0EA5E9)
    val initials = institution?.initials ?: deriveInitials(fallbackName)
    val fontSize = when {
        size <= 28.dp -> if (initials.length >= 3) 8.sp else 10.sp
        size <= 36.dp -> if (initials.length >= 3) 10.sp else 12.sp
        else -> if (initials.length >= 3) 11.5.sp else 14.sp
    }

    val logoRes = institution?.logoResId
    if (logoRes != null) {
        Surface(
            modifier = modifier.size(size),
            shape = RoundedCornerShape(cornerRadius),
            color = Color.White,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Image(
                painter = painterResource(id = logoRes),
                contentDescription = institution.officialName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp)
            )
        }
    } else {
        Surface(
            modifier = modifier.size(size),
            shape = RoundedCornerShape(cornerRadius),
            border = BorderStroke(1.dp, primary.copy(alpha = 0.28f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(primary, primary.copy(alpha = 0.85f), secondary.copy(alpha = 0.90f))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initials,
                    color = Color.White,
                    fontSize = fontSize,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
            }
        }
    }
}

private fun deriveInitials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when {
        words.isEmpty() -> "BF"
        words.size == 1 -> words[0].take(2).uppercase()
        else -> (words[0].take(1) + words[1].take(1)).uppercase()
    }
}
