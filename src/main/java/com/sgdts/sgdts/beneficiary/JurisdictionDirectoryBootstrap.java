package com.sgdts.sgdts.beneficiary;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class JurisdictionDirectoryBootstrap implements ApplicationRunner {
    private final JdbcTemplate jdbc;

    public JurisdictionDirectoryBootstrap(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) throws IOException {
        boolean postgres = Boolean.TRUE.equals(jdbc.execute((ConnectionCallback<Boolean>) connection ->
                "PostgreSQL".equals(connection.getMetaData().getDatabaseProductName())));
        if (!postgres || hasDirectoryEntries()) return;

        // Serialize initialization when multiple application instances start together.
        jdbc.execute("lock table analytics_jurisdictions in share row exclusive mode");
        if (hasDirectoryEntries()) return;

        List<Object[]> districts;
        var snapshot = new ClassPathResource("india-districts.tsv");
        try (var reader = new BufferedReader(new InputStreamReader(snapshot.getInputStream(), StandardCharsets.UTF_8))) {
            districts = reader.lines().filter(line -> !line.isBlank() && !line.startsWith("#"))
                    .map(JurisdictionDirectoryBootstrap::districtRow).toList();
        }
        if (districts.isEmpty()) throw new IllegalStateException("The bundled district directory is empty");

        jdbc.batchUpdate("""
                insert into analytics_jurisdictions (id, state_code, district_code, state_name, district_name, active)
                values (?, ?, ?, ?, ?, true)
                """, districts);
    }

    private boolean hasDirectoryEntries() {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from analytics_jurisdictions)", Boolean.class));
    }

    private static Object[] districtRow(String line) {
        var columns = line.split("\t", -1);
        if (columns.length != 4) throw new IllegalArgumentException("Invalid row in the bundled district directory");
        return new Object[]{UUID.randomUUID(), columns[0], columns[1], columns[2], columns[3]};
    }
}
