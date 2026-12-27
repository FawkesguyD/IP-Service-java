package ip;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

// Special ranges and exceptions follow the Python 3.13 ipaddress contract.
final class Classification {
    private static List<Network> ranges(String values) {
        return Arrays.stream(values.split(" ")).map(Network::parse).toList();
    }

    private static final List<Network> PRIVATE4 = ranges("0.0.0.0/8 10.0.0.0/8 127.0.0.0/8 "
            + "169.254.0.0/16 172.16.0.0/12 192.0.0.0/24 192.0.2.0/24 192.168.0.0/16 "
            + "198.18.0.0/15 198.51.100.0/24 203.0.113.0/24 240.0.0.0/4");
    private static final List<Network> EXCEPT4 = ranges("192.0.0.9/32 192.0.0.10/32");
    private static final List<Network> PRIVATE6 = ranges("::/127 64:ff9b:1::/48 100::/64 "
            + "2001::/23 2001:db8::/32 2002::/16 3fff::/20 fc00::/7 fe80::/10");
    private static final List<Network> EXCEPT6 = ranges("2001:1::1/128 2001:1::2/128 "
            + "2001:3::/32 2001:4:112::/48 2001:20::/28 2001:30::/28");
    private static final Network SHARED = Network.parse("100.64.0.0/10");
    private static final Network MAPPED = Network.parse("::ffff:0:0/96");

    static Map<String, Object> validate(String text) {
        Address original;
        try {
            original = Address.parse(text);
        } catch (IllegalArgumentException ex) {
            return Map.of("valid", false);
        }
        Address ip = original.version() == 6 && MAPPED.contains(original)
                ? new Address(original.value().mod(java.math.BigInteger.ONE.shiftLeft(32)), 32)
                : original;
        boolean v4 = ip.version() == 4;
        boolean local = (v4 ? PRIVATE4 : PRIVATE6).stream().anyMatch(net -> net.contains(ip))
                && (v4 ? EXCEPT4 : EXCEPT6).stream().noneMatch(net -> net.contains(ip));
        return Map.of("valid", true, "version", original.version(),
                "private", local, "global", !local && !(v4 && SHARED.contains(ip)),
                "loopback", Network.parse(v4 ? "127.0.0.0/8" : "::1/128").contains(ip),
                "multicast", Network.parse(v4 ? "224.0.0.0/4" : "ff00::/8").contains(ip));
    }
}
