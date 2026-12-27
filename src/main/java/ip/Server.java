package ip;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.*;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.LongAdder;

import static java.nio.charset.StandardCharsets.UTF_8;

public final class Server implements AutoCloseable {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> EXTRA = Set.of("/docs", "/openapi.json", "/metrics");
    private final Map<String, LongAdder> counters = new ConcurrentSkipListMap<>();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final HttpServer http;

    Server(InetSocketAddress bind) throws IOException {
        http = HttpServer.create(bind, 0);
        http.createContext("/", this::handle);
        http.setExecutor(executor);
        http.start();
    }

    int port() { return http.getAddress().getPort(); }

    public static void main(String[] args) throws IOException {
        var server = new Server(new InetSocketAddress(8000));
        Runtime.getRuntime().addShutdownHook(new Thread(server::close));
        System.out.println("IP Service listening on port " + server.port());
    }

    @Override public void close() {
        http.stop(0);
        executor.close();
    }

    private String metrics() {
        var result = new StringBuilder("# HELP ip_requests_total Completed HTTP requests\n"
                + "# TYPE ip_requests_total counter\n");
        counters.forEach((labels, count) -> result.append("ip_requests_total{")
                .append(labels).append("} ").append(count.sum()).append('\n'));
        return result.toString();
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        var route = Api.ROUTES.get(path);
        String label = route != null || EXTRA.contains(path) ? path : "unknown";
        int status = 200;
        String type = "application/json";
        Object body;
        try {
            if (label.equals("unknown")) {
                status = 404;
                body = Map.of("detail", "Not found");
            } else if (!exchange.getRequestMethod().equals("GET")) {
                status = 405;
                exchange.getResponseHeaders().set("Allow", "GET");
                body = Map.of("detail", "Method not allowed");
            } else if (path.equals("/metrics")) {
                type = "text/plain; version=0.0.4; charset=utf-8";
                body = metrics();
            } else if (path.equals("/docs")) {
                type = "text/html; charset=utf-8";
                body = Api.docs();
            } else if (path.equals("/openapi.json")) {
                body = Api.schema();
            } else {
                body = route.handle().apply(new Query(exchange.getRequestURI().getRawQuery()));
            }
        } catch (IllegalArgumentException ex) {
            status = 422;
            body = Map.of("detail", ex.getMessage());
        }
        try (exchange) {
            byte[] data = body instanceof String text ? text.getBytes(UTF_8) : JSON.writeValueAsBytes(body);
            exchange.getResponseHeaders().set("Content-Type", type);
            exchange.sendResponseHeaders(status, exchange.getRequestMethod().equals("HEAD") ? -1 : data.length);
            if (!exchange.getRequestMethod().equals("HEAD")) exchange.getResponseBody().write(data);
        } finally {
            String labels = "route=\"" + label + "\",status=\"" + status + "\"";
            counters.computeIfAbsent(labels, k -> new LongAdder()).increment();
        }
    }
}
