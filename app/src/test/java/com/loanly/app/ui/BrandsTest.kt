package com.loanly.app.ui

import com.loanly.app.ui.components.Brands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BrandsTest {
    private fun title(vararg n: String?) = Brands.find(*n)?.title

    @Test fun banksFromLendersAndSenders() {
        assertEquals("HDFC Bank", title("HDFC Bank"))
        assertEquals("HDFC Bank", title("VM-HDFCBK"))
        assertEquals("Kotak Mahindra Bank", title("Kotak Prime"))
        assertEquals("State Bank of India", title("SBI"))
        assertEquals("ICICI Bank", title("ICICI Bank ··1234"))
        assertEquals("HSBC", title("HSBC"))
    }

    @Test fun subscriptions() {
        assertEquals("Netflix", title("NETFLIX.COM"))
        assertEquals("YouTube Music", title("YouTube Music Premium"))
        assertEquals("YouTube", title("YouTube Premium"))
        assertEquals("Google Play", title("Google Play"))
        assertEquals("Google One", title("GOOGLE *Google One"))
        assertEquals("Google", title("GOOGLE CLOUD INDIA"))
        assertEquals("Spotify", title("Spotify India"))
        assertEquals("Swiggy", title("Swiggy Instamart"))
        assertEquals("Blinkit", title("Blinkit"))
        assertEquals("Jio Payments Bank", title("Jio Payments Bank"))
        assertEquals("Jio", title("Jio Recharge"))
        assertEquals("Airtel", title("Bharti Airte"))
        assertEquals("Wells Fargo", title("Wells Farg"))
    }

    @Test fun lendersUtilitiesAndMostSpecific() {
        assertEquals("SMFG India Credit", title("SMFG"))
        assertEquals("Fibe", title("Fibe EMI"))
        assertEquals("Bajaj Finance", title("Bajaj Finance Ltd"))
        assertEquals("Mahanagar Gas", title("Mahangar Gas"))
        assertEquals("Google One", title("Google One"))
        assertEquals("HDFC Life", title("HDFC Life Insurance"))
        assertEquals("L&T Finance", title("L&T Finance"))
        assertEquals("Netflix", title("NETFLIXINDIA"))
        assertEquals("Lloyds Bank", title("LLOYDS BANK PLC"))
        assertEquals("Capital One", title("Capital One"))
    }

    @Test fun truncatedNamesAreRestored() {
        assertEquals("Bharti Airtel", Brands.displayName("Bharti Airte"))
        assertEquals("BHARTI AIRTEL", Brands.displayName("BHARTI AIRTE"))
        assertEquals("Zomato", Brands.displayName("Zomato"))
        assertEquals("Ramesh Kumar", Brands.displayName("Ramesh Kumar"))
    }

    @Test fun noFalseMatches() {
        assertNull(title("Visakhapatnam Stores"))
        assertNull(title("Ramesh Kumar"))
        assertNull(title("Bharti Air"))
        assertNull(title("Credit card"))
        assertNull(title("Navigation Store"))
        assertEquals("Kotak Mahindra Bank", title("AD-KOTAKB"))
        assertNull(title(""))
        assertNull(title(null))
        assertEquals("Netflix", title(null, "Netflix"))
    }
}
