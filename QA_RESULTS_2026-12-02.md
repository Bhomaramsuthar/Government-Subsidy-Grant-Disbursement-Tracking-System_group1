# SGDTS test results · 2 December 2026

## Scope and environment

Maven tests used isolated H2 databases, simulated payments and temporary Chromium profiles. Live PostgreSQL checks navigated 17 read-only pages using an administrator session. Live application approvals and payments were outside the test run.

## Sample inputs and expected results

| Role or workflow | Input | Expected observation |
|---|---|---|
| Beneficiary | Maharashtra → Pune, 11 Browser Avenue | Registration signs the user in, profile retains the address and a saved draft can be resumed. |
| Grant application | ₹10,000, declared income 200000, limit 300000 | Persisted eligible application flows through review, compliance clearance and payment. |
| Administrator | Browser Officer, pending activation, configured jurisdiction | Officer is listed. The admin can register a child locality. A beneficiary opening the user directory sees access denied. |
| Field coordinator | Eligible officer in the same district, valid reason | Assignment succeeds. Missing reason and an out-of-scope district are rejected in the fixture. |
| Field verifier | Assigned task, checklist results and visit outcome | Report requires mandatory findings and a visit. A submitted report advances to district review. |
| District officer | Request additional supporting evidence and review the response | Beneficiary sees the instructions and the case can proceed after review. |
| Sanctioning officer | Source amount 36000.50, first attempt 36001 | Mismatched historical order is rejected. The matching order can be recorded. |
| Finance officer | Independent financial validation and ₹25,000 simulated payment job | Validation persists. A successful payment produces a transaction reference and utilization record. |
| Payment reconciliation | ₹100,000 plan across four tranches | Incomplete totals and premature payment are rejected. Successful release and retry paths are exercised. |
| Auditor | Sign in and visit the administrator user directory | Auditor lands on reports and sees access denied for user administration. |

## Compliance publication and role navigation

The Chrome suite also published the rule key `PUMP_RECEIPT` with title `Water pump receipt DEMO-101`, checked the acknowledgement, reloaded the page and found the saved key. Officer and auditor page checks monitored API response status while navigating with their own authenticated sessions.

## Failures found and resolved

| Observed failure | Resolution and verification |
|---|---|
| The registration browser test timed out at the former sign-in heading, then expected a redundant sign-in after registration. | Updated the test to use the current heading and require navigation directly to the beneficiary dashboard. |
| Switching from the beneficiary to the administrator timed out because the test cleared local storage while the authenticated session used session storage. | The test now clicks the application's Sign out button before administrator sign-in. |
| Historical-order Chrome test could not load Playwright from the default Node module path. | Ran the suite with the installed Playwright module supplied through `PLAYWRIGHT_MODULE` and Chrome through `CHROME_BINARY`. |
| The live navigation check expected a level-one or level-two heading on Settings. | Rechecked using the rendered level-three System configuration heading and completed the remaining routes. |

## Per-test results

