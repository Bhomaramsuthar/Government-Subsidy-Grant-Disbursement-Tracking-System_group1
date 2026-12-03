import React, { lazy, Suspense } from 'react'
import { LoadingSpinner } from '@/components/ui/LoadingSpinner'
import { Routes, Route, Navigate } from 'react-router-dom'
import { AppLayout } from '@/components/layout/AppLayout'



import { NotFoundPage } from '@/pages/not-found/NotFoundPage'
import { PasswordRecoveryPage } from '@/pages/auth/PasswordRecoveryPage'
import { RegistrationPage } from '@/pages/auth/RegistrationPage'
import { NotificationCenter } from '@/pages/beneficiary/NotificationCenter'
import { StaffSetupPage } from '@/pages/auth/StaffSetupPage'
import { SignInPage } from '@/pages/auth/SignInPage'
import { useAuth, BackendRole, UserRole } from '@/context/AuthContext'

const AdminDashboard = lazy(() => import('@/pages/admin/AdminDashboard').then(module => ({ default: module.AdminDashboard })))
const SchemeManagement = lazy(() => import('@/pages/admin/SchemeManagement').then(module => ({ default: module.SchemeManagement })))
const BeneficiaryManagement = lazy(() => import('@/pages/admin/BeneficiaryManagement').then(module => ({ default: module.BeneficiaryManagement })))
const ApplicationManagement = lazy(() => import('@/pages/admin/ApplicationManagement').then(module => ({ default: module.ApplicationManagement })))
const EligibilityOverview = lazy(() => import('@/pages/admin/EligibilityOverview').then(module => ({ default: module.EligibilityOverview })))
const VerificationManagement = lazy(() => import('@/pages/admin/VerificationManagement').then(module => ({ default: module.VerificationManagement })))
const DisbursementTracking = lazy(() => import('@/pages/admin/DisbursementTracking').then(module => ({ default: module.DisbursementTracking })))
const ReportsAnalytics = lazy(() => import('@/pages/admin/ReportsAnalytics').then(module => ({ default: module.ReportsAnalytics })))
const Settings = lazy(() => import('@/pages/admin/Settings').then(module => ({ default: module.Settings })))
const ComplianceManagement = lazy(() => import('@/pages/admin/ComplianceManagement').then(module => ({ default: module.ComplianceManagement })))
const AuditTrail = lazy(() => import('@/pages/admin/AuditTrail').then(module => ({ default: module.AuditTrail })))
const OperationsMonitoring = lazy(() => import('@/pages/admin/OperationsMonitoring').then(module => ({ default: module.OperationsMonitoring })))
const BeneficiaryDashboard = lazy(() => import('@/pages/beneficiary/BeneficiaryDashboard').then(module => ({ default: module.BeneficiaryDashboard })))
const BrowseSchemes = lazy(() => import('@/pages/beneficiary/BrowseSchemes').then(module => ({ default: module.BrowseSchemes })))
const SchemeDetails = lazy(() => import('@/pages/beneficiary/SchemeDetails').then(module => ({ default: module.SchemeDetails })))
const ApplicationWizard = lazy(() => import('@/pages/beneficiary/ApplicationWizard').then(module => ({ default: module.ApplicationWizard })))
const MyApplications = lazy(() => import('@/pages/beneficiary/MyApplications').then(module => ({ default: module.MyApplications })))
const ApplicationTracker = lazy(() => import('@/pages/beneficiary/ApplicationTracker').then(module => ({ default: module.ApplicationTracker })))
const BeneficiaryProfile = lazy(() => import('@/pages/beneficiary/BeneficiaryProfile').then(module => ({ default: module.BeneficiaryProfile })))
const OfficerDashboard = lazy(() => import('@/pages/officer/OfficerDashboard').then(module => ({ default: module.OfficerDashboard })))
const TaskQueue = lazy(() => import('@/pages/officer/TaskQueue').then(module => ({ default: module.TaskQueue })))
const VerificationHistory = lazy(() => import('@/pages/officer/VerificationHistory').then(module => ({ default: module.VerificationHistory })))
const OfficerTaskWorkspace = lazy(() => import('@/pages/officer/OfficerTaskWorkspace').then(module => ({ default: module.OfficerTaskWorkspace })))
const ComplianceReviewQueue = lazy(() => import('@/pages/officer/ComplianceReviewQueue').then(module => ({ default: module.ComplianceReviewQueue })))
const SupportWorkspace = lazy(() => import('@/pages/beneficiary/SupportWorkspace').then(module => ({ default: module.SupportWorkspace })))
const AdminUsers = lazy(() => import('@/pages/admin/AdminUsers').then(module => ({ default: module.AdminUsers })))
const AdminJurisdictions = lazy(() => import('@/pages/admin/AdminUsers').then(module => ({ default: module.AdminJurisdictions })))

