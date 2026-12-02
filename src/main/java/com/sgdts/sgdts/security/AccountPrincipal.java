package com.sgdts.sgdts.security;

import java.security.Principal;
import java.util.UUID;

public record AccountPrincipal(UUID id, String email, SgdtsRole role, String officerId, UUID beneficiaryId) implements Principal {
    @Override public String getName() { return email; }
}
