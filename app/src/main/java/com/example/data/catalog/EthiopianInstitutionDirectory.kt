package com.example.data.catalog

import androidx.annotation.DrawableRes
import com.example.R

object InstitutionKind {
    const val BANK = "BANK"
    const val WALLET = "WALLET"
}

enum class OperatingStatus(val label: String) {
    COMMERCIALIZED("Active"),
    SPECIALIZED("Active • Specialized"),
    INTEREST_FREE("Active • Interest-Free"),
    PILOT("Pilot"),
    LEGACY("Legacy")
}

enum class SmsSupportLevel(val label: String) {
    VERIFIED_AUTO("Verified SMS Auto-Sync"),
    MANUAL_ONLY("Manual Entry")
}

data class FinancialInstitution(
    val id: String,
    val officialName: String,
    val shortName: String,
    val amharicName: String,
    val initials: String,
    val kind: String, // BANK or WALLET
    val operatingStatus: OperatingStatus,
    val smsSupport: SmsSupportLevel,
    val primaryColorHex: Long,
    val secondaryColorHex: Long,
    val formerOrAliasNames: List<String> = emptyList(),
    val operatorOrParent: String = "",
    val nbeReferenceNote: String = "",
    val defaultAccountType: String = if (kind == InstitutionKind.WALLET) "MOBILE_WALLET" else "SAVINGS",
    @DrawableRes val logoResId: Int? = null,
    val logoContainerColorHex: Long? = null
) {
    val name: String get() = officialName
    val formerNames: List<String> get() = formerOrAliasNames
    val operatorName: String get() = operatorOrParent
    val supportsVerifiedSms: Boolean get() = smsSupport == SmsSupportLevel.VERIFIED_AUTO

    fun matchesQuery(query: String): Boolean {
        if (query.isBlank()) return true
        val q = query.trim()
        return officialName.contains(q, ignoreCase = true) ||
            shortName.contains(q, ignoreCase = true) ||
            amharicName.contains(q, ignoreCase = true) ||
            initials.contains(q, ignoreCase = true) ||
            operatorOrParent.contains(q, ignoreCase = true) ||
            formerOrAliasNames.any { it.contains(q, ignoreCase = true) }
    }
}

/**
 * Authoritative, extensible Ethiopian Bank and Digital Wallet directory.
 *
 * Banks reference: National Bank of Ethiopia registered banks (https://nbe.gov.et/financial-institutions/banks/)
 * Wallets reference: National Bank of Ethiopia Payment Instrument Issuers (https://nbe.gov.et/payment-instrument-issuers-system-operators/)
 *
 * Renamed banks are consolidated into a single canonical entry with searchable former-name aliases
 * (e.g., Hibret Bank [formerly United Bank], Global Bank Ethiopia [formerly Debub Global Bank],
 * Oromia Bank [formerly Oromia International Bank], Lion International Bank [Anbesa Bank]).
 *
 * Pure payment gateways and national switches (e.g., EthSwitch, PSS) are excluded from personal wallets.
 */
object EthiopianInstitutionDirectory {

