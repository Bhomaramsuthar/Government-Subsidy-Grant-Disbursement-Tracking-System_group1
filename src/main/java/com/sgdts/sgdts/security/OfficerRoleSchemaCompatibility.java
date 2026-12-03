package com.sgdts.sgdts.security;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Hibernate update leaves older PostgreSQL enum check constraints in place. */
@Component
@ConditionalOnProperty(name = "spring.jpa.hibernate.ddl-auto", havingValue = "update")
public class OfficerRoleSchemaCompatibility implements ApplicationRunner {
    private final JdbcTemplate jdbc;

    public OfficerRoleSchemaCompatibility(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!Boolean.TRUE.equals(jdbc.execute((ConnectionCallback<Boolean>) connection ->
                "PostgreSQL".equals(connection.getMetaData().getDatabaseProductName())))) return;
        includeCoordinator("user_accounts", "role", "FIELD_VERIFICATION_OFFICER", "FIELD_OFFICER");
        includeCoordinator("verification_tasks", "assigned_officer_type", "FIELD_VERIFICATION", "FIELD_COORDINATOR");
        includeCoordinator("officer_profiles", "officer_type", "FIELD_VERIFICATION", "FIELD_COORDINATOR");
    }

    private void includeCoordinator(String table, String column, String existing, String addition) {
        String name = table + "_" + column + "_check";
        var checks = jdbc.queryForList("""
                select pg_get_expr(c.conbin,c.conrelid) from pg_constraint c
                join pg_attribute a on a.attrelid=c.conrelid and c.conkey=array[a.attnum]
                where c.conrelid=to_regclass(?) and c.conname=? and c.contype='c' and a.attname=?
                """, String.class, table, name, column);
        for (String expression : checks) {
            if (expression.contains("'" + existing + "'") && !expression.contains("'" + addition + "'")) {
                jdbc.execute("alter table " + table + " drop constraint " + name + ", add constraint " + name
                        + " check ((" + expression + ") or " + column + " = '" + addition + "')");
            }
        }
    }
}
