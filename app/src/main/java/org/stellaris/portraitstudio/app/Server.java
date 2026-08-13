package org.stellaris.portraitstudio.app;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.awt.Desktop;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

/**
 * Локальный веб-сервер, на котором работает интерфейс.
 * <p>
 * Слушает только петлевой адрес, а каждый запрос к API проверяет по одноразовому токену и заголовкам
 * Host и Origin: без этого любая открытая в браузере страница могла бы читать диск через наш сервер.
 */
public class Server {
    private static final String TOKEN_HEADER = "X-SPS-Token";

    private final Session session = new Session();
    private final Api api = new Api(session);
    private final String token = UUID.randomUUID().toString().replace("-", "");
    private HttpServer server;

    /** @return адрес, который нужно открыть в браузере */
    public String start(int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 0);
        server.createContext("/", this::serveStatic);
        server.createContext("/api/", this::serveApi);
        server.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(4));
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/?token=" + token;
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    public void openBrowser(String url) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI.create(url));
                return;
            }
        } catch (Exception ignored) {
            // ниже попробуем системную команду
        }
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String[] command = os.contains("mac")
                ? new String[]{"open", url}
                : os.contains("win") ? new String[]{"rundll32", "url.dll,FileProtocolHandler", url}
                : new String[]{"xdg-open", url};
        try {
            new ProcessBuilder(command).start();
        } catch (IOException ignored) {
            // не открылось — пользователь скопирует адрес из консоли
        }
    }

    private void serveApi(HttpExchange exchange) throws IOException {
        try {
            if (!authorized(exchange)) {
                send(exchange, 403, "application/json",
                        Json.object().field("error", "forbidden").end().getBytes(StandardCharsets.UTF_8));
                return;
            }
            String path = exchange.getRequestURI().getPath().substring("/api/".length());
            Api.Response response = api.handle(path, Json.query(exchange.getRequestURI().getRawQuery()));
            send(exchange, response.status, response.contentType, response.body);
        } catch (Throwable e) {
            // не Exception: любой Error, вылетевший наружу, уносит поток пула, и после четырёх
            // таких запросов сервер перестаёт отвечать вообще, ничего об этом не сказав
            String message = e.getMessage() == null ? e.toString() : e.getMessage();
            send(exchange, 500, "application/json",
                    Json.object().field("error", message).end().getBytes(StandardCharsets.UTF_8));
        }
    }

    /**
     * Токен обязателен, Host должен быть петлевым, Origin — либо отсутствовать, либо совпадать
     * с нашим адресом. Так посторонняя страница не сможет обратиться к API, даже зная порт.
     */
    private boolean authorized(HttpExchange exchange) {
        String provided = exchange.getRequestHeaders().getFirst(TOKEN_HEADER);
        if (provided == null) {
            provided = Json.query(exchange.getRequestURI().getRawQuery()).get("token");
        }
        if (!token.equals(provided)) {
            return false;
        }
        String host = exchange.getRequestHeaders().getFirst("Host");
        if (host == null || !(host.startsWith("127.0.0.1") || host.startsWith("localhost"))) {
            return false;
        }
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        return origin == null || origin.contains("127.0.0.1") || origin.contains("localhost");
    }

    /** Статика интерфейса лежит ресурсами в jar. */
    private void serveStatic(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        if (path.equals("/") || path.isEmpty()) {
            path = "/index.html";
        }
        if (path.contains("..")) {
            send(exchange, 400, "text/plain", "bad path".getBytes(StandardCharsets.UTF_8));
            return;
        }
        try (InputStream stream = Server.class.getResourceAsStream("/web" + path)) {
            if (stream == null) {
                send(exchange, 404, "text/plain", "not found".getBytes(StandardCharsets.UTF_8));
                return;
            }
            send(exchange, 200, contentType(path), stream.readAllBytes());
        }
    }

    private static String contentType(String path) {
        if (path.endsWith(".html")) {
            return "text/html; charset=utf-8";
        }
        if (path.endsWith(".js")) {
            return "application/javascript; charset=utf-8";
        }
        if (path.endsWith(".css")) {
            return "text/css; charset=utf-8";
        }
        if (path.endsWith(".json")) {
            return "application/json; charset=utf-8";
        }
        if (path.endsWith(".svg")) {
            return "image/svg+xml";
        }
        return "application/octet-stream";
    }

    private static void send(HttpExchange exchange, int status, String contentType, byte[] body)
            throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    /** Нужен для того, чтобы Main мог напечатать адрес до открытия браузера. */
    public interface Route extends HttpHandler {
    }
}
