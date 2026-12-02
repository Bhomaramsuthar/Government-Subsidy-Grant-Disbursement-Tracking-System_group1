package com.sgdts.sgdts.verification;

/** Functional officer category stored with each task assignment. */
public enum OfficerType {
    FIELD_COORDINATOR, FIELD_VERIFICATION, BLOCK_PROGRAMME, DISTRICT_NODAL, STATE_REVIEW, FINANCE_SANCTION, GENERAL_VERIFICATION;

    public static OfficerType fromOfficerId(String officerId) {
        if (officerId == null) return null;
        String id = officerId.toUpperCase();
        if (id.contains("COORD")) return FIELD_COORDINATOR;
        if (id.contains("FIELD")) return FIELD_VERIFICATION;
        if (id.contains("BLOCK")) return BLOCK_PROGRAMME;
        if (id.contains("DISTRICT")) return DISTRICT_NODAL;
        if (id.contains("STATE")) return STATE_REVIEW;
        if (id.contains("FINANCE")) return FINANCE_SANCTION;
        return GENERAL_VERIFICATION;
    }
}
