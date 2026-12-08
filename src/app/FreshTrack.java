package app;

import service.Inventory;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.file.Path;

/** Entry point: start the local Java server. */
public final class FreshTrack {
    private FreshTrack() {}

    // An optional port and inventory file make it possible to run a separate test instance.
    // The server binds to the loopback address so the app is accessible on this computer.
    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 8080;
        Path path = Path.of(args.length > 1 ? args[1] : "data/inventory.json");
        RequestHandler handler = new RequestHandler(new Inventory(path));
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/", handler);
        server.start();
        System.out.println(
                "FreshTrack: http://localhost:"
                        + server.getAddress().getPort()
                        + "  (Ctrl+C to stop)");
        System.out.println("Inventory file: " + path.toAbsolutePath());
    }
}