| Suite | Test | Result |
|---|---|---|
| ApplicationControllerTest | testListApplications | PASS |
| ApplicationControllerTest | testCreateDraft | PASS |
| ApplicationControllerTest | testGetApplicationStatus | PASS |
| ApplicationControllerTest | testGetApplication | PASS |
| ApplicationControllerTest | testCancelApplication | PASS |
| ApplicationControllerTest | testSubmitApplication | PASS |
| ApplicationServiceTest | testSubmitBelowMinGrant | PASS |
| ApplicationServiceTest | testCreateDraftSuccess | PASS |
| ApplicationServiceTest | testSubmitDuplicateConflict | PASS |
| ApplicationServiceTest | testCancelApplication | PASS |
| ApplicationServiceTest | testSubmitAboveMaxGrant | PASS |
| ApplicationServiceTest | testSubmitApplicationSuccess | PASS |
| ApplicationServiceTest | testSubmitApplicationIdempotent | PASS |
| ApplicationServiceTest | testUpdateDraftSuccess | PASS |
| ApplicationServiceTest | testCreateDraftMissingBeneficiary | PASS |
| ApplicationServiceTest | testCancelTerminalApplicationThrows | PASS |
| ApplicationServiceTest | testUpdateNonDraftThrows | PASS |
| ApplicationWorkflowIntegrationTest | testIneligibleApplicationWorkflow | PASS |
| ApplicationWorkflowIntegrationTest | testEndToEndApplicationSubmissionAndApproval | PASS |
| OperationalAuditServiceTest | auditRedactsBearerTokensAndNationalIdentifierLikeNumbers | PASS |
| BeneficiaryControllerTest | testGetByIdNotFound | PASS |
| BeneficiaryControllerTest | testGetByIdFound | PASS |
| BeneficiaryControllerTest | testCheckExists | PASS |
| BeneficiaryControllerTest | testListAll | PASS |
| BeneficiaryControllerTest | testRegisterDuplicate | PASS |
| BeneficiaryControllerTest | testRegisterValid | PASS |
| BeneficiaryControllerTest | testRegisterValidationFailure | PASS |
| BeneficiaryControllerTest | testUpdate | PASS |
| BeneficiaryPortalBrowserTest | registersAndNavigatesAgainstTheRunningBackend | PASS |
| BeneficiaryPortalIntegrationTest | beneficiaryCompletesThePersistedWorkflowAndSeesOnlyOwnedResults | PASS |
| BeneficiaryServiceTest | testFindByIdSuccess | PASS |
| BeneficiaryServiceTest | testUpdateSuccess | PASS |
| BeneficiaryServiceTest | testUpdateNonActiveThrows | PASS |
| BeneficiaryServiceTest | testRegisterDuplicateConflict | PASS |
| BeneficiaryServiceTest | testExistsById | PASS |
| BeneficiaryServiceTest | testListAll | PASS |
| BeneficiaryServiceTest | testFindByIdNotFound | PASS |
| BeneficiaryServiceTest | testRegisterSuccess | PASS |
| ComplianceReminderServiceTest | retriesFailedInboxDeliveryUsingTheExistingReminder | PASS |
| ComplianceReminderServiceTest | doesNotRemindVerifiedOrWaivedRequirements | PASS |
| ComplianceReminderServiceTest | createsSevenDayDueTodayAndOverdueRecordsWithDistinctIdempotencyDates | PASS |
| ComplianceReminderServiceTest | createsAdvanceReminders(int)[1] | PASS |
| ComplianceReminderServiceTest | createsAdvanceReminders(int)[2] | PASS |
| ComplianceReminderServiceTest | skipsPreviouslyQueuedReminder | PASS |
| ComplianceServiceTest | overdueDateBoundaryCreatesFlagOnlyAfterDueDate | PASS |
| ComplianceServiceTest | waiverRequiresAdministratorAndDocumentedReason | PASS |
| ComplianceServiceTest | eachMandatoryStageTemplateNeedsItsOwnSatisfiedRecord | PASS |
| ComplianceServiceTest | onlyOwningBeneficiaryMaySubmitAndIdentityComesFromPrincipal | PASS |
| ComplianceServiceTest | beneficiaryCannotVerifyAndOfficerIdentityIsServerDerived | PASS |
| NonComplianceServiceTest | updatesOneActiveFlagAndRecordsAuthorizedResolution | PASS |
| NonComplianceServiceTest | severityBoundariesAreInclusiveAtSevenFourteenAndThirtyDays(long, String)[1] | PASS |
| NonComplianceServiceTest | severityBoundariesAreInclusiveAtSevenFourteenAndThirtyDays(long, String)[2] | PASS |
| NonComplianceServiceTest | severityBoundariesAreInclusiveAtSevenFourteenAndThirtyDays(long, String)[3] | PASS |
| NonComplianceServiceTest | severityBoundariesAreInclusiveAtSevenFourteenAndThirtyDays(long, String)[4] | PASS |
| NonComplianceServiceTest | severityBoundariesAreInclusiveAtSevenFourteenAndThirtyDays(long, String)[5] | PASS |
| NonComplianceServiceTest | severityBoundariesAreInclusiveAtSevenFourteenAndThirtyDays(long, String)[6] | PASS |
| NonComplianceServiceTest | severityBoundariesAreInclusiveAtSevenFourteenAndThirtyDays(long, String)[7] | PASS |
| DisbursementIntegrationTest | testCompleteMilestone3Lifecycle | PASS |
| DisbursementServiceTest | testPrepareStage_Success | PASS |
| DisbursementServiceTest | directReleaseCannotBypassPaymentRejection | PASS |
| DisbursementServiceTest | testActivatePlan_Success | PASS |
| DisbursementServiceTest | testCreatePlan_ThrowsConflictException_WhenPlanAlreadyExists | PASS |
| DisbursementServiceTest | completedPlanRequiresANewSanctionOrder | PASS |
| DisbursementServiceTest | testPrepareStage_ThrowsBusinessException_WhenComplianceNotMet | PASS |
| DisbursementServiceTest | testCreatePlan_Success | PASS |
| DisbursementServiceTest | testAddStage_ThrowsBusinessException_ExceedsSanctioned | PASS |
| DisbursementServiceTest | testAddStage_Success | PASS |
| DisbursementServiceTest | testActivatePlan_ThrowsBusinessException_WhenSumMismatch | PASS |
| DisbursementServiceTest | testCreatePlan_ThrowsBusinessException_WhenNotApproved | PASS |
| DisbursementServiceTest | draftPlanCannotReceiveSupplementaryDisbursement | PASS |
| DisbursementServiceTest | testAddStage_ThrowsConflictException_DuplicateStageNumber | PASS |
| PaymentBatchServiceTest | successfulMockPaymentDisbursesStageAndCreatesUtilization | PASS |
| PaymentBatchServiceTest | batchTotalMismatchIsRejectedBeforeCallingProcessor | PASS |
| PaymentBatchServiceTest | processingAnUnvalidatedBatchIsRejected | PASS |
| ApplicationDocumentServiceTest | enforcesTenMegabyteBoundary | PASS |
| ApplicationDocumentServiceTest | storesPdfChecksumAndIdentityFromSession | PASS |
| ApplicationDocumentServiceTest | rejectsMismatchedMimeAndContentSignature | PASS |
| ApplicationDocumentServiceTest | rejectsUnsafeNamesAndEmptyFiles | PASS |
| ApplicationDocumentServiceTest | documentReviewMustFollowConfiguredTransitionsAndRecordHistory | PASS |
| ApplicationDocumentServiceTest | replacementPreservesPriorVersionAndCreatesNextVersion | PASS |
| DocumentAccessServiceTest | beneficiaryUploadDerivesOwnershipFromSession | PASS |
| DocumentAccessServiceTest | financeRoleCanReadAssignedFinancialEvidence | PASS |
| DocumentAccessServiceTest | nonFinanceOfficerCannotReadFinancialCategory | PASS |
| DocumentAccessServiceTest | financeOfficerCannotReadUnrelatedIdentityEvidence | PASS |
| DocumentAccessServiceTest | adminRoleDoesNotImplyUnrestrictedDocumentAccess | PASS |
| EligibilityControllerTest | testGetAssessmentEndpoint | PASS |
| EligibilityControllerTest | testAssessEndpoint | PASS |
| EligibilityScoringEngineTest | testMissingOptionalInput | PASS |
| EligibilityScoringEngineTest | numericCriteriaBoundaryValues | PASS |
| EligibilityScoringEngineTest | testBooleanCriterion | PASS |
| EligibilityScoringEngineTest | testMandatoryConditionFailure | PASS |
| EligibilityScoringEngineTest | testDeterministicReproducibility | PASS |
| EligibilityScoringEngineTest | testAllCriteriaPass | PASS |
| EligibilityScoringEngineTest | testNotEqualsCriterion | PASS |
| EligibilityScoringEngineTest | testMissingMandatoryInput | PASS |
| EligibilityScoringEngineTest | testZeroWeightCriterion | PASS |
| EligibilityScoringEngineTest | testInvalidNumericInput | PASS |
| EligibilityScoringEngineTest | testEnumMatchCriterion | PASS |
| EligibilityServiceTest | testAssessNonSubmittedThrows | PASS |
| EligibilityServiceTest | testGetAssessmentNotFound | PASS |
| EligibilityServiceTest | testAssessEligibleSuccess | PASS |
| EligibilityServiceTest | testAssessIneligibleSuccess | PASS |
| EligibilityServiceTest | testAssessDuplicateThrows | PASS |
| EligibilityServiceTest | testGetAssessmentFound | PASS |
| SchemeControllerTest | testCreateScheme | PASS |
| SchemeControllerTest | testGetCriteria | PASS |
| SchemeControllerTest | testDeactivateScheme | PASS |
| SchemeControllerTest | testGetRoutingRules | PASS |
| SchemeControllerTest | testGetScheme | PASS |
| SchemeControllerTest | testListSchemes | PASS |
| SchemeControllerTest | testActivateScheme | PASS |
| SchemeServiceTest | testUpdateSchemeSuccess | PASS |
| SchemeServiceTest | testUpdateActiveSchemeThrows | PASS |
| SchemeServiceTest | testActivateSchemeSuccess | PASS |
| SchemeServiceTest | testDeactivateScheme | PASS |
| SchemeServiceTest | testCreateSchemeSuccess | PASS |
| SchemeServiceTest | testActivateSchemeMissingRoutingRules | PASS |
| SchemeServiceTest | testActivateSchemeDuplicateCriteria | PASS |
| SchemeServiceTest | testCreateSchemeInvalidGrantLimits | PASS |
| SchemeServiceTest | testActivateSchemeInvalidWeights | PASS |
| SchemeServiceTest | testCreateSchemeNegativeGrant | PASS |
| SchemeServiceTest | testActivateSchemeInvalidStageName | PASS |
| AuthServiceTest | inactiveAccountCannotLogin | PASS |
| AuthServiceTest | loginCreatesHashedSessionAndReturnsTrustedAccountRole | PASS |
| LocalAccountSetupIntegrationTest | localStaffCanCreateAccountsAndSignIn | PASS |
| SecurityBoundaryIntegrationTest | allowedCorsOriginCanPreflightWithBearerHeader | PASS |
| SecurityBoundaryIntegrationTest | officerCannotSpoofQueueIdentityAndOnlySeesOwnAssignedTasks | PASS |
| SecurityBoundaryIntegrationTest | missingTokenReturns401 | PASS |
| SecurityBoundaryIntegrationTest | malformedLoginReturnsSafeClientErrorAndIsRateLimited | PASS |
| SecurityBoundaryIntegrationTest | invalidAndExpiredSessionsReturn401 | PASS |
| SecurityBoundaryIntegrationTest | beneficiaryCannotReadAnotherBeneficiaryApplicationOrDocuments | PASS |
| SecurityBoundaryIntegrationTest | beneficiaryRoleCannotReadOfficerQueue | PASS |
| SecurityBoundaryIntegrationTest | onlyAssignedOfficerCanRecordDecision | PASS |
| SgdtsApplicationTests | contextLoads | PASS |
| FundUtilizationServiceTest | testGetSummary | PASS |
| FundUtilizationServiceTest | testRecordUtilization_AmountExceedsDisbursed | PASS |
| FundUtilizationServiceTest | testRecordStageDisbursement_Success | PASS |
| FundUtilizationServiceTest | percentageUsesTwoDecimalPlaces | PASS |
| FundUtilizationServiceTest | testRecordUtilization_Success | PASS |
| FundUtilizationServiceTest | testRecordUtilization_NegativeAmountUtilized | PASS |
| EscalationSchedulerTest | failureLeavesReminderBranchAvailableAndNextRunRecovers | PASS |
| EscalationServiceTest | testNonOverdueTaskNotEscalated | PASS |
| EscalationServiceTest | testProgressionToLevel3 | PASS |
| EscalationServiceTest | testOverduePendingTaskIsEscalated | PASS |
| EscalationServiceTest | testCompletedTaskNotEscalated | PASS |
| EscalationServiceTest | testRepeatedInvocationNoDuplicateEscalation | PASS |
| HistoricalOrderBrowserTest | reconcileAndPrintThroughTheThreeWorkspaces | PASS |
| OfficerWorkspaceIntegrationTest | fieldCoordinatorCanRouteOnlyToSameDistrictRegisteredFieldOfficerWithReason | PASS |
| OfficerWorkspaceIntegrationTest | beneficiaryEvidenceReviewUpdatesRequirementAndInbox | PASS |
| OfficerWorkspaceIntegrationTest | emailedInvitationRequiresOneTimePasswordSetupBeforeActivation | PASS |
| OfficerWorkspaceIntegrationTest | fieldCoordinatorCannotRouteAcrossDistrictOrWithoutReason | PASS |
| OfficerWorkspaceIntegrationTest | missingTokenAndWrongRoleAreRejectedForWorkspaceApi | PASS |
| OfficerWorkspaceIntegrationTest | administratorOnboardsActivatesAssignsAndSuspendsOfficer | PASS |
| OfficerWorkspaceIntegrationTest | localCoverageRequiresClassifiedCasesAndHonorsPeriods | PASS |
| OfficerWorkspaceIntegrationTest | mandatoryChecklistAndVisitAreRequiredAndReportIsImmutableAndFlowsToDistrict | PASS |
| OfficerWorkspaceIntegrationTest | assignedOfficerCanLoadQueueAndDossierButAnotherOfficerCannot | PASS |
| OfficerWorkspaceIntegrationTest | officerCannotReviewOwnReportOrRequestAnotherOfficersIdentity | PASS |
| RoutingServiceTest | testHighGrantRouting | PASS |
| RoutingServiceTest | testEmptyRulesThrows | PASS |
| RoutingServiceTest | testMatchingRuleEmptyStagesThrows | PASS |
| RoutingServiceTest | testLowGrantModerateScoreRouting | PASS |
| RoutingServiceTest | testNoMatchingRuleThrows | PASS |
| RoutingServiceTest | testLowGrantHighScoreRouting | PASS |
| SanctionIntegrationTest | rejectsInvalidSanctionAmount(String)[1] | PASS |
| SanctionIntegrationTest | rejectsInvalidSanctionAmount(String)[2] | PASS |
| SanctionIntegrationTest | rejectsInvalidSanctionAmount(String)[3] | PASS |
| SanctionIntegrationTest | rejectsInvalidSanctionAmount(String)[4] | PASS |
| SanctionIntegrationTest | rejectsInvalidSanctionAmount(String)[5] | PASS |
| SanctionIntegrationTest | missingVerificationOrSanctionPreventsProcessing | PASS |
| SanctionIntegrationTest | authenticatedOfficersIssueAndValidateAReadOnlyOrder | PASS |
| SanctionIntegrationTest | reasonsAndRouting(String)[1] | PASS |
| SanctionIntegrationTest | reasonsAndRouting(String)[2] | PASS |
| SanctionIntegrationTest | reasonsAndRouting(String)[3] | PASS |
| SanctionIntegrationTest | reasonsAndRouting(String)[4] | PASS |
| SanctionIntegrationTest | reasonsAndRouting(String)[5] | PASS |
| VerificationControllerTest | testReassignTask | PASS |
| VerificationControllerTest | testRecordDecision | PASS |
| VerificationControllerTest | testCreateWorkflow | PASS |
| VerificationControllerTest | testGetWorkflow | PASS |
| VerificationControllerTest | testGetPendingTasks | PASS |
| VerificationServiceTest | testApproveInterimStageAdvances | PASS |
| VerificationServiceTest | genericApprovalCannotIssueSanction | PASS |
| VerificationServiceTest | financeMakerCannotApproveItsOwnEarlierStage | PASS |
| VerificationServiceTest | testFlagForReviewEscalatesTask | PASS |
| VerificationServiceTest | testRecordDecisionTerminalTaskConflict | PASS |
| VerificationServiceTest | testUnauthorizedDecisionThrows | PASS |
| VerificationServiceTest | testCreateWorkflowNonEligibleStatusThrows | PASS |
| VerificationServiceTest | testSeparationOfDutiesViolationThrows | PASS |
| VerificationServiceTest | testCreateWorkflowSuccess | PASS |
| VerificationServiceTest | testReturnForCorrection | PASS |
| VerificationServiceTest | testReassignTerminalTaskThrows | PASS |
| VerificationServiceTest | testRejectDecision | PASS |
| VerificationServiceTest | testCreateWorkflowIdempotent | PASS |
| VerificationServiceTest | testReassignTaskSuccess | PASS |
| VerificationServiceTest | testGetPendingTasks | PASS |

