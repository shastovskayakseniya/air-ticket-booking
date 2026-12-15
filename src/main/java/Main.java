import config.ApplicationConfig;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import com.sun.net.httpserver.HttpServer;
import model.Flight;
import model.Passenger;
import repository.InMemorySeatRepository;
import repository.SeatRepository;
import service.BookingService;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;

public class Main {

    public static void main(String[] args) throws IOException {
        // 1. Load configuration (LR7).
        //    Priority: -Dapp.config=... -> APP_CONFIG env -> error.
        ApplicationConfig config = ApplicationConfig.load();

        // Secret: read from environment variable (safer than -D on the command line)
        String secret = System.getenv("TEST_SECRET");
        if (secret == null || secret.isBlank()) {
            secret = System.getProperty("app.secret");
        }
        if (secret == null || secret.isBlank()) {
            System.out.println("Secret not provided (ok for local run)");
        } else {
            System.out.println("Secret received, length=" + secret.length());
        }

        System.out.println("=========================================");
        System.out.println("Environment:             " + config.getEnvironment());
        System.out.println("max.active.operations:   " + config.getMaxActiveOperations());
        System.out.println("availability.check.mode: " + config.getAvailabilityCheckMode());
        System.out.println("=========================================");

        // 2. Create metrics registry
        PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);

        // 3. Pass registry and configuration to the service
        SeatRepository repository = new InMemorySeatRepository();
        BookingService bookingService = new BookingService(repository, registry, config);

        // 4. Start HTTP server on port 8081
        HttpServer server = HttpServer.create(new InetSocketAddress(8081), 0);
        server.createContext("/metrics", exchange -> {
            String response = registry.scrape();
            exchange.getResponseHeaders().set("Content-Type", "text/plain; version=0.0.4; charset=utf-8");
            exchange.sendResponseHeaders(200, response.getBytes().length);
            OutputStream os = exchange.getResponseBody();
            os.write(response.getBytes());
            os.close();
        });
        server.setExecutor(null);
        server.start();
        System.out.println("Metrics server started at http://localhost:8081/metrics");

        // 5. Perform operations to generate metrics.
        //    The active bookings limit comes from configuration,
        //    so all bookSeat calls are wrapped in try/catch.

        Flight flight = new Flight("SU-1234", "Moscow", "London", 10);
        Passenger ivan = new Passenger(1, "Ivan");

        // Limit demonstration: dev (5) allows 5 bookings, test (2) only 2.
        int[] seatsToBook = {5, 6, 7, 8, 9, 10, 4};
        for (int seat : seatsToBook) {
            try {
                bookingService.bookSeat(ivan, flight, seat);
                System.out.println("OK: seat " + seat + " booked. Active: "
                        + repository.countBookedSeats(flight)
                        + "/" + config.getMaxActiveOperations());
            } catch (Exception e) {
                System.out.println("LIMIT/ERROR: seat " + seat + " -> " + e.getMessage());
            }
        }

        // Cancellation: first a valid one, then attempts to cancel non-existent
        try {
            bookingService.cancelBooking(flight, 6);
        } catch (Exception e) {
            System.out.println("ERROR: " + e.getMessage());
        }
        try {
            bookingService.cancelBooking(flight, 9);
        } catch (Exception e) {
            System.out.println("ERROR: " + e.getMessage());
        }

        // Second flight
        Flight newFlight = new Flight("SU-9999", "Minsk", "Paris", 20);
        Passenger maria = new Passenger(5, "Maria");
        Passenger pavel = new Passenger(6, "Pavel");
        try { bookingService.bookSeat(maria, newFlight, 1); }
        catch (Exception e) { System.out.println("ERROR: " + e.getMessage()); }
        try { bookingService.bookSeat(pavel, newFlight, 2); }
        catch (Exception e) { System.out.println("ERROR: " + e.getMessage()); }

        // Third flight — check the "seat 13" business rule and duplicates
        Flight demoFlight = new Flight("DEMO-777", "Minsk", "Warsaw", 10);
        Passenger demoUser  = new Passenger(99, "DemoUser");
        Passenger demoUser2 = new Passenger(100, "DemoUser2");
        try { bookingService.bookSeat(demoUser2, demoFlight, 2); }
        catch (Exception e) { System.out.println("ERROR: " + e.getMessage()); }
        try { bookingService.cancelBooking(demoFlight, 1); }
        catch (Exception e) { System.out.println("ERROR: " + e.getMessage()); }
        try { bookingService.cancelBooking(demoFlight, 9); }
        catch (Exception e) { System.out.println("ERROR: " + e.getMessage()); }
        try { bookingService.bookSeat(demoUser, demoFlight, 2); }
        catch (Exception e) { System.out.println("ERROR: " + e.getMessage()); }
        try { bookingService.bookSeat(demoUser, demoFlight, 13); }
        catch (Exception e) { System.out.println("ERROR: " + e.getMessage()); }

        // Jenkins / non-interactive mode
        if (System.getProperty("app.demo.exit") != null) {
            System.out.println("Demo mode: exiting immediately");
            server.stop(0);
            return;
        }

        System.out.println("Operations completed. Press Enter to exit...");
        System.in.read();
        server.stop(0);
    }
}