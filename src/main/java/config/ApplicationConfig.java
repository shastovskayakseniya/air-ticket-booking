package config;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

public class ApplicationConfig {

    private static final int MAX_HOLD_MINUTES = 1440;

    private final String environment;
    private final int maxActiveOperations;
    private final String availabilityCheckMode;
    private final int maxPassengersPerBooking;
    private final int holdDurationMinutes;
    private final String adminSecret;

    private ApplicationConfig(String environment, int maxActiveOperations,
                              String availabilityCheckMode,
                              int maxPassengersPerBooking,
                              int holdDurationMinutes,
                              String adminSecret) {
        this.environment = environment;
        this.maxActiveOperations = maxActiveOperations;
        this.availabilityCheckMode = availabilityCheckMode;
        this.maxPassengersPerBooking = maxPassengersPerBooking;
        this.holdDurationMinutes = holdDurationMinutes;
        this.adminSecret = adminSecret;
    }

    public static ApplicationConfig load() {
        // Приоритет: -Dapp.config → APP_CONFIG → ошибка
        String path = System.getProperty("app.config");
        if (path == null || path.isBlank()) {
            path = System.getenv("APP_CONFIG");
        }
        if (path == null || path.isBlank()) {
            throw new IllegalStateException(
                    "Не задан путь к конфигурации. Используйте -Dapp.config=... или APP_CONFIG=...");
        }

        Properties props = new Properties();
        try (InputStream is = new FileInputStream(path)) {
            props.load(is);
        } catch (IOException e) {
            throw new IllegalStateException("Не удалось загрузить конфигурацию: " + path, e);
        }

        String env = required(props, "app.environment");
        int maxOps = parseInt(props, "max.active.operations");
        String mode = required(props, "availability.check.mode");
        int maxPassengers = parseInt(props, "max.passengers.per.booking");
        int holdMinutes = parseInt(props, "hold.duration.minutes");

        validate(env, maxOps, mode, maxPassengers, holdMinutes);

        // Секрет — из переменной окружения, не из файла в Git
        String secret = System.getenv("APP_SECRET");
        if (secret == null || secret.isBlank()) {
            secret = System.getenv("TEST_SECRET");
        }
        if (secret != null && secret.isBlank()) {
            secret = null;
        }

        return new ApplicationConfig(env, maxOps, mode, maxPassengers, holdMinutes, secret);
    }

    /** Совместимость со старыми тестами: 3-аргументная фабрика. */
    public static ApplicationConfig of(String environment,
                                       int maxActiveOperations,
                                       String availabilityCheckMode) {
        return of(environment, maxActiveOperations, availabilityCheckMode, 1, 60, null);
    }

    /** Полная фабрика для новых тестов / демо. */
    public static ApplicationConfig of(String environment,
                                       int maxActiveOperations,
                                       String availabilityCheckMode,
                                       int maxPassengersPerBooking,
                                       int holdDurationMinutes,
                                       String adminSecret) {
        validate(environment, maxActiveOperations, availabilityCheckMode,
                maxPassengersPerBooking, holdDurationMinutes);
        return new ApplicationConfig(environment, maxActiveOperations, availabilityCheckMode,
                maxPassengersPerBooking, holdDurationMinutes, adminSecret);
    }

    private static void validate(String environment, int maxActiveOperations,
                                 String availabilityCheckMode,
                                 int maxPassengersPerBooking,
                                 int holdDurationMinutes) {
        if (environment == null || environment.isBlank()) {
            throw new IllegalStateException("Отсутствует обязательный параметр: app.environment");
        }
        if (!environment.equals("dev") && !environment.equals("test")) {
            throw new IllegalStateException("Неподдерживаемое окружение: " + environment);
        }
        if (maxActiveOperations <= 0) {
            throw new IllegalStateException(
                    "max.active.operations должен быть > 0, получено: " + maxActiveOperations);
        }
        if (availabilityCheckMode == null || availabilityCheckMode.isBlank()) {
            throw new IllegalStateException("Отсутствует обязательный параметр: availability.check.mode");
        }
        if (maxPassengersPerBooking <= 0) {
            throw new IllegalStateException(
                    "max.passengers.per.booking должен быть > 0, получено: " + maxPassengersPerBooking);
        }
        if (holdDurationMinutes <= 0) {
            throw new IllegalStateException(
                    "hold.duration.minutes должен быть > 0, получено: " + holdDurationMinutes);
        }
        if (holdDurationMinutes > MAX_HOLD_MINUTES) {
            throw new IllegalStateException(
                    "hold.duration.minutes должен быть <= " + MAX_HOLD_MINUTES
                            + ", получено: " + holdDurationMinutes);
        }
    }

    private static String required(Properties props, String key) {
        String value = props.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Отсутствует обязательный параметр: " + key);
        }
        return value;
    }

    private static int parseInt(Properties props, String key) {
        String value = required(props, key);
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new IllegalStateException("Параметр " + key + " должен быть числом, получено: " + value, e);
        }
    }

    public String getEnvironment() { return environment; }
    public int getMaxActiveOperations() { return maxActiveOperations; }
    public String getAvailabilityCheckMode() { return availabilityCheckMode; }
    public int getMaxPassengersPerBooking() { return maxPassengersPerBooking; }
    public int getHoldDurationMinutes() { return holdDurationMinutes; }
    public String getAdminSecret() { return adminSecret; }
}