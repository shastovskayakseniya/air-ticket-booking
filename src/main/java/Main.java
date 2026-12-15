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
        // 1. Загружаем конфигурацию (ЛР №7).
        //    Приоритет: -Dapp.config=... → переменная APP_CONFIG → ошибка.
        ApplicationConfig config = ApplicationConfig.load();
// Секрет: читаем из переменной окружения (безопаснее, чем -D в командной строке)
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
        System.out.println("Окружение:               " + config.getEnvironment());
        System.out.println("max.active.operations:   " + config.getMaxActiveOperations());
        System.out.println("availability.check.mode: " + config.getAvailabilityCheckMode());
        System.out.println("=========================================");

        // 2. Создаем реестр метрик
        PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);

        // 3. Передаем реестр и конфигурацию в сервис
        SeatRepository repository = new InMemorySeatRepository();
        BookingService bookingService = new BookingService(repository, registry, config);

        // 4. Запускаем HTTP-сервер на порту 8081
        HttpServer server = HttpServer.create(new InetSocketAddress(8081), 0);
        server.createContext("/metrics", exchange -> {
            String response = registry.scrape(); // Получаем метрики в формате Prometheus
            exchange.getResponseHeaders().set("Content-Type", "text/plain; version=0.0.4; charset=utf-8");
            exchange.sendResponseHeaders(200, response.getBytes().length);
            OutputStream os = exchange.getResponseBody();
            os.write(response.getBytes());
            os.close();
        });
        server.setExecutor(null);
        server.start();
        System.out.println("Сервер метрик запущен на http://localhost:8081/metrics");

        // 5. Выполняем операции для генерации метрик.
        //    Лимит активных бронирований теперь берётся из конфигурации,
        //    поэтому все вызовы bookSeat оборачиваем в try/catch.

        Flight flight = new Flight("SU-1234", "Moscow", "London", 10);
        Passenger ivan = new Passenger(1, "Ivan");

        // Демонстрация лимита: в dev (5) пройдёт 5 бронирований, в test (2) — только 2.
        int[] seatsToBook = {5, 6, 7, 8, 9, 10, 4};
        for (int seat : seatsToBook) {
            try {
                bookingService.bookSeat(ivan, flight, seat);
                System.out.println("OK: место " + seat + " забронировано. " +
                        "Активных: " + repository.countBookedSeats(flight) +
                        "/" + config.getMaxActiveOperations());
            } catch (Exception e) {
                System.out.println("LIMIT/ERROR: место " + seat + " → " + e.getMessage());
            }
        }

        // Отмена: сначала корректная, потом попытки отменить несуществующее.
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

        // Второй рейс
        Flight newFlight = new Flight("SU-9999", "Minsk", "Paris", 20);
        Passenger maria = new Passenger(5, "Maria");
        Passenger pavel = new Passenger(6, "Pavel");
        try { bookingService.bookSeat(maria, newFlight, 1); }
        catch (Exception e) { System.out.println("ERROR: " + e.getMessage()); }
        try { bookingService.bookSeat(pavel, newFlight, 2); }
        catch (Exception e) { System.out.println("ERROR: " + e.getMessage()); }

        // Третий рейс — проверка бизнес-правила «место 13» и дублей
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

        if (System.getProperty("app.demo.exit") != null) {
            System.out.println("Demo mode: exiting immediately");
            server.stop(0);
            return;
        }

        System.out.println("Operations completed. Press Enter to exit...");
        System.in.read();
        server.stop(0);
        System.out.println("Операции выполнены. Нажмите Enter для выхода...");
        System.in.read(); // Держим сервер запущенным
        server.stop(0);
    }
}