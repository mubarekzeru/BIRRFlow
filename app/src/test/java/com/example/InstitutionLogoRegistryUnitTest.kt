package com.example

import com.example.data.catalog.EthiopianInstitutionDirectory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies official local bank/wallet logo integrity:
 * - Zero duplicate or shared drawable resources across unrelated institutions
 * - Key Ethiopian banks and digital wallets carry their own dedicated official drawable
 * - Unidentified institution labels ("Other Bank", "Unknown", etc.) never match a real bank
 */
class InstitutionLogoRegistryUnitTest {

    @Test
    fun allAssignedLogosAreStrictlyUniqueAcrossInstitutions() {
        val withLogos = EthiopianInstitutionDirectory.ALL_INSTITUTIONS.filter { it.logoResId != null }
        assertEquals("Expected 41 verified local official institution logos", 41, withLogos.size)

        val grouped = withLogos.groupBy { it.logoResId }
        val duplicates = grouped.filterValues { it.size > 1 }
        assertTrue(
            "Duplicate logoResId shared across unrelated institutions: ${duplicates.values.map { list -> list.map { it.id } }}",
            duplicates.isEmpty()
        )
    }

    @Test
    fun coreEthiopianBanksAndWalletsHaveDedicatedOfficialLogos() {
        val requiredIds = listOf(
            "cbe", "cbe_birr", "telebirr", "dashen", "awash", "boa", "mpesa",
            "hibret", "wegagen", "nib", "coop", "zemen", "lion", "oromia", "abay",
            "addis", "bunna", "berhan", "enat", "global", "amhara", "ahadu", "dbe",
            "zamzam", "hijra", "goh_betoch", "siinqee", "tsehay", "tsedey", "gadaa", "omo", "sidama",
            "rammis", "siket", "shabelle",
            "kacha", "yaya", "awash_birr", "coopay_ebirr", "amole", "apollo"
        )
        requiredIds.forEach { id ->
            val inst = EthiopianInstitutionDirectory.findById(id)
            assertNotNull("Institution '$id' must exist in directory", inst)
            assertNotNull("Institution '$id' must have a dedicated official logoResId", inst?.logoResId)
        }
    }

    @Test
    fun everyAssignedLogoMapsToExactExpectedDrawableResource() {
        val expectedMap = mapOf(
            "cbe" to R.drawable.logo_cbe,
            "dbe" to R.drawable.logo_dbe,
            "awash" to R.drawable.logo_awash,
            "dashen" to R.drawable.logo_dashen,
            "boa" to R.drawable.logo_boa,
            "wegagen" to R.drawable.logo_wegagen,
            "hibret" to R.drawable.logo_hibret,
            "nib" to R.drawable.logo_nib,
            "coop" to R.drawable.logo_coop,
            "lion" to R.drawable.logo_lion,
            "zemen" to R.drawable.logo_zemen,
            "oromia" to R.drawable.logo_oromia,
            "berhan" to R.drawable.logo_berhan,
            "bunna" to R.drawable.logo_bunna,
            "abay" to R.drawable.logo_abay,
            "addis" to R.drawable.logo_addis,
            "enat" to R.drawable.logo_enat,
            "global" to R.drawable.logo_global,
            "zamzam" to R.drawable.logo_zamzam,
            "hijra" to R.drawable.logo_hijra,
            "goh_betoch" to R.drawable.logo_goh_betoch,
            "siinqee" to R.drawable.logo_siinqee,
            "amhara" to R.drawable.logo_amhara,
            "ahadu" to R.drawable.logo_ahadu,
            "tsehay" to R.drawable.logo_tsehay,
            "tsedey" to R.drawable.logo_tsedey,
            "gadaa" to R.drawable.logo_gadaa,
            "omo" to R.drawable.logo_omo,
            "sidama" to R.drawable.logo_sidama,
            "rammis" to R.drawable.logo_rammis,
            "siket" to R.drawable.logo_siket,
            "shabelle" to R.drawable.logo_shabelle,
            "telebirr" to R.drawable.logo_telebirr,
            "mpesa" to R.drawable.logo_mpesa,
            "cbe_birr" to R.drawable.logo_cbe_birr,
            "kacha" to R.drawable.logo_kacha,
            "yaya" to R.drawable.logo_yaya,
            "awash_birr" to R.drawable.logo_awash_birr,
            "coopay_ebirr" to R.drawable.logo_coopay_ebirr,
            "amole" to R.drawable.logo_amole,
            "apollo" to R.drawable.logo_apollo
        )
        expectedMap.forEach { (id, drawableRes) ->
            val inst = EthiopianInstitutionDirectory.findById(id)
            assertEquals("Wrong logo mapped for '$id'", drawableRes, inst?.logoResId)
        }
    }

    @Test
    fun whiteInkOfficialLogosDeclareDarkContainerColors() {
        val sidama = EthiopianInstitutionDirectory.findById("sidama")
        val apollo = EthiopianInstitutionDirectory.findById("apollo")
        assertNotNull("Sidama white-ink logo needs dark brand container", sidama?.logoContainerColorHex)
        assertNotNull("Apollo white-ink logo needs dark brand container", apollo?.logoContainerColorHex)
    }

    @Test
    fun unidentifiedLabelsNeverResolveToRealBankLogos() {
        listOf("Other Bank", "other bank", "Unknown", "Unknown Bank", "Unidentified", "External", "").forEach { label ->
            assertNull("Label '$label' must return null for neutral fallback icon", EthiopianInstitutionDirectory.findByNameOrAlias(label))
        }
    }

    @Test
    fun institutionsWithoutVerifiedAssetUseNeutralFallbackInsteadOfReusingAnotherLogo() {
        listOf("tolopay", "hellocash", "mbirr").forEach { id ->
            val inst = EthiopianInstitutionDirectory.findById(id)
            assertNotNull("Institution '$id' must remain registered in directory", inst)
            assertNull("Institution '$id' without verified clean logo must stay null (neutral fallback)", inst?.logoResId)
        }
    }
}