## Live administrator navigation

Browser recorded the rendered heading, uncaught page exceptions and HTTP errors for API calls during each page load. These are navigation checks only.

| Page | Rendered heading | Errors observed |
|---|---|---|
| admin/dashboard | Administration dashboard | 0 |
| admin/users | Users and officers | 0 |
| admin/jurisdictions | Jurisdictions | 0 |
| admin/schemes | Subsidy & Grant Scheme Management | 0 |
| admin/beneficiaries | Citizen Beneficiary Management | 0 |
| admin/applications | Grant Application Central Management | 0 |
| admin/eligibility | Automated Eligibility Scoring Engine | 0 |
| admin/verification | Verification Workflow Control & Governance | 0 |
| admin/disbursements | Internal Simulated Payment Processing | 0 |
| admin/reports | Reports and analytics | 0 |
| admin/compliance | Compliance management | 0 |
| admin/audit | Operational audit trail | 0 |
| admin/support | Beneficiary support queue | 0 |
| admin/settings | System configuration | 0 |
| operations | Operational Monitoring | 0 |
| operations/escalations | Escalations | 0 |
| notifications | Notifications | 0 |

## Additional checks and limits

To repeat the automated run, build the frontend first with `npm run build` in `frontend`. From the project root, run Maven with `mvn "-Dsgdts.browser=true" "-Dsgdts.beneficiary.browser=true" test`. Set `CHROME_BINARY` to the Chrome executable and `PLAYWRIGHT_MODULE` to the installed Playwright module directory. Surefire writes individual results under `target/surefire-reports`.

The TypeScript and Vite production build passed. Oxlint completed with warnings.
Browser checks cover selected interactions for every role. Live write workflows, external email delivery, external payment services, sustained load and other browsers were outside this run.