    val BANKS: List<FinancialInstitution> = listOf(
        // State-Owned Banks
        FinancialInstitution(
            id = "cbe",
            officialName = "Commercial Bank of Ethiopia",
            shortName = "CBE",
            amharicName = "የኢትዮጵያ ንግድ ባንክ",
            initials = "CBE",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.VERIFIED_AUTO,
            primaryColorHex = 0xFF6B21A8,
            secondaryColorHex = 0xFFD97706,
            formerOrAliasNames = listOf("CBE", "Commercial Bank"),
            nbeReferenceNote = "State-Owned Commercial Bank • NBE Registered",
            logoResId = R.drawable.logo_cbe
        ),
        FinancialInstitution(
            id = "dbe",
            officialName = "Development Bank of Ethiopia",
            shortName = "DBE",
            amharicName = "የኢትዮጵያ ልማት ባንክ",
            initials = "DBE",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.SPECIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF0F766E,
            secondaryColorHex = 0xFF14B8A6,
            nbeReferenceNote = "State-Owned Policy Bank • NBE Registered",
            logoResId = R.drawable.logo_dbe
        ),

        // Private Commercial, Specialized & Full-Fledged Interest-Free Banks (NBE Official Registry)
        FinancialInstitution(
            id = "awash",
            officialName = "Awash Bank",
            shortName = "Awash",
            amharicName = "አዋሽ ባንክ",
            initials = "AW",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.VERIFIED_AUTO,
            primaryColorHex = 0xFF1E3A8A,
            secondaryColorHex = 0xFFEA580C,
            formerOrAliasNames = listOf("Awash International Bank", "Awash Bank S.C."),
            nbeReferenceNote = "Private Commercial Bank • NBE Registered",
            logoResId = R.drawable.logo_awash
        ),
        FinancialInstitution(
            id = "dashen",
            officialName = "Dashen Bank",
            shortName = "Dashen",
            amharicName = "ዳሸን ባንክ",
            initials = "DB",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.VERIFIED_AUTO,
            primaryColorHex = 0xFF1D4ED8,
            secondaryColorHex = 0xFF38BDF8,
            formerOrAliasNames = listOf("Dashen Bank S.C."),
            nbeReferenceNote = "Private Commercial Bank • NBE Registered",
            logoResId = R.drawable.logo_dashen
        ),
        FinancialInstitution(
            id = "boa",
            officialName = "Bank of Abyssinia",
            shortName = "Abyssinia",
            amharicName = "አቢሲኒያ ባንክ",
            initials = "BoA",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.VERIFIED_AUTO,
            primaryColorHex = 0xFFB45309,
            secondaryColorHex = 0xFFF59E0B,
            formerOrAliasNames = listOf("Abyssinia Bank", "BoA"),
            nbeReferenceNote = "Private Commercial Bank • NBE Registered",
            logoResId = R.drawable.logo_boa
        ),
        FinancialInstitution(
            id = "wegagen",
            officialName = "Wegagen Bank",
            shortName = "Wegagen",
            amharicName = "ወጋገን ባንክ",
            initials = "WG",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFFEA580C,
            secondaryColorHex = 0xFF1E3A8A,
            formerOrAliasNames = listOf("Wegagen Bank S.C."),
            nbeReferenceNote = "Private Commercial Bank • NBE Registered",
            logoResId = R.drawable.logo_wegagen
        ),
        FinancialInstitution(
            id = "hibret",
            officialName = "Hibret Bank",
            shortName = "Hibret",
            amharicName = "ህብረት ባንክ",
            initials = "HB",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF0E7490,
            secondaryColorHex = 0xFF7C3AED,
            formerOrAliasNames = listOf("United Bank", "United Bank S.C.", "Hibret Bank S.C."),
            nbeReferenceNote = "Formerly United Bank S.C. • NBE Registered",
            logoResId = R.drawable.logo_hibret
        ),
        FinancialInstitution(
            id = "nib",
            officialName = "Nib International Bank",
            shortName = "Nib Bank",
            amharicName = "ንብ ኢንተርናሽናል ባንክ",
            initials = "NIB",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF92400E,
            secondaryColorHex = 0xFFFACC15,
            formerOrAliasNames = listOf("Nib Bank", "NIB"),
            nbeReferenceNote = "Private Commercial Bank • NBE Registered",
            logoResId = R.drawable.logo_nib
        ),
        FinancialInstitution(
            id = "coop",
            officialName = "Cooperative Bank of Oromia",
            shortName = "Coop Bank",
            amharicName = "የኦሮሚያ ኅብረት ሥራ ባንክ",
            initials = "CBO",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF0284C7,
            secondaryColorHex = 0xFF1E293B,
            formerOrAliasNames = listOf("Coop Bank", "CBO", "CoopBank"),
            nbeReferenceNote = "Private Commercial Bank • NBE Registered",
            logoResId = R.drawable.logo_coop
        ),
        FinancialInstitution(
            id = "lion",
            officialName = "Lion International Bank",
            shortName = "Lion Bank",
            amharicName = "አንበሳ ኢንተርናሽናል ባንክ",
            initials = "LIB",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF0369A1,
            secondaryColorHex = 0xFFD97706,
            formerOrAliasNames = listOf("Anbesa Bank", "Anbessa Bank", "LIB"),
            nbeReferenceNote = "Also known as Anbesa Bank • NBE Registered",
            logoResId = R.drawable.logo_lion
        ),
        FinancialInstitution(
            id = "zemen",
            officialName = "Zemen Bank",
            shortName = "Zemen",
            amharicName = "ዘመን ባንክ",
            initials = "ZB",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFFB91C1C,
            secondaryColorHex = 0xFF1E293B,
            formerOrAliasNames = listOf("Zemen Bank S.C."),
            nbeReferenceNote = "Private Commercial Bank • NBE Registered",
            logoResId = R.drawable.logo_zemen
        ),
        FinancialInstitution(
            id = "oromia",
            officialName = "Oromia Bank",
            shortName = "Oromia",
            amharicName = "ኦሮሚያ ባንክ",
            initials = "OB",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF15803D,
            secondaryColorHex = 0xFF0284C7,
            formerOrAliasNames = listOf("Oromia International Bank", "OIB", "Oromia Bank S.C."),
            nbeReferenceNote = "Formerly Oromia International Bank • NBE Registered",
            logoResId = R.drawable.logo_oromia
        ),
        FinancialInstitution(
            id = "berhan",
            officialName = "Berhan Bank",
            shortName = "Berhan",
            amharicName = "ብርሃን ባንክ",
            initials = "BB",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF1E40AF,
            secondaryColorHex = 0xFFF59E0B,
            formerOrAliasNames = listOf("Berhan International Bank", "Berhan Bank S.C."),
            nbeReferenceNote = "Private Commercial Bank • NBE Registered",
            logoResId = R.drawable.logo_berhan
        ),
        FinancialInstitution(
            id = "bunna",
            officialName = "Bunna Bank",
            shortName = "Bunna",
            amharicName = "ቡና ባንክ",
            initials = "BN",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF78350F,
            secondaryColorHex = 0xFFD97706,
            formerOrAliasNames = listOf("Bunna International Bank", "Bunna Bank S.C."),
            nbeReferenceNote = "Private Commercial Bank • NBE Registered",
            logoResId = R.drawable.logo_bunna
        ),
        FinancialInstitution(
            id = "abay",
            officialName = "Abay Bank",
            shortName = "Abay",
            amharicName = "ዓባይ ባንክ",
            initials = "AB",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF1D4ED8,
            secondaryColorHex = 0xFF0EA5E9,
            formerOrAliasNames = listOf("Abay Bank S.C."),
            nbeReferenceNote = "Private Commercial Bank • NBE Registered",
            logoResId = R.drawable.logo_abay
        ),
        FinancialInstitution(
            id = "addis",
            officialName = "Addis International Bank",
            shortName = "Addis Bank",
            amharicName = "አዲስ ኢንተርናሽናል ባንክ",
            initials = "AdIB",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF0284C7,
            secondaryColorHex = 0xFFEAB308,
            formerOrAliasNames = listOf("AdIB"),
            nbeReferenceNote = "Private Commercial Bank • NBE Registered",
            logoResId = R.drawable.logo_addis
        ),
        FinancialInstitution(
            id = "enat",
            officialName = "Enat Bank",
            shortName = "Enat",
            amharicName = "እናት ባንክ",
            initials = "EN",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF9D174D,
            secondaryColorHex = 0xFFF43F5E,
            formerOrAliasNames = listOf("Enat Bank S.C."),
            nbeReferenceNote = "Private Commercial Bank • NBE Registered",
            logoResId = R.drawable.logo_enat
        ),
        FinancialInstitution(
            id = "global",
            officialName = "Global Bank Ethiopia",
            shortName = "Global Bank",
            amharicName = "ግሎባል ባንክ ኢትዮጵያ",
            initials = "GBE",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF1E3A8A,
            secondaryColorHex = 0xFF10B981,
            formerOrAliasNames = listOf("Debub Global Bank", "Debub Global Bank S.C."),
            nbeReferenceNote = "Formerly Debub Global Bank • NBE Registered",
            logoResId = R.drawable.logo_global
        ),
        FinancialInstitution(
            id = "zamzam",
            officialName = "ZamZam Bank",
            shortName = "ZamZam",
            amharicName = "ዘምዘም ባንክ",
            initials = "ZZ",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.INTEREST_FREE,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF047857,
            secondaryColorHex = 0xFFD97706,
            defaultAccountType = "INTEREST_FREE",
            nbeReferenceNote = "Full-Fledged Interest-Free Bank • NBE Registered",
            logoResId = R.drawable.logo_zamzam
        ),
        FinancialInstitution(
            id = "hijra",
            officialName = "Hijra Bank",
            shortName = "Hijra",
            amharicName = "ሂጅራ ባንክ",
            initials = "HJ",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.INTEREST_FREE,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF065F46,
            secondaryColorHex = 0xFF34D399,
            defaultAccountType = "INTEREST_FREE",
            nbeReferenceNote = "Full-Fledged Interest-Free Bank • NBE Registered",
            logoResId = R.drawable.logo_hijra
        ),
        FinancialInstitution(
            id = "goh_betoch",
            officialName = "Goh Betoch Bank",
            shortName = "Goh Betoch",
            amharicName = "ጎህ ቤቶች ባንክ",
            initials = "GB",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.SPECIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF334155,
            secondaryColorHex = 0xFFF59E0B,
            nbeReferenceNote = "Mortgage & Housing Bank • NBE Registered",
            logoResId = R.drawable.logo_goh_betoch
        ),
        FinancialInstitution(
            id = "siinqee",
            officialName = "Siinqee Bank",
            shortName = "Siinqee",
            amharicName = "ሲንቄ ባንክ",
            initials = "SQ",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF166534,
            secondaryColorHex = 0xFF84CC16,
            nbeReferenceNote = "Private Commercial Bank • NBE Registered",
            logoResId = R.drawable.logo_siinqee
        ),
        FinancialInstitution(
            id = "amhara",
            officialName = "Amhara Bank",
            shortName = "Amhara",
            amharicName = "አማራ ባንክ",
            initials = "AM",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF1E3A8A,
            secondaryColorHex = 0xFFDC2626,
            nbeReferenceNote = "Private Commercial Bank • NBE Registered",
            logoResId = R.drawable.logo_amhara
        ),
        FinancialInstitution(
            id = "ahadu",
            officialName = "Ahadu Bank",
            shortName = "Ahadu",
            amharicName = "አሀዱ ባንክ",
            initials = "AH",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF7F1D1D,
            secondaryColorHex = 0xFFD97706,
            nbeReferenceNote = "Private Commercial Bank • NBE Registered",
            logoResId = R.drawable.logo_ahadu
        ),
        FinancialInstitution(
            id = "tsehay",
            officialName = "Tsehay Bank",
            shortName = "Tsehay",
            amharicName = "ፀሐይ ባንክ",
            initials = "TS",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFFB45309,
            secondaryColorHex = 0xFFFBBF24,
            nbeReferenceNote = "Private Commercial Bank • NBE Registered",
            logoResId = R.drawable.logo_tsehay
        ),
        FinancialInstitution(
            id = "tsedey",
            officialName = "Tsedey Bank",
            shortName = "Tsedey",
            amharicName = "ፀደይ ባንክ",
            initials = "TD",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF15803D,
            secondaryColorHex = 0xFF22C55E,
            nbeReferenceNote = "Private Commercial Bank • NBE Registered",
            logoResId = R.drawable.logo_tsedey
        ),
        FinancialInstitution(
            id = "gadaa",
            officialName = "Gadaa Bank",
            shortName = "Gadaa",
            amharicName = "ገዳ ባንክ",
            initials = "GD",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF991B1B,
            secondaryColorHex = 0xFF0F172A,
            nbeReferenceNote = "Private Commercial Bank • NBE Registered",
            logoResId = R.drawable.logo_gadaa
        ),
        FinancialInstitution(
            id = "omo",
            officialName = "Omo Bank",
            shortName = "Omo",
            amharicName = "ኦሞ ባንክ",
            initials = "OM",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF0369A1,
            secondaryColorHex = 0xFF0D9488,
            nbeReferenceNote = "Private Commercial Bank • NBE Registered",
            logoResId = R.drawable.logo_omo
        ),
        FinancialInstitution(
            id = "sidama",
            officialName = "Sidama Bank",
            shortName = "Sidama",
            amharicName = "ሲዳማ ባንክ",
            initials = "SD",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF0F766E,
            secondaryColorHex = 0xFF10B981,
            nbeReferenceNote = "Private Commercial Bank • NBE Registered",
            logoResId = R.drawable.logo_sidama,
            logoContainerColorHex = 0xFF0F766E
        ),
        FinancialInstitution(
            id = "rammis",
            officialName = "Rammis Bank",
            shortName = "Rammis",
            amharicName = "ራሚስ ባንክ",
            initials = "RM",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.INTEREST_FREE,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF064E3B,
            secondaryColorHex = 0xFF10B981,
            defaultAccountType = "INTEREST_FREE",
            nbeReferenceNote = "Full-Fledged Interest-Free Bank • NBE Registered",
            logoResId = R.drawable.logo_rammis
        ),
        FinancialInstitution(
            id = "siket",
            officialName = "Siket Bank",
            shortName = "Siket",
            amharicName = "ስኬት ባንክ",
            initials = "SK",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF1D4ED8,
            secondaryColorHex = 0xFF10B981,
            nbeReferenceNote = "Private Commercial Bank • NBE Registered",
            logoResId = R.drawable.logo_siket
        ),
        FinancialInstitution(
            id = "shabelle",
            officialName = "Shabelle Bank",
            shortName = "Shabelle",
            amharicName = "ሸበሌ ባንክ",
            initials = "SH",
            kind = InstitutionKind.BANK,
            operatingStatus = OperatingStatus.INTEREST_FREE,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF047857,
            secondaryColorHex = 0xFF0EA5E9,
            defaultAccountType = "INTEREST_FREE",
            nbeReferenceNote = "Full-Fledged Interest-Free Bank • NBE Registered",
            logoResId = R.drawable.logo_shabelle
        )
    )

