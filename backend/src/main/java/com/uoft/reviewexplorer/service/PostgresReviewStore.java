package com.uoft.reviewexplorer.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.uoft.reviewexplorer.model.Professor;
import com.uoft.reviewexplorer.model.Review;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.function.ToLongFunction;

@Component
class PostgresReviewStore {
    private final Environment environment;
    private final ObjectMapper mapper;

    PostgresReviewStore(Environment environment, ObjectMapper mapper) {
        this.environment = environment;
        this.mapper = mapper;
    }

    boolean enabled() {
        return !environment.getProperty("DATABASE_URL", "").isBlank();
    }

    boolean seedRequested() {
        return environment.getProperty("REVIEW_DB_SEED", Boolean.class, false);
    }

    private Connection connect(String variable) throws SQLException {
        String value = environment.getRequiredProperty(variable).strip();
        if (value.length() >= 2 && ((value.startsWith("\"") && value.endsWith("\""))
                || (value.startsWith("'") && value.endsWith("'")))) {
            value = value.substring(1, value.length() - 1);
        }
        URI url;
        try {
            url = URI.create(value);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException(variable + " is not a valid PostgreSQL URL.");
        }
        if (url.getHost() == null || url.getUserInfo() == null || !url.getUserInfo().contains(":")) {
            throw new IllegalArgumentException(variable + " must include a host and database credentials.");
        }
        String[] credentials = url.getUserInfo().split(":", 2);
        Properties properties = new Properties();
        properties.setProperty("user", credentials[0]);
        properties.setProperty("password", credentials[1]);
        properties.setProperty("sslmode", "verify-full");
        properties.setProperty("sslfactory", "org.postgresql.ssl.DefaultJavaSSLFactory");
        properties.setProperty("connectTimeout", "15");
        String port = url.getPort() < 0 ? "" : ":" + url.getPort();
        return DriverManager.getConnection("jdbc:postgresql://" + url.getHost() + port + url.getRawPath(), properties);
    }

    void seed(Collection<Professor> professors, List<Review> reviews) throws SQLException, IOException {
        if (professors.isEmpty() || reviews.isEmpty()) {
            throw new IllegalStateException("The professor and review seed files must both contain data.");
        }
        try (Connection connection = connect("DATABASE_URL_UNPOOLED")) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                statement.execute("SELECT pg_advisory_xact_lock(729410526)");
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS professors (
                            id bigint PRIMARY KEY,
                            payload jsonb NOT NULL
                        )
                        """);
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS reviews (
                            id bigint PRIMARY KEY,
                            payload jsonb NOT NULL
                        )
                        """);
                try (var existing = statement.executeQuery(
                        "SELECT EXISTS (SELECT 1 FROM professors), EXISTS (SELECT 1 FROM reviews)")) {
                    existing.next();
                    if (existing.getBoolean(1) || existing.getBoolean(2)) {
                        throw new IllegalStateException("Seed requires empty professor and review tables.");
                    }
                }
            }
            insert(connection, "INSERT INTO professors (id, payload) VALUES (?, CAST(? AS jsonb))", professors, Professor::id);
            insert(connection, "INSERT INTO reviews (id, payload) VALUES (?, CAST(? AS jsonb))", reviews, Review::id);
            connection.commit();
        }
    }

    private <T> void insert(Connection connection, String sql, Collection<T> rows, ToLongFunction<T> id)
            throws SQLException, IOException {
        try (var statement = connection.prepareStatement(sql)) {
            for (T row : rows) {
                statement.setLong(1, id.applyAsLong(row));
                statement.setString(2, mapper.writeValueAsString(row));
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    void load(Map<Long, Professor> professors, List<Review> reviews) throws SQLException, IOException {
        try (Connection connection = connect("DATABASE_URL"); var statement = connection.createStatement()) {
            connection.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            connection.setAutoCommit(false);
            try (var rows = statement.executeQuery("SELECT payload FROM professors ORDER BY id")) {
                while (rows.next()) {
                    Professor professor = mapper.readValue(rows.getString(1), Professor.class);
                    professors.put(professor.id(), professor);
                }
            }
            try (var rows = statement.executeQuery("SELECT payload FROM reviews ORDER BY id")) {
                while (rows.next()) {
                    reviews.add(mapper.readValue(rows.getString(1), Review.class));
                }
            }
            connection.commit();
        }
        LoggerFactory.getLogger(PostgresReviewStore.class)
                .info("Loaded {} professors and {} reviews from PostgreSQL", professors.size(), reviews.size());
    }
}
