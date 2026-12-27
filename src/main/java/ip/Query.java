package ip;

import java.net.URLDecoder;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

final class Query {
    private final Map<String, List<String>> params = new HashMap<>();

    Query(String raw) {
        if (raw == null) return;
        for (String field : raw.split("&")) {
            String[] pair = field.split("=", 2);
            String key = URLDecoder.decode(pair[0], UTF_8);
            String value = pair.length == 1 ? "" : URLDecoder.decode(pair[1], UTF_8);
            params.computeIfAbsent(key, k -> new ArrayList<>()).add(value);
        }
    }

    List<String> all(String name) { return params.getOrDefault(name, List.of()); }
    String one(String name) {
        if (all(name).isEmpty()) throw new IllegalArgumentException("Required parameter: " + name);
        return all(name).getLast();
    }
    Network network(String name) { return Network.parse(one(name)); }
}
