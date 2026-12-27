package ru.alamode.wardrobe;

import java.net.URI;
import org.junit.Test;
import static org.junit.Assert.*;

public class ServerAddressTest {
    @Test public void acceptsLocalAddressAndHttps() {
        URI api = ServerAddress.parse(" 192.168.10.2:8080/api/ ");
        assertEquals("http://192.168.10.2:8080/api", api.toString());
        assertEquals("http://192.168.10.2:8080/api/auth/session", ServerAddress.session(api).toString());
        assertEquals("http://lika.mistress/api", ServerAddress.parse("LIKA.MISTRESS/api").toString());
        assertEquals("https://mode.example/api", ServerAddress.parse("https://mode.example/api").toString());
    }

    @Test public void rejectsWrongAddresses() {
        for (String value : new String[]{"", "example.org/api", "file:///api", "https://login@host/api",
                "https://example.org/a", "http://127.0.0.1:8080/api", "http://172.32.0.1/api",
                "http://192.168.1.1:99999/api", "https://host/api?x=1", "https://host/api#fragment",
                "https://host", "http://192.168.1.1/", "https://host/api/auth/session",
                "https://host/a/../api", "https://host/%61pi", "https://host/api//"}) {
            assertThrows(value, IllegalArgumentException.class, () -> ServerAddress.parse(value));
        }
    }

    @Test public void onlySameServerMayReceiveCredentials() {
        URI home = ServerAddress.parse("https://demo.example/api");
        assertTrue(ServerAddress.matches(home, "https://demo.example/"));
        assertTrue(ServerAddress.isCollage(home, "https://demo.example:443/api/collages?items=1"));
        assertFalse(ServerAddress.isCollage(home, "https://demo.example:444/api/collages?items=1"));
        assertFalse(ServerAddress.isCollage(home, "https://demo.example/collages?items=1"));
        assertFalse(ServerAddress.isCollage(home, "https://demo.example/api/photos/7"));
        assertFalse(ServerAddress.matches(home, "https://demo.example:444/"));
        assertFalse(ServerAddress.matches(home, "https://demo.example.other/"));
        assertFalse(ServerAddress.matches(home, "http://demo.example/"));
        assertFalse(ServerAddress.matches(home, "file:///a"));
    }
}
