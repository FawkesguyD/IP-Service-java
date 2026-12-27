package ip;

import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import java.net.*;
import java.net.http.*;
import java.util.*;
import java.util.regex.*;

import static org.junit.jupiter.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ContractTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private Server server;

    @BeforeAll void start() throws Exception {
        server = new Server(new InetSocketAddress("127.0.0.1", 0));
    }
    @AfterAll void stop() { client.close(); server.close(); }

    private String get(String path, int status, String type) throws Exception {
        URI uri = URI.create("http://127.0.0.1:" + server.port() + path);
        var response = client.send(HttpRequest.newBuilder(uri).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(status, response.statusCode(), path);
        assertTrue(response.headers().firstValue("Content-Type").orElseThrow().startsWith(type));
        return response.body();
    }
    private JsonNode ok(String path) throws Exception {
        return json.readTree(get(path, 200, "application/json"));
    }
    private void invalid(String path) throws Exception {
        assertTrue(json.readTree(get(path, 422, "application/json")).hasNonNull("detail"), path);
    }

    // APP-01, APP-03, API-01
    @Test void health() throws Exception {
        assertEquals(json.readTree("{\"status\":\"ok\"}"), ok("/health"));
    }

    // APP-02, APP-04, APP-06, API-02
    @Test void normalizedIPv4() throws Exception {
        var result = ok("/network?cidr=192.168.1.15/24");
        assertEquals(json.readTree("""
                {"cidr":"192.168.1.0/24","version":4,"network":"192.168.1.0",
                "netmask":"255.255.255.0","broadcast":"192.168.1.255",
                "first_host":"192.168.1.1","last_host":"192.168.1.254","addresses":256,"hosts":254}
                """), result);
        assertEquals(result, ok("/network?cidr=192.168.1.0%2F24"));
    }

    @ParameterizedTest
    @CsvSource({
        "10.0.0.0/31,2,2,10.0.0.0,10.0.0.1",
        "10.0.0.1/32,1,1,10.0.0.1,10.0.0.1",
        "2001:DB8::/64,18446744073709551616,18446744073709551615,2001:db8::1,2001:db8::ffff:ffff:ffff:ffff",
        "::/127,2,2,::,::1", "::1/128,1,1,::1,::1",
        "::/0,340282366920938463463374607431768211456,340282366920938463463374607431768211455,::1,ffff:ffff:ffff:ffff:ffff:ffff:ffff:ffff"
    })
    void boundaries(String cidr, String count, String hosts, String first, String last) throws Exception {
        var n = ok("/network?cidr=" + cidr);
        assertTrue(n.get("addresses").isIntegralNumber() && n.get("hosts").isIntegralNumber());
        assertEquals(count, n.get("addresses").asText());
        assertEquals(hosts, n.get("hosts").asText());
        assertEquals(first, n.get("first_host").asText());
        assertEquals(last, n.get("last_host").asText());
        if (cidr.contains(":")) assertTrue(n.get("broadcast").isNull());
    }

    // APP-04, APP-05, APP-07
    @ParameterizedTest
    @ValueSource(strings = {"/network", "/network?cidr=10.0.0.1/33", "/network?cidr=::/129",
        "/network?cidr=bad/24", "/network?cidr=10.0.0.1", "/network?cidr=10.0.0.1/255.255.255.0",
        "/subnets?cidr=10.0.0.0/8&prefix=19", "/subnets?cidr=10.0.0.0/24&prefix=23",
        "/subnets?cidr=10.0.0.0/24&prefix=24", "/subnets?cidr=10.0.0.0/24&prefix=33",
        "/subnets?cidr=::/0&prefix=128", "/subnets?cidr=::/0&prefix=x", "/subnets?cidr=::/0",
        "/contains?cidr=::/64&ip=10.0.0.1", "/contains?cidr=::/64&ip=bad",
        "/overlap?a=::/64&b=10.0.0.0/8", "/validate", "/summarize", "/summarize?cidr=",
        "/summarize?cidr=::/64&cidr=10.0.0.0/8"})
    void invalidRequests(String path) throws Exception { invalid(path); }

    // API-03
    @Test void subnets() throws Exception {
        assertEquals(json.valueToTree(List.of("10.0.0.0/26","10.0.0.64/26","10.0.0.128/26","10.0.0.192/26")),
                ok("/subnets?cidr=10.0.0.0/24&prefix=26").get("subnets"));
        assertEquals(json.valueToTree(List.of("2001:db8::/127","2001:db8::2/127")),
                ok("/subnets?cidr=2001:db8::/126&prefix=127").get("subnets"));
        assertEquals(1024, ok("/subnets?cidr=10.0.0.0/8&prefix=18").get("subnets").size());
    }

    // API-04, API-05
    @ParameterizedTest
    @CsvSource({"10.0.0.0/8,10.1.1.1,true","10.0.0.0/24,10.0.1.1,false",
        "192.168.1.0/24,192.168.1.255,true","::/127,::1,true","::/127,::2,false"})
    void contains(String cidr, String ip, boolean expected) throws Exception {
        assertEquals(json.valueToTree(Map.of("contains",expected)), ok("/contains?cidr="+cidr+"&ip="+ip));
    }

    @ParameterizedTest
    @CsvSource({"10.0.0.0/8,10.1.0.0/16,true", "10.0.0.0/24,10.0.1.0/24,false",
        "10.0.0.0/24,10.0.0.0/24,true", "2001:db8::/32,2001:db8:1::/48,true"})
    void overlap(String a, String b, boolean expected) throws Exception {
        var result = ok("/overlap?a="+a+"&b="+b);
        assertEquals(json.valueToTree(Map.of("overlap",expected)), result);
        assertEquals(result, ok("/overlap?a="+b+"&b="+a));
    }

    // API-06
    @ParameterizedTest
    @CsvSource({"192.168.1.15,4,true,false,false,false","8.8.8.8,4,false,true,false,false",
        "::1,6,true,false,true,false","224.0.0.1,4,false,true,false,true",
        "100.64.0.1,4,false,false,false,false","::ffff:127.0.0.1,6,true,false,true,false",
        "2001:3::,6,false,true,false,false","192.0.0.9,4,false,true,false,false"})
    void validation(String ip,int version,boolean local,boolean global,boolean loop,boolean multicast) throws Exception {
        assertEquals(json.valueToTree(Map.of("valid",true,"version",version,"private",local,
                "global",global,"loopback",loop,"multicast",multicast)), ok("/validate?ip="+ip));
    }

    @ParameterizedTest
    @ValueSource(strings={"999.0.0.1","192.168.1.0/24","bad","", "01.2.3.4","::1::",":::","1:2:3:4:5:6:7:8::"})
    void invalidAddress(String ip) throws Exception {
        assertEquals(json.readTree("{\"valid\":false}"), ok("/validate?ip="+ip));
    }

    // API-07
    @Test void summarize() throws Exception {
        String base = "/summarize?cidr=10.0.0.0/25";
        var single = json.valueToTree(List.of("10.0.0.0/24"));
        assertEquals(single, ok(base+"&cidr=10.0.0.128/25").get("networks"));
        assertEquals(single, ok(base+"&cidr=10.0.0.0/24&cidr=10.0.0.0/24").get("networks"));
        assertEquals(json.valueToTree(List.of("10.0.0.0/24","10.0.2.0/24")),
                ok("/summarize?cidr=10.0.2.0/24&cidr=10.0.0.0/24").get("networks"));
        assertEquals(json.valueToTree(List.of("2001:db8::/126")),
                ok("/summarize?cidr=2001:db8::/127&cidr=2001:db8::2/127").get("networks"));
        String repeat = "&cidr=10.0.0.0/24";
        assertEquals(single, ok(base+repeat.repeat(127)).get("networks"));
        invalid(base+repeat.repeat(128));
    }

    // API-08
    private long counter(String route, int status) throws Exception {
        String body = get("/metrics", 200, "text/plain");
        assertFalse(body.contains("cidr=") || body.contains("not-a-route"));
        String labels = "ip_requests_total{route=\""+route+"\",status=\""+status+"\"} ";
        var match = Pattern.compile(Pattern.quote(labels) + "(\\d+)").matcher(body);
        return match.find() ? Long.parseLong(match.group(1)) : 0;
    }
    @Test void metrics() throws Exception {
        long success = counter("/health",200), error = counter("/network",422), missing = counter("unknown",404);
        ok("/health"); ok("/health");
        invalid("/network?cidr=bad");
        get("/not-a-route",404,"application/json");
        assertEquals(success+2, counter("/health",200));
        assertEquals(error+1, counter("/network",422));
        assertEquals(missing+1, counter("unknown",404));
    }

    // API-09
    @Test void documentation() throws Exception {
        assertTrue(get("/docs",200,"text/html").contains("/openapi.json"));
        var paths = ok("/openapi.json").get("paths");
        Map<String,List<String>> params = Map.of("health", List.of(), "network", List.of("cidr"),
                "subnets", List.of("cidr","prefix"), "contains", List.of("cidr","ip"),
                "overlap", List.of("a","b"), "validate", List.of("ip"), "summarize", List.of("cidr"));
        params.forEach((name,keys) -> {
            var fields = paths.get("/"+name).get("get").get("parameters");
            assertEquals(keys.size(), fields.size());
            for (int i=0; i<keys.size(); i++) {
                var field = fields.get(i);
                assertEquals(keys.get(i), field.get("name").asText());
                assertTrue(field.get("required").asBoolean());
                assertEquals("query", field.get("in").asText());
                String expected = name.equals("summarize") ? "array" : keys.get(i).equals("prefix") ? "integer" : "string";
                assertEquals(expected, field.get("schema").get("type").asText());
            }
        });
    }
}
