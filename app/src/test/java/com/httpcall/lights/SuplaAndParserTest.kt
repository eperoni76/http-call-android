package com.httpcall.lights

import com.httpcall.lights.data.SuplaUrlHelper
import com.httpcall.lights.data.model.LightState
import com.httpcall.lights.data.network.HttpLinkClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SuplaAndParserTest {

    @Test
    fun deriveLightLinks_fromReadUrl_populatesAllFourEndpoints() {
        val links = SuplaUrlHelper.deriveLightLinks(
            "https://svr133.supla.org/direct/346/yAnjdNvSAMf/read"
        )
        assertNotNull(links)
        assertEquals("https://svr133.supla.org/direct/346/yAnjdNvSAMf/read", links!!.readUrl)
        assertEquals("https://svr133.supla.org/direct/346/yAnjdNvSAMf/turn-on", links.turnOnUrl)
        assertEquals("https://svr133.supla.org/direct/346/yAnjdNvSAMf/turn-off", links.turnOffUrl)
        assertEquals("https://svr133.supla.org/direct/346/yAnjdNvSAMf/toggle", links.toggleUrl)
    }

    @Test
    fun deriveLightLinks_fromBaseUrl_populatesAllFourEndpoints() {
        val links = SuplaUrlHelper.deriveLightLinks(
            "https://svr133.supla.org/direct/346/yAnjdNvSAMf/"
        )
        assertNotNull(links)
        assertEquals("https://svr133.supla.org/direct/346/yAnjdNvSAMf/turn-on", links!!.turnOnUrl)
    }

    @Test
    fun deriveLightLinks_invalidInput_returnsNull() {
        assertNull(SuplaUrlHelper.deriveLightLinks("not-a-url"))
    }

    @Test
    fun parseLightState_suplaJsonResponses() {
        val client = HttpLinkClient()
        assertEquals(LightState.ON, client.parseLightStateFromBody("""{"connected":true,"on":true}"""))
        assertEquals(LightState.OFF, client.parseLightStateFromBody("""{"connected":true,"on":false}"""))
        assertEquals(LightState.OFFLINE, client.parseLightStateFromBody("""{"connected":false,"on":false}"""))
        assertEquals(LightState.ON, client.parseLightStateFromBody("true"))
        assertEquals(LightState.OFF, client.parseLightStateFromBody("0"))
    }
}