    val WALLETS: List<FinancialInstitution> = listOf(
        // Commercialized NBE Licensed Payment Instrument Issuers & Bank-Led Wallets
        FinancialInstitution(
            id = "telebirr",
            officialName = "Telebirr",
            shortName = "Telebirr",
            amharicName = "ቴሌብር",
            initials = "TB",
            kind = InstitutionKind.WALLET,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.VERIFIED_AUTO,
            primaryColorHex = 0xFF0072CE,
            secondaryColorHex = 0xFF8CC63F,
            formerOrAliasNames = listOf("Ethio Telecom", "127"),
            operatorOrParent = "Ethio Telecom",
            nbeReferenceNote = "NBE Licensed PII (NPS PII/01/2021) • Commercialized",
            logoResId = R.drawable.logo_telebirr
        ),
        FinancialInstitution(
            id = "mpesa",
            officialName = "M-PESA Ethiopia",
            shortName = "M-PESA",
            amharicName = "ኤም-ፔሳ ኢትዮጵያ",
            initials = "MP",
            kind = InstitutionKind.WALLET,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.VERIFIED_AUTO,
            primaryColorHex = 0xFF15803D,
            secondaryColorHex = 0xFFDC2626,
            formerOrAliasNames = listOf("MPESA", "Safaricom M-PESA", "Safaricom Ethiopia"),
            operatorOrParent = "Safaricom Ethiopia PLC",
            nbeReferenceNote = "NBE Licensed PII (NPS/PII/003/2023) • Commercialized",
            logoResId = R.drawable.logo_mpesa
        ),
        FinancialInstitution(
            id = "cbe_birr",
            officialName = "CBE Birr",
            shortName = "CBE Birr",
            amharicName = "ሲቢኢ ብር",
            initials = "CB",
            kind = InstitutionKind.WALLET,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.VERIFIED_AUTO,
            primaryColorHex = 0xFF7E22CE,
            secondaryColorHex = 0xFFEAB308,
            formerOrAliasNames = listOf("CBEBirr", "CBE Birr Plus"),
            operatorOrParent = "Commercial Bank of Ethiopia",
            nbeReferenceNote = "Bank-Led Digital Wallet • Commercialized",
            logoResId = R.drawable.logo_cbe_birr
        ),
        FinancialInstitution(
            id = "kacha",
            officialName = "Kacha",
            shortName = "Kacha",
            amharicName = "ካቻ",
            initials = "KC",
            kind = InstitutionKind.WALLET,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFFEA580C,
            secondaryColorHex = 0xFFF59E0B,
            formerOrAliasNames = listOf("Kacha Digital Financial Services"),
            operatorOrParent = "Kacha Digital Financial Services S.C.",
            nbeReferenceNote = "NBE Licensed PII (NPS/PII/002/2022) • Commercialized",
            logoResId = R.drawable.logo_kacha
        ),
        FinancialInstitution(
            id = "yaya",
            officialName = "YaYa Wallet",
            shortName = "YaYa",
            amharicName = "ያያ ዋሌት",
            initials = "YY",
            kind = InstitutionKind.WALLET,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF2563EB,
            secondaryColorHex = 0xFF06B6D4,
            formerOrAliasNames = listOf("Yaya Payment Instrument Issuer"),
            operatorOrParent = "YaYa Payment Instrument Issuer S.C.",
            nbeReferenceNote = "NBE Licensed PII (NPS/PII/004/2023) • Commercialized",
            logoResId = R.drawable.logo_yaya
        ),
        FinancialInstitution(
            id = "awash_birr",
            officialName = "AwashBirr",
            shortName = "AwashBirr",
            amharicName = "አዋሽ ብር",
            initials = "AB",
            kind = InstitutionKind.WALLET,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF1E40AF,
            secondaryColorHex = 0xFFF97316,
            formerOrAliasNames = listOf("Awash Birr", "AwashBirr Pro"),
            operatorOrParent = "Awash Bank",
            nbeReferenceNote = "Bank-Led Digital Wallet • Commercialized",
            logoResId = R.drawable.logo_awash_birr
        ),
        FinancialInstitution(
            id = "coopay_ebirr",
            officialName = "COOPay E-Birr",
            shortName = "COOPay",
            amharicName = "ኩፔይ ኢ-ብር",
            initials = "CP",
            kind = InstitutionKind.WALLET,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF0284C7,
            secondaryColorHex = 0xFF10B981,
            formerOrAliasNames = listOf("E-Birr", "Ebirr", "COOPay"),
            operatorOrParent = "Cooperative Bank of Oromia",
            nbeReferenceNote = "Bank-Led Digital Wallet • Commercialized",
            logoResId = R.drawable.logo_coopay_ebirr
        ),
        FinancialInstitution(
            id = "amole",
            officialName = "Amole",
            shortName = "Amole",
            amharicName = "አሞሌ",
            initials = "AM",
            kind = InstitutionKind.WALLET,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF1D4ED8,
            secondaryColorHex = 0xFF0EA5E9,
            formerOrAliasNames = listOf("Dashen Amole"),
            operatorOrParent = "Dashen Bank",
            nbeReferenceNote = "Bank-Led Digital Wallet • Commercialized",
            logoResId = R.drawable.logo_amole
        ),
        FinancialInstitution(
            id = "apollo",
            officialName = "Apollo",
            shortName = "Apollo",
            amharicName = "አፖሎ",
            initials = "AP",
            kind = InstitutionKind.WALLET,
            operatingStatus = OperatingStatus.COMMERCIALIZED,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFFD97706,
            secondaryColorHex = 0xFF0F172A,
            formerOrAliasNames = listOf("Apollo Digital Banking", "BoA Apollo"),
            operatorOrParent = "Bank of Abyssinia",
            nbeReferenceNote = "Bank-Led Digital Wallet • Commercialized",
            logoResId = R.drawable.logo_apollo,
            logoContainerColorHex = 0xFF0F172A
        ),

        // Pilot & Emerging Wallets
        FinancialInstitution(
            id = "tolopay",
            officialName = "ToloPay",
            shortName = "ToloPay",
            amharicName = "ቶሎፔይ",
            initials = "TP",
            kind = InstitutionKind.WALLET,
            operatingStatus = OperatingStatus.PILOT,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF4F46E5,
            secondaryColorHex = 0xFF818CF8,
            operatorOrParent = "ToloPay Payment Instrument Issuer",
            nbeReferenceNote = "NBE PII Framework • Pilot Service"
        ),

        // Legacy Wallets
        FinancialInstitution(
            id = "hellocash",
            officialName = "HelloCash",
            shortName = "HelloCash",
            amharicName = "ሄሎካሽ",
            initials = "HC",
            kind = InstitutionKind.WALLET,
            operatingStatus = OperatingStatus.LEGACY,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF0D9488,
            secondaryColorHex = 0xFF64748B,
            operatorOrParent = "BelCash / Partner Banks",
            nbeReferenceNote = "Legacy Mobile Money Service"
        ),
        FinancialInstitution(
            id = "mbirr",
            officialName = "M-Birr",
            shortName = "M-Birr",
            amharicName = "ኤም-ብር",
            initials = "MB",
            kind = InstitutionKind.WALLET,
            operatingStatus = OperatingStatus.LEGACY,
            smsSupport = SmsSupportLevel.MANUAL_ONLY,
            primaryColorHex = 0xFF475569,
            secondaryColorHex = 0xFF94A3B8,
            operatorOrParent = "M-Birr / Partner MFIs",
            nbeReferenceNote = "Legacy Pioneer Mobile Money Service"
        )
    )

