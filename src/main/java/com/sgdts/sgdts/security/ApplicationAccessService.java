package com.sgdts.sgdts.security;

import com.sgdts.sgdts.application.ApplicationRepository;
import com.sgdts.sgdts.common.NotFoundException;
import com.sgdts.sgdts.verification.VerificationTaskRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import com.sgdts.sgdts.application.ApplicationStatus;
import com.sgdts.sgdts.application.GrantApplication;

/** Central ownership and assigned-case scope checks shared by application/workflow/document APIs. */
@Service @RequiredArgsConstructor
public class ApplicationAccessService {
    private final ApplicationRepository applications;
    private final VerificationTaskRepository tasks;

    public void requireRead(UUID applicationId, AccountPrincipal actor) {
        var app=applications.findById(applicationId).orElseThrow(()->new NotFoundException("Application",applicationId));
        if(actor==null) throw new AccessDeniedException("Authentication is required");
        if (actor.role()==SgdtsRole.FINANCE_OFFICER) {
            if (actor.officerId()!=null && tasks.financeApplicationIds(actor.officerId(),app.getBeneficiaryId()).contains(applicationId)) return;
            throw new AccessDeniedException("Finance access requires an assigned sanctioned application");
        }
        switch(actor.role()) {
            case ADMINISTRATOR, AUDITOR -> { return; }
            case BENEFICIARY -> {
                if(actor.beneficiaryId()!=null && actor.beneficiaryId().equals(app.getBeneficiaryId())) return;
            }
            case FIELD_OFFICER, FIELD_VERIFICATION_OFFICER, DISTRICT_OFFICER, SANCTIONING_OFFICER, FINANCE_OFFICER -> {
                if(actor.officerId()!=null && (tasks.existsByApplicationIdAndAssignedOfficerIdIgnoreCase(applicationId,actor.officerId())
                        || actor.role()==SgdtsRole.FIELD_OFFICER&&tasks.existsCoordinatedFieldCase(applicationId,actor.officerId()))) return;
            }
        }
        throw new AccessDeniedException("This account is not authorized for the application");
    }

    public void requireBeneficiary(UUID applicationId, AccountPrincipal actor) {
        if (actor == null || actor.role() != SgdtsRole.BENEFICIARY || actor.beneficiaryId() == null) {
            throw new AccessDeniedException("Only the owning beneficiary may change this application");
        }
        UUID owner = applications.beneficiaryIdForApplication(applicationId)
                .orElseThrow(() -> new NotFoundException("Application", applicationId));
        if (!actor.beneficiaryId().equals(owner)) {
            throw new AccessDeniedException("Only the owning beneficiary may change this application");
        }
    }

    public Page<GrantApplication> listScoped(AccountPrincipal actor, UUID beneficiaryId, UUID schemeId,
                                              ApplicationStatus status, Pageable pageable) {
        if(actor==null) throw new AccessDeniedException("Authentication is required");
        return switch(actor.role()) {
            case ADMINISTRATOR, AUDITOR -> {
                if(beneficiaryId!=null) yield applications.findByBeneficiaryId(beneficiaryId,pageable);
                if(schemeId!=null) yield applications.findBySchemeId(schemeId,pageable);
                if(status!=null) yield applications.findByStatus(status,pageable);
                yield applications.findAll(pageable);
            }
            case BENEFICIARY -> {
                if(actor.beneficiaryId()==null) throw new AccessDeniedException("Beneficiary identity is missing from this account");
                yield applications.findForBeneficiary(actor.beneficiaryId(),schemeId,status,pageable);
            }
            case FIELD_OFFICER, FIELD_VERIFICATION_OFFICER, DISTRICT_OFFICER, SANCTIONING_OFFICER, FINANCE_OFFICER -> {
                if(actor.officerId()==null) throw new AccessDeniedException("Officer identity is missing from this account");
                var ids=new java.util.ArrayList<>(actor.role()==SgdtsRole.FINANCE_OFFICER ? tasks.financeApplicationIds(actor.officerId(),beneficiaryId) : tasks.findDistinctApplicationIdsByAssignedOfficerId(actor.officerId()));
                if(actor.role()==SgdtsRole.FIELD_OFFICER) { var coordinated=tasks.findDistinctCoordinatedApplicationIds(actor.officerId()); for(var id:coordinated) if(!ids.contains(id)) ids.add(id); }
                if(ids.isEmpty()) yield Page.empty(pageable);
                yield applications.findScoped(ids,schemeId,status,pageable);
            }
        };
    }

    public java.util.List<UUID> assignedApplicationIds(AccountPrincipal actor) {
        if (actor == null || actor.officerId() == null) {
            throw new AccessDeniedException("Officer identity is required");
        }
        return switch (actor.role()) {
            case FINANCE_OFFICER -> tasks.financeApplicationIds(actor.officerId(), null);
            case FIELD_OFFICER -> java.util.stream.Stream.concat(
                    tasks.findDistinctApplicationIdsByAssignedOfficerId(actor.officerId()).stream(),
                    tasks.findDistinctCoordinatedApplicationIds(actor.officerId()).stream()).distinct().toList();
            case FIELD_VERIFICATION_OFFICER, DISTRICT_OFFICER, SANCTIONING_OFFICER ->
                    tasks.findDistinctApplicationIdsByAssignedOfficerId(actor.officerId());
            default -> throw new AccessDeniedException("An operational officer is required");
        };
    }

    public void requireBeneficiaryRead(UUID beneficiaryId, AccountPrincipal actor) {
        if(actor==null) throw new AccessDeniedException("Authentication is required");
        if(actor.role()==SgdtsRole.ADMINISTRATOR || actor.role()==SgdtsRole.AUDITOR) return;
        if(actor.role()==SgdtsRole.BENEFICIARY && beneficiaryId.equals(actor.beneficiaryId())) return;
        if (actor.role()==SgdtsRole.FINANCE_OFFICER) {
            if(actor.officerId()!=null && !tasks.financeApplicationIds(actor.officerId(),beneficiaryId).isEmpty()) return;
            throw new AccessDeniedException("This beneficiary has no sanctioned case assigned to this finance officer");
        }
        if(isOfficer(actor.role()) && actor.officerId()!=null && (tasks.existsAssignedBeneficiary(actor.officerId(),beneficiaryId)
                || actor.role()==SgdtsRole.FIELD_OFFICER&&tasks.existsCoordinatedBeneficiary(actor.officerId(),beneficiaryId))) return;
        throw new AccessDeniedException("This account is not authorized for the beneficiary");
    }

    public void requireAdmin(AccountPrincipal actor) {
        if(actor==null || actor.role()!=SgdtsRole.ADMINISTRATOR) throw new AccessDeniedException("Administrator role is required");
    }

    public void requireBeneficiaryOwner(UUID beneficiaryId, AccountPrincipal actor) {
        if(actor==null || !(actor.role()==SgdtsRole.ADMINISTRATOR
                || actor.role()==SgdtsRole.BENEFICIARY && beneficiaryId.equals(actor.beneficiaryId()))) {
            throw new AccessDeniedException("Only the beneficiary or an administrator may update this profile");
        }
    }

    private boolean isOfficer(SgdtsRole role) {
        return switch(role) {
            case FIELD_OFFICER,FIELD_VERIFICATION_OFFICER,DISTRICT_OFFICER,SANCTIONING_OFFICER,FINANCE_OFFICER -> true;
            default -> false;
        };
    }
}
