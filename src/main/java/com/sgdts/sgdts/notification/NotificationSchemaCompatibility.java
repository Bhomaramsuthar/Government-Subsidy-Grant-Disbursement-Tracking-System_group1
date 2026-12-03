package com.sgdts.sgdts.notification;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Applies V17 notification nullability to existing development databases managed by Hibernate update. */
@Component
@ConditionalOnProperty(name = "spring.jpa.hibernate.ddl-auto", havingValue = "update")
public class NotificationSchemaCompatibility implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    private final boolean flyway;

    public NotificationSchemaCompatibility(JdbcTemplate jdbc, @Value("${spring.flyway.enabled:true}") boolean flyway) {
        this.jdbc = jdbc;
        this.flyway = flyway;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (flyway || !Boolean.TRUE.equals(jdbc.execute((ConnectionCallback<Boolean>) connection ->
                "PostgreSQL".equals(connection.getMetaData().getDatabaseProductName())))) return;
        boolean outdated = Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from pg_attribute
                    where attrelid = 'beneficiary_notifications'::regclass and attnotnull
                    and attname in ('beneficiary_id','application_id','recipient_phone'))
                """, Boolean.class));
        if (outdated) {
            jdbc.execute("""
                    alter table beneficiary_notifications
                    alter column beneficiary_id drop not null,
                    alter column application_id drop not null,
                    alter column recipient_phone drop not null
                    """);
            org.slf4j.LoggerFactory.getLogger(getClass()).info("Updated notification schema for account recipients");
        }
    }
}
