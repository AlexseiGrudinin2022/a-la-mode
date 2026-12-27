package ru.alamode.wardrobe;

import java.net.URI;
import org.junit.Test;
import static org.junit.Assert.*;

public class ServerAddressTest {
    @Test public void acceptsLocalAddressAndHttps() {
        assertEquals("http://192.168.10.2:8080", ServerAddress.parse(" 192.168.10.2:8080/ ").toString());
        assertEquals("http://lika.mistress", ServerAddress.parse("LIKA.MISTRESS").toString());
        assertEquals("https://mode.example", ServerAddress.parse("https://mode.example/").toString());
    }

    @Test public void rejectsWrongAddresses() {
        for (String value : new String[]{"", "example.org", "file:///tmp", "https://login@host/",
                "https://example.org/a", "http://127.0.0.1:8080", "http://172.32.0.1",
                "http://192.168.1.1:99999", "https://host/?x=1"}) {
            assertThrows(value, IllegalArgumentException.class, () -> ServerAddress.parse(value));
        }
    }

    @Test public void onlySameServerMayReceiveCredentials() {
        URI home = ServerAddress.parse("https://demo.example");
        assertTrue(ServerAddress.matches(home, "https://demo.example:443/api/v1/collages?items=1"));
        assertFalse(ServerAddress.matches(home, "https://demo.example:444/"));
        assertFalse(ServerAddress.matches(home, "https://demo.example.other/"));
        assertFalse(ServerAddress.matches(home, "http://demo.example/"));
        assertFalse(ServerAddress.matches(home, "file:///a"));
    }
}
