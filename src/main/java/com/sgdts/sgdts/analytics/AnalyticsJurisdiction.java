package com.sgdts.sgdts.analytics;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.util.UUID;

@Entity
@Table(name = "analytics_jurisdictions", uniqueConstraints = @UniqueConstraint(
        name = "uk_analytics_jurisdiction_labels", columnNames = {"state_name", "district_name"}))
class AnalyticsJurisdiction {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 3)
    private String stateCode;
    @Column(nullable = false, length = 8)
    private String districtCode;
    @Column(name = "state_name", nullable = false, length = 100)
    private String stateName;
    @Column(name = "district_name", nullable = false, length = 100)
    private String districtName;
    @org.hibernate.annotations.ColumnDefault("true")
    @Column(nullable = false)
    private boolean active = true;

    protected AnalyticsJurisdiction() {}
}
