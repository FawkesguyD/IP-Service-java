package ip;

import java.math.BigInteger;
import java.util.*;

import static java.math.BigInteger.ONE;

record Network(BigInteger base, int bits, int prefix) {
    Network {
        if (prefix < 0 || prefix > bits) throw new IllegalArgumentException("Invalid prefix");
        int shift = bits - prefix;
        base = base.shiftRight(shift).shiftLeft(shift);
    }

    static int prefix(String value) {
        if (!value.matches("[0-9]{1,3}")) throw new IllegalArgumentException("Invalid prefix");
        return Integer.parseInt(value);
    }

    static Network parse(String cidr) {
        int slash = cidr.indexOf('/');
        if (slash < 1) throw new IllegalArgumentException("Expected CIDR");
        Address ip = Address.parse(cidr.substring(0, slash));
        return new Network(ip.value(), ip.bits(), prefix(cidr.substring(slash + 1)));
    }

    String format(BigInteger number) { return new Address(number, bits).toString(); }
    @Override public String toString() { return format(base) + "/" + prefix; }
    BigInteger size() { return ONE.shiftLeft(bits - prefix); }
    BigInteger end() { return base.add(size()).subtract(ONE); }

    void checkVersion(int otherBits) {
        if (bits != otherBits) throw new IllegalArgumentException("IP versions must match");
    }

    boolean contains(Address ip) {
        checkVersion(ip.bits());
        return base.compareTo(ip.value()) <= 0 && end().compareTo(ip.value()) >= 0;
    }

    boolean overlaps(Network other) {
        checkVersion(other.bits);
        return base.compareTo(other.end()) <= 0 && other.base.compareTo(end()) <= 0;
    }

    Map<String, Object> info() {
        boolean v4 = bits == 32;
        boolean small = bits - prefix <= 1;
        var first = small ? base : base.add(ONE);
        var last = small || !v4 ? end() : end().subtract(ONE);
        var out = new LinkedHashMap<String, Object>();
        out.put("cidr", toString());
        out.put("version", v4 ? 4 : 6);
        out.put("network", format(base));
        out.put("netmask", format(ONE.shiftLeft(bits).subtract(size())));
        out.put("broadcast", v4 ? format(end()) : null);
        out.put("first_host", format(first));
        out.put("last_host", format(last));
        out.put("addresses", size());
        out.put("hosts", last.subtract(first).add(ONE));
        return out;
    }

    List<String> subnets(int target) {
        int delta = target - prefix;
        if (delta <= 0 || target > bits || delta > 10)
            throw new IllegalArgumentException("Invalid subnet prefix or more than 1024 subnets");
        var result = new ArrayList<String>();
        var step = ONE.shiftLeft(bits - target);
        for (BigInteger ip = base; ip.compareTo(end()) <= 0; ip = ip.add(step))
            result.add(format(ip) + "/" + target);
        return result;
    }

    static List<String> summarize(List<String> input) {
        if (input.isEmpty() || input.size() > 128)
            throw new IllegalArgumentException("Expected 1 to 128 networks");
        var sorted = input.stream().map(Network::parse)
                .sorted(Comparator.comparing(Network::base).thenComparingInt(Network::prefix))
                .toList();
        var result = new ArrayDeque<Network>();
        for (var net : sorted) {
            sorted.getFirst().checkVersion(net.bits);
            if (!result.isEmpty() && result.getLast().end().compareTo(net.end()) >= 0) continue;
            // Only aligned siblings have the same parent. A merge can cascade.
            while (!result.isEmpty() && net.prefix > 0 && result.getLast().prefix == net.prefix) {
                var parent = new Network(net.base, net.bits, net.prefix - 1);
                if (!parent.base.equals(result.getLast().base)) break;
                result.removeLast();
                net = parent;
            }
            result.addLast(net);
        }
        return result.stream().map(Network::toString).toList();
    }
}
