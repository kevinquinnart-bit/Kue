// v2026.12.24
package art.kquinn.kuehealth

// The person's GP, pharmacy, dentist and private cover, their NHS number, and each country's own official pages for
// records and prescriptions. Links only: KueHealth never signs in anywhere or fetches anything. Every address is
// opened by the checks when this list changes; a country with nothing here still has its own contacts.

/** Someone who looks after the person: [kind] is one of [Care.KINDS]. [number]: a membership or patient number. */
data class Carer(
    val id: String,
    val kind: String,
    val name: String,
    val phone: String = "",
    val web: String = "",
    val number: String = "",
)

/** An official page. [repeats]: repeat prescriptions can be ordered there. */
data class CareLink(val name: String, val what: String, val web: String, val repeats: Boolean = false)

/** A country (or one of the UK's four): its official pages, and well-known private or insurance names to start from. */
data class Land(
    val code: String,
    val name: String,
    val links: List<CareLink>,
    val cover: List<Pair<String, String>> = emptyList(),
)

object Care {
    val KINDS = listOf("GP", "Pharmacy", "Dentist", "Optician", "Hospital", "Private cover", "Other")

    private val uk =
        listOf(
            "Bupa" to "https://www.bupa.co.uk/mybupa",
            "AXA Health" to "https://www.axahealth.co.uk/memberlogin",
            "Vitality" to "https://www.vitality.co.uk/",
            "Aviva" to "https://www.aviva.co.uk/help-and-support/managing-your-policy/",
            "WPA" to "https://www.wpa.org.uk/help/wpa-health-app",
            "Benenden Health" to "https://www.benenden.co.uk/",
            "Simplyhealth" to "https://www.simplyhealth.co.uk/",
        )

