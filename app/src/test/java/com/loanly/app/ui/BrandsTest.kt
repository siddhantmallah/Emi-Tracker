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
        assertEquals("Google", title("GOOGLE *Google One"))
        assertEquals("Spotify", title("Spotify India"))
        assertEquals("Swiggy", title("Swiggy Instamart"))
        assertEquals("Jio Payments Bank", title("Jio Payments Bank"))
        assertEquals("Jio", title("Jio Recharge"))
    }

    @Test fun noFalseMatches() {
        assertNull(title("Visakhapatnam Stores"))
        assertNull(title("Ramesh Kumar"))
        assertNull(title(""))
        assertNull(title(null))
        assertEquals("Netflix", title(null, "Netflix"))
    }
}