const RoleRoute: React.FC<{ roles: BackendRole[]; demoRole?: UserRole; showAccessDenied?: boolean; children: React.ReactNode }> = ({ roles, demoRole, showAccessDenied, children }) => {
  const auth=useAuth()
  const allowed=auth.isDemoDataMode ? auth.role===demoRole : Boolean(auth.sessionUser&&roles.includes(auth.sessionUser.role))
  const home=auth.isDemoDataMode ? (auth.role==='ADMIN'?'/admin/dashboard':auth.role==='BENEFICIARY'?'/beneficiary/dashboard':'/officer/dashboard') : auth.sessionUser?.role==='AUDITOR'?'/admin/reports':auth.sessionUser?.role==='ADMINISTRATOR'?'/admin/dashboard':auth.sessionUser?.role==='BENEFICIARY'?'/beneficiary/dashboard':'/officer/dashboard'
  if (allowed) return <>{children}</>
  if (showAccessDenied) return <section role="alert" className="rounded-lg border bg-white p-6">
    <h1 className="text-xl font-semibold">Access denied</h1>
    <p className="mt-2 text-slate-600">This workspace requires an administrator account.</p>
  </section>
  return <Navigate to={home} replace />
}

const HomeRedirect: React.FC = () => {
  const auth=useAuth()
  if(auth.isDemoDataMode) return <Navigate to={auth.role==='ADMIN'?'/admin/dashboard':auth.role==='BENEFICIARY'?'/beneficiary/dashboard':'/officer/dashboard'} replace />
  const role=auth.sessionUser?.role
  return <Navigate to={role==='AUDITOR'?'/admin/reports':role==='ADMINISTRATOR'?'/admin/dashboard':role==='BENEFICIARY'?'/beneficiary/dashboard':'/officer/dashboard'} replace />
}

