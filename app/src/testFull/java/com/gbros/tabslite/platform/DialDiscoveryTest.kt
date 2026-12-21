package com.gbros.tabslite.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which SSDP answers [DialDiscovery] takes */
class DialDiscoveryTest {
    /** A TV's answer to a search for [service] */
    private fun answer(service: String) =
        "HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=1800\r\nEXT:\r\nLocation: http://192.168.1.20:60000/upnp/dev/desc\r\nST: $service\r\n\r\n"

    @Test
    fun readsTheLocationOfADialDevice() {
        assertEquals("http://192.168.1.20:60000/upnp/dev/desc", DialDiscovery.location(answer("urn:dial-multiscreen-org:service:dial:1")))
    }

    @Test
    fun ignoresOtherServicesAndOtherMessages() {
        assertNull(DialDiscovery.location(answer("upnp:rootdevice")))
        assertNull(DialDiscovery.location("NOTIFY * HTTP/1.1\r\nLOCATION: http://192.168.1.20/\r\nST: urn:dial-multiscreen-org:service:dial:1\r\n\r\n"))
        assertNull(DialDiscovery.location(""))
    }
}
