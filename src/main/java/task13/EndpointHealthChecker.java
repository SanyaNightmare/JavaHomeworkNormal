package task13;

import com.sun.net.httpserver.HttpServer;

import java.io.BufferedWriter;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.List;

public class EndpointHealthChecker {
    public static void checkAll(List<String> urls, Path logFile) throws IOException, InterruptedException {
        Path parent = logFile.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        Duration timeout = Duration.ofSeconds(3);
        try (HttpClient client = HttpClient.newBuilder().connectTimeout(timeout).build();
             BufferedWriter writer = Files.newBufferedWriter(logFile, StandardCharsets.UTF_8,
                     StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
            for (String url : urls) {
                String status;
                try {
                    HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                            .timeout(timeout)
                            .GET()
                            .build();
                    HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
                    int code = response.statusCode();
                    String state = code >= 200 && code <= 299 ? "UP" : "DOWN";
                    status = state + " (" + code + ")";
                } catch (HttpTimeoutException e) {
                    status = "TIMEOUT";
                } catch (IOException | IllegalArgumentException e) {
                    status = "ERROR";
                }

                writer.write(url + " -> " + status);
                writer.newLine();
            }
        }
    }

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("logs-");
        Path log = dir.resolve("health.log");
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/ok", exchange -> {
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.createContext("/fail", exchange -> {
            exchange.sendResponseHeaders(503, -1);
            exchange.close();
        });
        server.createContext("/slow", exchange -> {
            try {
                Thread.sleep(4000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        server.start();

        try {
            int closedPort;
            try (ServerSocket temp = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
                closedPort = temp.getLocalPort();
            }
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            List<String> urls = List.of(
                    base + "/ok",
                    base + "/fail",
                    base + "/slow",
                    "http://127.0.0.1:" + closedPort + "/down"
            );
            checkAll(urls, log);
            System.out.print(Files.readString(log, StandardCharsets.UTF_8));
        } finally {
            server.stop(0);
            Files.deleteIfExists(log);
            Files.deleteIfExists(dir);
        }
    }
}