    val lands =
        listOf(
            Land(
                "GB-ENG",
                "England",
                listOf(
                    CareLink(
                        "NHS App",
                        "Repeat prescriptions, appointments, results",
                        "https://www.nhsapp.service.nhs.uk/",
                        true,
                    ),
                    CareLink(
                        "Find a pharmacy",
                        "Opening times near you",
                        "https://www.nhs.uk/service-search/pharmacy/find-a-pharmacy",
                    ),
                    CareLink(
                        "Find a GP",
                        "Your surgery's phone and website",
                        "https://www.nhs.uk/service-search/find-a-gp",
                    ),
                ),
                uk,
            ),
            Land(
                "GB-SCT",
                "Scotland",
                listOf(
                    CareLink("MyCare.scot", "Your medicines and vaccinations", "https://mycare.scot/"),
                    CareLink(
                        "Find a GP or pharmacy",
                        "Repeats are ordered through your surgery",
                        "https://www.nhsinform.scot/scotlands-service-directory/",
                    ),
                ),
                uk,
            ),
            Land(
                "GB-WLS",
                "Wales",
                listOf(
                    CareLink("NHS Wales App", "Repeat prescriptions, appointments", "https://app.nhs.wales/", true),
                    CareLink("Find a GP or pharmacy", "NHS 111 Wales", "https://111.wales.nhs.uk/localservices/"),
                ),
                uk,
            ),
            Land(
                "GB-NIR",
                "Northern Ireland",
                listOf(
                    CareLink(
                        "GP online services",
                        "Repeat prescriptions, appointments",
                        "https://www.nidirect.gov.uk/articles/gp-online-services",
                        true,
                    ),
                    CareLink(
                        "My Care",
                        "Hospital appointments, medicines, results",
                        "https://www.nidirect.gov.uk/services/view-your-medical-records-online-using-my-care",
                    ),
                ),
                uk,
            ),
            Land(
                "IE",
                "Ireland",
                listOf(
                    CareLink(
                        "HSE Health App",
                        "Medicines, appointments, vaccinations",
                        "https://www2.hse.ie/health-app/about-your-hse-health-app/",
                    ),
                    CareLink("Find a GP", "HSE", "https://www2.hse.ie/services/find-a-gp/"),
                ),
                listOf(
                    "Vhi" to "https://www.vhi.ie/",
                    "Laya Healthcare" to "https://www.layahealthcare.ie/",
                    "Irish Life Health" to "https://www.irishlifehealth.ie/",
                    "Level Health" to "https://www.levelhealth.ie/",
                ),
            ),
            Land(
                "US",
                "United States",
                listOf(
                    CareLink("MyChart", "Many clinics' records and refills", "https://www.mychart.org/"),
                    CareLink("Medicare", "Cover, claims and drug plans", "https://www.medicare.gov/"),
                    CareLink(
                        "VA prescriptions",
                        "Refill and track, for veterans",
                        "https://www.va.gov/health-care/refill-track-prescriptions/",
                        true,
                    ),
                ),
                listOf(
                    "UnitedHealthcare" to "https://www.uhc.com/",
                    "Blue Cross Blue Shield" to "https://www.bcbs.com/",
                    "Aetna" to "https://www.aetna.com/",
                    "Cigna" to "https://www.cigna.com/",
                    "Kaiser Permanente" to "https://healthy.kaiserpermanente.org/",
                    "Humana" to "https://www.humana.com/",
                ),
            ),
            Land(
                "CA",
                "Canada",
                listOf(
                    CareLink("Alberta", "MyHealth Records", "https://myhealth.alberta.ca/myHealthRecords"),
                    CareLink("British Columbia", "Health Gateway", "https://www.healthgateway.gov.bc.ca/"),
                    CareLink("Ontario", "Health811", "https://health811.ontario.ca/"),
                    CareLink("Quebec", "Carnet santé", "https://carnetsante.gouv.qc.ca/"),
                    CareLink("Saskatchewan", "MySaskHealthRecord", "https://www.ehealthsask.ca/MySaskHealthRecord/"),
                ),
                listOf(
                    "Sun Life" to "https://www.sunlife.ca/",
                    "Manulife" to "https://www.manulife.ca/",
                    "Canada Life" to "https://www.canadalife.com/",
                ),
            ),
            Land(
                "AU",
                "Australia",
                listOf(
                    CareLink(
                        "My Health Record",
                        "Records and electronic prescriptions",
                        "https://www.digitalhealth.gov.au/",
                    ),
                    CareLink(
                        "Find a health service",
                        "Healthdirect",
                        "https://www.healthdirect.gov.au/australian-health-services",
                    ),
                ),
                listOf(
                    "Medibank" to "https://www.medibank.com.au/",
                    "Bupa" to "https://www.bupa.com.au/",
                    "HCF" to "https://www.hcf.com.au/",
                    "nib" to "https://www.nib.com.au/",
                    "HBF" to "https://www.hbf.com.au/",
                ),
            ),
            Land(
                "NZ",
                "New Zealand",
                listOf(
                    CareLink(
                        "My Health Account",
                        "Sign in to your health information",
                        "https://www.healthnz.govt.nz/websites-and-apps/my-health-account",
                    ),
                    CareLink(
                        "Manage My Health",
                        "Repeats, if your practice uses it",
                        "https://www.managemyhealth.co.nz/",
                        true,
                    ),
                ),
                listOf(
                    "Southern Cross" to "https://www.southerncross.co.nz/",
                    "nib" to "https://www.nib.co.nz/",
                    "AIA" to "https://www.aia.co.nz/",
                ),
            ),
            Land(
                "FR",
                "France",
                listOf(
                    CareLink("Mon espace santé", "Prescriptions, results, documents", "https://www.monespacesante.fr/"),
                    CareLink("Ameli", "Health insurance account", "https://www.ameli.fr/"),
                ),
            ),
            Land(
                "DE",
                "Germany",
                listOf(
                    CareLink(
                        "ePA für alle",
                        "Your record, through your insurer's app",
                        "https://www.bundesgesundheitsministerium.de/themen/digitalisierung/elektronische-patientenakte/epa-fuer-alle.html",
                    )
                ),
                listOf(
                    "TK" to "https://www.tk.de/",
                    "Barmer" to "https://www.barmer.de/",
                    "DAK" to "https://www.dak.de/",
                    "AOK" to "https://www.aok.de/",
                ),
            ),
            Land(
                "ES",
                "Spain",
                listOf(
                    CareLink(
                        "Historia Clínica Digital",
                        "Your record. Each region has its own app too",
                        "https://www.sanidad.gob.es/areas/saludDigital/historiaClinicaSNS/home.htm",
                    )
                ),
                listOf(
                    "Sanitas (Bupa)" to "https://www.sanitas.es/",
                    "Adeslas" to "https://www.segurcaixaadeslas.es/",
                    "DKV" to "https://dkv.es/",
                    "Asisa" to "https://www.asisa.es/",
                ),
            ),
            Land(
                "IT",
                "Italy",
                listOf(
                    CareLink(
                        "Fascicolo Sanitario",
                        "Prescriptions and reports, by region",
                        "https://www.fascicolosanitario.gov.it/",
                    )
                ),
            ),
            Land(
                "PT",
                "Portugal",
                listOf(CareLink("SNS 24", "Prescriptions, appointments, results", "https://www.sns24.gov.pt/")),
            ),
            Land(
                "NL",
                "Netherlands",
                listOf(CareLink("MedMij", "Apps that hold your own record", "https://medmij.nl/")),
            ),
            Land(
                "BE",
                "Belgium",
                listOf(
                    CareLink(
                        "Ma Santé / Mijn Gezondheid",
                        "Prescriptions and records",
                        "https://www.mijngezondheid.belgie.be/",
                    )
                ),
            ),
            Land(
                "CH",
                "Switzerland",
                listOf(CareLink("Patientendossier", "Your electronic record", "https://www.patientendossier.ch/")),
            ),
            Land(
                "AT",
                "Austria",
                listOf(
                    CareLink(
                        "ELGA",
                        "Your record and medicines",
                        "https://www.gesundheit.gv.at/gesundheitsleistungen/elga.html",
                    )
                ),
            ),
            Land("DK", "Denmark", listOf(CareLink("sundhed.dk", "Records and medicines", "https://www.sundhed.dk/"))),
            Land(
                "SE",
                "Sweden",
                listOf(CareLink("1177", "Records, appointments, prescriptions", "https://www.1177.se/")),
            ),
            Land(
                "NO",
                "Norway",
                listOf(CareLink("Helsenorge", "Prescriptions, GP, records", "https://www.helsenorge.no/")),
            ),
            Land(
                "FI",
                "Finland",
                listOf(CareLink("MyKanta", "Prescriptions and records", "https://www.kanta.fi/en/my-kanta-pages")),
            ),
            Land("EE", "Estonia", listOf(CareLink("Terviseportaal", "Your record", "https://www.terviseportaal.ee/"))),
            Land(
                "PL",
                "Poland",
                listOf(
                    CareLink(
                        "Internetowe Konto Pacjenta",
                        "E-prescriptions and records",
                        "https://pacjent.gov.pl/internetowe-konto-pacjenta",
                    )
                ),
                listOf("LUX MED (Bupa)" to "https://www.luxmed.pl/", "Medicover" to "https://www.medicover.pl/"),
            ),
            Land("CZ", "Czechia", listOf(CareLink("eZdraví", "The state's health portal", "https://ezdravi.gov.cz/"))),
            Land("GR", "Greece", listOf(CareLink("MyHealth", "Prescriptions and records", "https://myhealth.gov.gr/"))),
        )