export const AppRouter: React.FC = () => {
  return (
    <Suspense fallback={<LoadingSpinner text="Loading page" />}>
    <Routes>
      <Route path="/recover-password" element={<PasswordRecoveryPage />} />
      <Route path="/register" element={<RegistrationPage />} />
      <Route path="/staff-setup" element={<StaffSetupPage />} />
      <Route path="/login" element={<SignInPage />} />
      <Route path="/" element={<AppLayout />}>
        {/* Default Redirect to Admin Dashboard */}
        <Route index element={<HomeRedirect />} />
        <Route path="notifications" element={<NotificationCenter />} />
        <Route path="operations" element={<RoleRoute roles={['ADMINISTRATOR','AUDITOR','FIELD_OFFICER','FIELD_VERIFICATION_OFFICER','DISTRICT_OFFICER','SANCTIONING_OFFICER','FINANCE_OFFICER']} demoRole="ADMIN"><OperationsMonitoring key="operations" /></RoleRoute>} />
        <Route path="operations/escalations" element={<RoleRoute roles={['ADMINISTRATOR','AUDITOR','FIELD_OFFICER','FIELD_VERIFICATION_OFFICER','DISTRICT_OFFICER','SANCTIONING_OFFICER','FINANCE_OFFICER']} demoRole="ADMIN"><OperationsMonitoring key="escalations" /></RoleRoute>} />

        {/* Admin Routes */}
        <Route path="admin/dashboard" element={<RoleRoute roles={['ADMINISTRATOR']} demoRole="ADMIN"><AdminDashboard /></RoleRoute>} />
        <Route path="admin/users" element={<RoleRoute roles={['ADMINISTRATOR']} demoRole="ADMIN" showAccessDenied><AdminUsers /></RoleRoute>} />
        <Route path="admin/jurisdictions" element={<RoleRoute roles={['ADMINISTRATOR']} demoRole="ADMIN" showAccessDenied><AdminJurisdictions /></RoleRoute>} />
        <Route path="admin/schemes" element={<RoleRoute roles={['ADMINISTRATOR']} demoRole="ADMIN"><SchemeManagement /></RoleRoute>} />
        <Route path="admin/beneficiaries" element={<RoleRoute roles={['ADMINISTRATOR']} demoRole="ADMIN"><BeneficiaryManagement /></RoleRoute>} />
        <Route path="admin/applications" element={<RoleRoute roles={['ADMINISTRATOR']} demoRole="ADMIN"><ApplicationManagement /></RoleRoute>} />
        <Route path="admin/eligibility" element={<RoleRoute roles={['ADMINISTRATOR']} demoRole="ADMIN"><EligibilityOverview /></RoleRoute>} />
        <Route path="admin/verification" element={<RoleRoute roles={['ADMINISTRATOR']} demoRole="ADMIN"><VerificationManagement /></RoleRoute>} />
        <Route path="admin/disbursements" element={<RoleRoute roles={['ADMINISTRATOR']} demoRole="ADMIN"><DisbursementTracking /></RoleRoute>} />
        <Route path="admin/reports" element={<RoleRoute roles={['ADMINISTRATOR','AUDITOR']} demoRole="ADMIN"><ReportsAnalytics /></RoleRoute>} />
        <Route path="admin/compliance" element={<RoleRoute roles={['ADMINISTRATOR','AUDITOR']} demoRole="ADMIN"><ComplianceManagement /></RoleRoute>} />
        <Route path="admin/audit" element={<RoleRoute roles={['ADMINISTRATOR','AUDITOR']} demoRole="ADMIN"><AuditTrail /></RoleRoute>} />
        <Route path="admin/support" element={<RoleRoute roles={['ADMINISTRATOR']} demoRole="ADMIN"><SupportWorkspace admin /></RoleRoute>} />
        <Route path="admin/settings" element={<RoleRoute roles={['ADMINISTRATOR']} demoRole="ADMIN"><Settings /></RoleRoute>} />

        {/* Beneficiary Routes */}
        <Route path="beneficiary/dashboard" element={<RoleRoute roles={['BENEFICIARY']} demoRole="BENEFICIARY"><BeneficiaryDashboard /></RoleRoute>} />
        <Route path="beneficiary/schemes" element={<RoleRoute roles={['BENEFICIARY']} demoRole="BENEFICIARY"><BrowseSchemes /></RoleRoute>} />
        <Route path="beneficiary/schemes/:id" element={<RoleRoute roles={['BENEFICIARY']} demoRole="BENEFICIARY"><SchemeDetails /></RoleRoute>} />
        <Route path="beneficiary/apply/:schemeId" element={<RoleRoute roles={['BENEFICIARY']} demoRole="BENEFICIARY"><ApplicationWizard /></RoleRoute>} />
        <Route path="beneficiary/applications" element={<RoleRoute roles={['BENEFICIARY']} demoRole="BENEFICIARY"><MyApplications /></RoleRoute>} />
        {/* Also accept direct application links copied without the /track suffix. */}
        <Route path="beneficiary/applications/:id" element={<RoleRoute roles={['BENEFICIARY']} demoRole="BENEFICIARY"><ApplicationTracker /></RoleRoute>} />
        <Route path="beneficiary/applications/:id/track" element={<RoleRoute roles={['BENEFICIARY']} demoRole="BENEFICIARY"><ApplicationTracker /></RoleRoute>} />
        <Route path="beneficiary/support" element={<RoleRoute roles={['BENEFICIARY']} demoRole="BENEFICIARY"><SupportWorkspace /></RoleRoute>} />
        <Route path="beneficiary/notifications" element={<RoleRoute roles={['BENEFICIARY']} demoRole="BENEFICIARY"><NotificationCenter /></RoleRoute>} />
        <Route path="beneficiary/profile" element={<RoleRoute roles={['BENEFICIARY']} demoRole="BENEFICIARY"><BeneficiaryProfile /></RoleRoute>} />

        {/* Officer Routes */}
        <Route path="officer/reports" element={<RoleRoute roles={['DISTRICT_OFFICER','SANCTIONING_OFFICER','FINANCE_OFFICER']}><ReportsAnalytics /></RoleRoute>} />
        <Route path="officer/dashboard" element={<RoleRoute roles={['FIELD_OFFICER','FIELD_VERIFICATION_OFFICER','DISTRICT_OFFICER','SANCTIONING_OFFICER','FINANCE_OFFICER']} demoRole="OFFICER"><OfficerDashboard /></RoleRoute>} />
        <Route path="officer/disbursements" element={<RoleRoute roles={['FINANCE_OFFICER']} demoRole="OFFICER"><DisbursementTracking /></RoleRoute>} />
        <Route path="officer/tasks" element={<RoleRoute roles={['FIELD_OFFICER','FIELD_VERIFICATION_OFFICER','DISTRICT_OFFICER','SANCTIONING_OFFICER','FINANCE_OFFICER']} demoRole="OFFICER"><TaskQueue /></RoleRoute>} />
        <Route path="officer/tasks/:taskId" element={<RoleRoute roles={['FIELD_OFFICER','FIELD_VERIFICATION_OFFICER','DISTRICT_OFFICER','SANCTIONING_OFFICER','FINANCE_OFFICER']} demoRole="OFFICER"><OfficerTaskWorkspace /></RoleRoute>} />
        <Route path="officer/history" element={<RoleRoute roles={['FIELD_OFFICER','FIELD_VERIFICATION_OFFICER','DISTRICT_OFFICER','SANCTIONING_OFFICER','FINANCE_OFFICER']} demoRole="OFFICER"><VerificationHistory /></RoleRoute>} />
        <Route path="officer/compliance" element={<RoleRoute roles={['FIELD_OFFICER','FIELD_VERIFICATION_OFFICER','DISTRICT_OFFICER','SANCTIONING_OFFICER','FINANCE_OFFICER']} demoRole="OFFICER"><ComplianceReviewQueue /></RoleRoute>} />

        {/* 404 Catch-All */}
        <Route path="*" element={<NotFoundPage />} />
      </Route>
    </Routes>
    </Suspense>
  )
}

