package com.loanly.app.data

import java.util.Currency
import java.util.Locale

/**
 * The markets EMI Track is offered in. The region picks the currency, number grouping,
 * short forms (lakh/crore in India, K/M elsewhere), date order and phone prefix.
 */
enum class Region(
    val label: String,
    val flagCode: String,
    val currencyCode: String,
    /** Used for formatting when the phone's own locale isn't from this region. */
    private val fallbackLocale: Locale,
    val dialCode: String,
    /** Countries (ISO 3166 alpha-2) that map to this region. */
    private val countries: Set<String>,
) {
    INDIA("India", "IN", "INR", Locale("en", "IN"), "+91", setOf("IN")),
    UK("United Kingdom", "UK", "GBP", Locale.UK, "+44", setOf("GB", "GG", "JE", "IM")),
    US("United States", "US", "USD", Locale.US, "+1", setOf("US", "PR")),
    EU("Europe (€)", "EU", "EUR", Locale("en", "IE"), "+", EURO_COUNTRIES);

    val currency: Currency get() = Currency.getInstance(currencyCode)

    /** The phone's locale if it belongs to this region (so a German phone gets 1.410 €), else the fallback. */
    fun formatLocale(device: Locale = Locale.getDefault()): Locale =
        if (device.country.uppercase() in countries) device else fallbackLocale

    /** SMS auto-tracking understands Indian bank and lender messages only. */
    val smsTrackingSupported: Boolean get() = this == INDIA

    /** Under GDPR (EU) and UK GDPR, usage analytics need an explicit yes first. */
    val analyticsNeedsOptIn: Boolean get() = this == EU || this == UK

    companion object {
        fun fromDevice(locale: Locale = Locale.getDefault()): Region {
            val country = locale.country.uppercase()
            return entries.firstOrNull { country in it.countries } ?: INDIA
        }
    }
}

/** Euro-area countries plus EEA states that commonly price in euros. */
private val EURO_COUNTRIES = setOf(
    "AT", "BE", "HR", "CY", "EE", "FI", "FR", "DE", "GR", "IE", "IT", "LV", "LT", "LU", "MT",
    "NL", "PT", "SK", "SI", "ES", "BG", "CZ", "DK", "HU", "PL", "RO", "SE",
)
