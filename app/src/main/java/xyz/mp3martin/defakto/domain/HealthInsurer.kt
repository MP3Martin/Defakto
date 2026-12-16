package xyz.mp3martin.defakto.domain

/**
 * Central registry of Czech public health insurers.
 * Used for the configurable insurer label and OSVČ e-filing portal links.
 */
enum class HealthInsurer(
    val code: String,
    val shortName: String,
    val fullName: String,
    val portalUrl: String,
    /** Human-readable name of the insurer's OSVČ portal. */
    val portalName: String,
) {
    VZP("111", "VZP", "Všeobecná zdravotní pojišťovna ČR", "https://point.vzp.cz", "VZP Point"),
    ZPMV("211", "ZPMV", "Zdravotní pojišťovna ministerstva vnitra ČR", "https://eforms.zpmvcr.cz", "eKomunikace ZPMV"),
    CPZP("205", "ČPZP", "Česká průmyslová zdravotní pojišťovna", "https://portal.cpzp.cz", "Portál ČPZP"),
    OZP("207", "OZP", "Oborová zdravotní pojišťovna", "https://www.vitakarta.cz", "Portál OZP"),
    VOZP("201", "VoZP", "Vojenská zdravotní pojišťovna ČR", "https://www.vozp.cz/klientsky-portal", "Klientský portál VoZP"),
    RBP("213", "RBP", "RBP, zdravotní pojišťovna", "https://www.my213.cz", "Moje 213"),
    ZPS("209", "ZPŠ", "Zaměstnanecká pojišťovna Škoda", "https://www.zpskoda.cz/podani-prehledu", "Podání přehledu ZPŠ");

    /** Alias kept for call sites that explicitly refer to the OSVČ e-filing portal. */
    val osvcPortalUrl: String get() = portalUrl

    /** Label shown in the health insurer selector, e.g. "111 – VZP". */
    val selectorLabel: String get() = "$code – $shortName"

    /** Label shown in the useful links card, e.g. "VZP Point (111)". */
    val portalLinkLabel: String get() = "$portalName ($code)"

    companion object {
        const val DEFAULT_CODE = "111"

        val DEFAULT: HealthInsurer get() = VZP

        /** Resolves a stored code, falling back to VZP for missing or unknown values. */
        fun fromCode(code: String?): HealthInsurer =
            entries.firstOrNull { it.code == code?.trim() } ?: DEFAULT
    }
}
