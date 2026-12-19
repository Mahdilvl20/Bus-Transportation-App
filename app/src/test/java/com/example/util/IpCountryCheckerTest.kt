package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class IpCountryCheckerTest {

    @Test
    fun parseCloudflareTraceDetectsIran() {
        val body = """
            fl=21f40
            ip=5.120.10.20
            ts=1766090000.123
            loc=IR
            tls=TLSv1.3
        """.trimIndent()
        val res = IpCountryChecker.parseCloudflareTrace(body)
        assertNotNull(res)
        assertEquals(IpCheckStatus.IRAN, res!!.status)
        assertEquals("IR", res.countryCode)
        assertEquals("5.120.10.20", res.ipAddress)
    }

    @Test
    fun parseCloudflareTraceFlagsNonIranVpn() {
        val body = "ip=91.108.4.1\nloc=DE\n"
        val res = IpCountryChecker.parseCloudflareTrace(body)
        assertNotNull(res)
        assertEquals(IpCheckStatus.NON_IRAN, res!!.status)
        assertEquals("DE", res.countryCode)
        assertEquals("آلمان", IpCountryChecker.countryDisplayNameFa(res.countryCode))
    }

    @Test
    fun parseCountryIsJsonWorksForIranAndForeign() {
        val iran = IpCountryChecker.parseCountryIsJson("""{"ip":"2.180.1.5","country":"ir"}""")
        assertEquals(IpCheckStatus.IRAN, iran?.status)
        assertEquals("IR", iran?.countryCode)

        val nl = IpCountryChecker.parseCountryIsJson("""{"ip":"185.10.20.30","country":"NL"}""")
        assertEquals(IpCheckStatus.NON_IRAN, nl?.status)
        assertEquals("هلند", IpCountryChecker.countryDisplayNameFa(nl?.countryCode))
    }

    @Test
    fun parseIpWhoIsIgnoresFailureEnvelope() {
        val fail = IpCountryChecker.parseIpWhoIsJson("""{"success":false,"country_code":"US"}""")
        assertNull(fail)

        val ok = IpCountryChecker.parseIpWhoIsJson("""{"success":true,"ip":"1.2.3.4","country_code":"US"}""")
        assertEquals(IpCheckStatus.NON_IRAN, ok?.status)
        assertEquals("آمریکا", IpCountryChecker.countryDisplayNameFa(ok?.countryCode))
    }

    @Test
    fun unknownXXIsIgnored() {
        assertNull(IpCountryChecker.fromCountryCode("XX"))
    }
}
