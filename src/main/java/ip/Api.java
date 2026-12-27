package ip;

import java.util.*;
import java.util.function.Function;

import static java.util.Map.of;

final class Api {
    record Route(String summary, List<String> params, Function<Query, Object> handle) {}

    static final Map<String, Route> ROUTES = new LinkedHashMap<>();
    static {
        ROUTES.put("/health", new Route("Проверка работоспособности", List.of(),
                q -> of("status", "ok")));
        ROUTES.put("/network", new Route("Параметры сети", List.of("cidr"),
                q -> q.network("cidr").info()));
        ROUTES.put("/subnets", new Route("Разбиение на подсети (до 1024)", List.of("cidr", "prefix"),
                q -> of("subnets", q.network("cidr").subnets(Network.prefix(q.one("prefix"))))));
        ROUTES.put("/contains", new Route("Принадлежность адреса сети", List.of("cidr", "ip"),
                q -> of("contains", q.network("cidr").contains(Address.parse(q.one("ip"))))));
        ROUTES.put("/overlap", new Route("Пересечение сетей", List.of("a", "b"),
                q -> of("overlap", q.network("a").overlaps(q.network("b")))));
        ROUTES.put("/validate", new Route("Проверка адреса", List.of("ip"),
                q -> Classification.validate(q.one("ip"))));
        ROUTES.put("/summarize", new Route("Агрегация сетей (до 128)", List.of("cidr"),
                q -> of("networks", Network.summarize(q.all("cidr")))));
    }

    static Map<String, Object> schema() {
        var paths = new LinkedHashMap<String, Object>();
        ROUTES.forEach((path, route) -> {
            var params = new ArrayList<Object>();
            for (String name : route.params()) {
                Object type = switch (name) {
                    case "prefix" -> of("type", "integer", "minimum", 1, "maximum", 128);
                    case "cidr" -> path.equals("/summarize")
                            ? of("type", "array", "items", of("type", "string"), "minItems", 1, "maxItems", 128)
                            : of("type", "string");
                    default -> of("type", "string");
                };
                params.add(of("name", name, "in", "query", "required", true,
                        "schema", type, "style", "form", "explode", true));
            }
            paths.put(path, of("get", of("summary", route.summary(), "parameters", params,
                    "responses", of("200", of("description", "Результат расчёта в JSON"),
                            "422", of("description", "Ошибка параметров запроса")))));
        });
        return of("openapi", "3.0.3", "info", of("title", "IP Service", "version", "1.0.0"), "paths", paths);
    }

    static String docs() {
        var html = new StringBuilder("""
                <!doctype html><html lang="ru"><meta charset="UTF-8"><title>IP Service</title>
                <style>body{font:17px system-ui;margin:4em auto;max-width:46em;padding:0 1em}
                section{border-top:1px solid #ccc;padding:1em 0}code{color:#155473}
                input,button{padding:.45em;margin:.4em}</style>
                <h1>IP Service</h1><p>Калькулятор IPv4 и IPv6. Все параметры обязательны.
                Для агрегации введите сети через пробел.</p>
                <p><a href="/openapi.json">OpenAPI</a> · <a href="/metrics">Метрики</a></p>
                """);
        ROUTES.forEach((path, route) -> {
            html.append("<section><code>GET ").append(path).append("</code> — ").append(route.summary())
                    .append("<form action=\"").append(path).append("\">");
            for (String key : route.params()) {
                String example = switch (key) {
                    case "prefix" -> "26";
                    case "ip" -> "10.0.0.1";
                    case "b" -> "10.0.0.128/25";
                    default -> path.equals("/summarize") ? "10.0.0.0/25 10.0.0.128/25" : "10.0.0.0/24";
                };
                html.append("<label>").append(key).append("<input required name=\"").append(key)
                        .append("\" value=\"").append(example).append("\"></label>");
            }
            html.append("<button>Выполнить</button></form></section>");
        });
        return html + """
                <script>
                document.querySelector('form[action="/summarize"]').onsubmit = function(e) {
                    e.preventDefault();
                    const query = new URLSearchParams();
                    this.elements.cidr.value.trim().split(/\\s+/).forEach(v => query.append('cidr',v));
                    location.href = '/summarize?' + query;
                };
                </script></html>
                """;
    }
}
