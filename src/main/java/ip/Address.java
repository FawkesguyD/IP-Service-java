package ip;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

record Address(BigInteger value, int bits) {
    int version() { return bits == 32 ? 4 : 6; }

    // Only numeric literals are parsed. InetAddress.getByName could trigger DNS
    // and would collapse IPv4-mapped IPv6 addresses into IPv4.
    static Address parse(String text) {
        if (text.isEmpty() || text.length() > 45) throw invalid();
        if (!text.contains(":")) return new Address(ipv4(text), 32);
        if (text.contains(".")) {
            int tail = text.lastIndexOf(':') + 1;
            var v4 = ipv4(text.substring(tail));
            text = text.substring(0, tail) + v4.shiftRight(16).toString(16)
                    + ":" + Integer.toHexString(v4.intValue() & 65535);
        }
        String[] parts = text.split("::", -1);
        if (parts.length > 2) throw invalid();
        var left = groups(parts[0]);
        var right = parts.length == 2 ? groups(parts[1]) : List.<String>of();
        int fill = 8 - left.size() - right.size();
        if (parts.length == 1 ? fill != 0 : fill < 1) throw invalid();
        BigInteger number = BigInteger.ZERO;
        for (String part : left) number = append(number, part);
        number = number.shiftLeft(16 * fill);
        for (String part : right) number = append(number, part);
        return new Address(number, 128);
    }

    private static BigInteger ipv4(String text) {
        String[] octets = text.split("\\.", -1);
        if (octets.length != 4) throw invalid();
        long result = 0;
        for (String octet : octets) {
            if (!octet.matches("0|[1-9][0-9]{0,2}")) throw invalid();
            int number = Integer.parseInt(octet);
            if (number > 255) throw invalid();
            result = (result << 8) | number;
        }
        return BigInteger.valueOf(result);
    }

    private static List<String> groups(String half) {
        return half.isEmpty() ? List.of() : Arrays.asList(half.split(":", -1));
    }

    private static BigInteger append(BigInteger value, String group) {
        if (!group.matches("[0-9a-fA-F]{1,4}")) throw invalid();
        return value.shiftLeft(16).add(BigInteger.valueOf(Integer.parseInt(group, 16)));
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Invalid IP address");
    }

    @Override public String toString() {
        if (bits == 32) {
            long n = value.longValue();
            return (n >> 24) + "." + (n >> 16 & 255) + "." + (n >> 8 & 255) + "." + (n & 255);
        }
        // Compress the first longest run of at least two zero groups.
        var groups = new ArrayList<String>(8);
        int start = -1, longest = 1, run = 0;
        for (int i = 0; i < 8; i++) {
            int group = value.shiftRight(16 * (7 - i)).intValue() & 65535;
            groups.add(Integer.toHexString(group));
            run = group == 0 ? run + 1 : 0;
            if (run > longest) {
                longest = run;
                start = i - run + 1;
            }
        }
        if (start < 0) return String.join(":", groups);
        return String.join(":", groups.subList(0, start)) + "::"
                + String.join(":", groups.subList(start + longest, 8));
    }
}