    val ALL_INSTITUTIONS: List<FinancialInstitution> = BANKS + WALLETS

    private val byIdMap: Map<String, FinancialInstitution> = ALL_INSTITUTIONS.associateBy { it.id }

    fun findById(id: String?): FinancialInstitution? = id?.let { byIdMap[it.trim().lowercase()] }

    fun findByNameOrAlias(name: String): FinancialInstitution? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        val lower = clean.lowercase()
        if (lower in setOf("other bank", "other", "unknown", "unknown bank", "unidentified", "external", "other wallet")) {
            return null
        }
        return ALL_INSTITUTIONS.firstOrNull { inst ->
            inst.id.equals(clean, ignoreCase = true) ||
                inst.officialName.equals(clean, ignoreCase = true) ||
                inst.shortName.equals(clean, ignoreCase = true) ||
                inst.formerOrAliasNames.any { it.equals(clean, ignoreCase = true) }
        } ?: ALL_INSTITUTIONS.firstOrNull { inst ->
            inst.officialName.contains(clean, ignoreCase = true) ||
                inst.formerOrAliasNames.any { it.contains(clean, ignoreCase = true) }
        }
    }

    fun searchBanks(query: String): List<FinancialInstitution> =
        if (query.isBlank()) BANKS else BANKS.filter { it.matchesQuery(query) }

    fun searchWallets(query: String, statusFilter: OperatingStatus? = null): List<FinancialInstitution> =
        WALLETS.filter { inst ->
            (statusFilter == null || inst.operatingStatus == statusFilter) && inst.matchesQuery(query)
        }

    fun search(query: String, kind: String? = null): List<FinancialInstitution> {
        val pool = when (kind) {
            InstitutionKind.BANK -> BANKS
            InstitutionKind.WALLET -> WALLETS
            else -> ALL_INSTITUTIONS
        }
        return if (query.isBlank()) pool else pool.filter { it.matchesQuery(query) }
    }

    fun inferInstitutionId(bankName: String): String {
        val clean = bankName.trim()
        if (clean.isEmpty()) return "cbe"
        val lower = clean.lowercase()
        if (lower.contains("cbe birr") || lower.contains("cbebirr")) return "cbe_birr"
        if (lower.contains("telebirr") || lower.contains("127")) return "telebirr"
        if (lower.contains("m-pesa") || lower.contains("mpesa")) return "mpesa"
        if (lower.contains("awash birr") || lower.contains("awashbirr")) return "awash_birr"
        if (lower == "cbe" || lower.contains("commercial bank")) return "cbe"
        return findByNameOrAlias(clean)?.id ?: lower.replace(Regex("[^a-z0-9]+"), "_").trim('_').ifEmpty { "cbe" }
    }

    fun verifiedSmsInstitutions(): List<FinancialInstitution> =
        ALL_INSTITUTIONS.filter { it.supportsVerifiedSms }
}

typealias FinancialInstitutionInfo = FinancialInstitution
