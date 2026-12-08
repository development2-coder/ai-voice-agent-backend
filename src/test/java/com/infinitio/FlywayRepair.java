
package com.infinitio.aivoiceplatform;

import org.flywaydb.core.Flyway;

import java.io.FileInputStream;
import java.nio.file.Path;
import java.util.Properties;

public class FlywayRepair {

    public static void main(String[] args) throws Exception {

        // Load the existing .env file from the backend project root
        Properties env = new Properties();

        Path envPath = Path.of(".env");

        if (!envPath.toFile().exists()) {
            throw new IllegalStateException(
                    ".env not found. Set the working directory to the backend project root."
            );
        }

        try (FileInputStream input = new FileInputStream(envPath.toFile())) {
            env.load(input);
        }

        String host = env.getProperty("DB_HOST");
        String port = env.getProperty("DB_PORT");
        String database = env.getProperty("DB_NAME");
        String username = env.getProperty("DB_USERNAME");
        String password = env.getProperty("DB_PASSWORD");

        if (host == null || port == null || database == null
                || username == null || password == null) {
            throw new IllegalStateException(
                    "Missing database configuration in .env"
            );
        }

        if (!"localhost".equalsIgnoreCase(host)
                && !"127.0.0.1".equals(host)) {
            throw new IllegalStateException(
                    "Safety check failed: this runner is intended for local database only."
            );
        }

        if (!"3306".equals(port) || !"ai_voice_platform".equals(database)) {
            throw new IllegalStateException(
                    "Unexpected database. Check DB_PORT and DB_NAME in .env."
            );
        }

        String url = "jdbc:mysql://" + host + ":" + port + "/" + database
                + "?createDatabaseIfNotExist=true"
                + "&useSSL=false"
                + "&allowPublicKeyRetrieval=true"
                + "&serverTimezone=Asia/Kolkata";

        System.out.println("Database: " + database);
        System.out.println("Host: " + host + ":" + port);
        System.out.println("Starting Flyway repair...");

        Flyway flyway = Flyway.configure()
                .dataSource(url, username, password)
                .locations("filesystem:src/main/resources/db/migration")
                .load();

        flyway.repair();

        System.out.println("Flyway repair completed successfully.");
    }
}