    /**
     * Which land's pages to show: the one chosen, else the phone's country (England first for the UK). Null: none here.
     */
    fun land(chosen: String, country: String): Land? =
        lands.firstOrNull { it.code == chosen }
            ?: if (chosen == NONE) null else lands.firstOrNull { it.code == country || it.code.startsWith("$country-") }

    /** "Another country" picked on purpose. */
    const val NONE = "-"

    /** What the health service's number is called there; null outside the UK. */
    fun numberName(land: Land?): String? =
        when (land?.code) {
            "GB-ENG",
            "GB-WLS" -> "NHS number"
            "GB-SCT" -> "CHI number"
            "GB-NIR" -> "Health and Care number"
            else -> null
        }

    /** The ten digits of a UK health number, or null when it can't be one: its last digit checks the rest. */
    fun number(text: String): String? {
        val d = text.filter { it.isDigit() }
        if (d.length != 10 || text.any { !it.isDigit() && it != ' ' && it != '-' } || d.toSet().size == 1) return null
        val check = (11 - (0 until 9).sumOf { (d[it] - '0') * (10 - it) } % 11).let { if (it == 11) 0 else it }
        return d.takeIf { check == d[9] - '0' }
    }

    /** "943 476 5919", how the NHS writes it. */
    fun spaced(d: String) = if (d.length == 10) d.take(3) + " " + d.substring(3, 6) + " " + d.drop(6) else d

    /** A web address typed as "bupa.co.uk" or in full; null when it isn't one. Only ever a web page. */
    fun web(text: String): String? {
        val t = text.trim()
        if (t.isEmpty()) return ""
        val u = if (Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(t)) t else "https://$t"
        return u.takeIf {
            Regex("^https?://[\\p{L}\\p{N}-]+(\\.[\\p{L}\\p{N}-]+)+(:\\d+)?([/?#]\\S*)?$", RegexOption.IGNORE_CASE)
                .matches(it)
        }
    }

    /** A phone number as typed; null when it isn't one. */
    fun phone(text: String): String? =
        text.trim().takeIf { t ->
            t.isEmpty() || (t.count { it.isDigit() } in 3..15 && t.all { it.isDigit() || it in " +()-" })
        }
}
