package config;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

public class ApplicationConfig {

    private final String environment;
    private final int maxActiveOperations;
    private final String availabilityCheckMode;

    private ApplicationConfig(String environment, int maxActiveOperations,
                              String availabilityCheckMode) {
        this.environment = environment;
        this.maxActiveOperations = maxActiveOperations;
        this.availabilityCheckMode = availabilityCheckMode;
    }

    public static ApplicationConfig load() {
        // Приоритет: -Dapp.config → переменная APP_CONFIG → значение по умолчанию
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

        if (maxOps <= 0) {
            throw new IllegalStateException("max.active.operations должен быть > 0, получено: " + maxOps);
        }
        if (!env.equals("dev") && !env.equals("test")) {
            throw new IllegalStateException("Неподдерживаемое окружение: " + env);
        }

        return new ApplicationConfig(env, maxOps, mode);
    }

    private static String required(Properties props, String key) {
        String value = props.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Отсутствует обязательный параметр: " + key);
        }
        return value;
    }
    public static ApplicationConfig of(String environment,
                                       int maxActiveOperations,
                                       String availabilityCheckMode) {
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
        return new ApplicationConfig(environment, maxActiveOperations, availabilityCheckMode);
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
}
