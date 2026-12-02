import React from 'react'
import { Routes, Route, Navigate } from 'react-router-dom'
import { AppLayout } from '@/components/layout/AppLayout'

// Admin Pages
import { AdminDashboard } from '@/pages/admin/AdminDashboard'
import { SchemeManagement } from '@/pages/admin/SchemeManagement'
import { BeneficiaryManagement } from '@/pages/admin/BeneficiaryManagement'
import { ApplicationManagement } from '@/pages/admin/ApplicationManagement'
import { EligibilityOverview } from '@/pages/admin/EligibilityOverview'
import { VerificationManagement } from '@/pages/admin/VerificationManagement'
import { DisbursementTracking } from '@/pages/admin/DisbursementTracking'
import { ReportsAnalytics } from '@/pages/admin/ReportsAnalytics'
import { Settings } from '@/pages/admin/Settings'
import { ComplianceManagement } from '@/pages/admin/ComplianceManagement'
import { AuditTrail } from '@/pages/admin/AuditTrail'

// Beneficiary Pages
import { BeneficiaryDashboard } from '@/pages/beneficiary/BeneficiaryDashboard'
import { BrowseSchemes } from '@/pages/beneficiary/BrowseSchemes'
import { SchemeDetails } from '@/pages/beneficiary/SchemeDetails'
import { ApplicationWizard } from '@/pages/beneficiary/ApplicationWizard'
import { MyApplications } from '@/pages/beneficiary/MyApplications'
import { ApplicationTracker } from '@/pages/beneficiary/ApplicationTracker'
import { BeneficiaryProfile } from '@/pages/beneficiary/BeneficiaryProfile'

// Officer Pages
import { OfficerDashboard } from '@/pages/officer/OfficerDashboard'
import { TaskQueue } from '@/pages/officer/TaskQueue'
import { VerificationHistory } from '@/pages/officer/VerificationHistory'
import { OfficerTaskWorkspace } from '@/pages/officer/OfficerTaskWorkspace'
import { ComplianceReviewQueue } from '@/pages/officer/ComplianceReviewQueue'

// Not Found
import { NotFoundPage } from '@/pages/not-found/NotFoundPage'
import { SignInPage } from '@/pages/auth/SignInPage'
import { useAuth, BackendRole, UserRole } from '@/context/AuthContext'

const RoleRoute: React.FC<{ roles: BackendRole[]; demoRole: UserRole; children: React.ReactNode }> = ({ roles, demoRole, children }) => {
  const auth=useAuth()
  const allowed=auth.isDemoDataMode ? auth.role===demoRole : Boolean(auth.sessionUser&&roles.includes(auth.sessionUser.role))
  const home=auth.isDemoDataMode ? (auth.role==='ADMIN'?'/admin/dashboard':auth.role==='BENEFICIARY'?'/beneficiary/dashboard':'/officer/dashboard') : auth.sessionUser?.role==='ADMINISTRATOR'||auth.sessionUser?.role==='AUDITOR'?'/admin/dashboard':auth.sessionUser?.role==='BENEFICIARY'?'/beneficiary/dashboard':'/officer/dashboard'
  return allowed ? <>{children}</> : <Navigate to={home} replace />
}

const HomeRedirect: React.FC = () => {
  const auth=useAuth()
  if(auth.isDemoDataMode) return <Navigate to={auth.role==='ADMIN'?'/admin/dashboard':auth.role==='BENEFICIARY'?'/beneficiary/dashboard':'/officer/dashboard'} replace />
  const role=auth.sessionUser?.role
  return <Navigate to={role==='ADMINISTRATOR'||role==='AUDITOR'?'/admin/dashboard':role==='BENEFICIARY'?'/beneficiary/dashboard':'/officer/dashboard'} replace />
}

export const AppRouter: React.FC = () => {
  return (
    <Routes>
      <Route path="/login" element={<SignInPage />} />
      <Route path="/" element={<AppLayout />}>
        {/* Default Redirect to Admin Dashboard */}
        <Route index element={<HomeRedirect />} />

        {/* Admin Routes */}
        <Route path="admin/dashboard" element={<RoleRoute roles={['ADMINISTRATOR']} demoRole="ADMIN"><AdminDashboard /></RoleRoute>} />
        <Route path="admin/schemes" element={<RoleRoute roles={['ADMINISTRATOR']} demoRole="ADMIN"><SchemeManagement /></RoleRoute>} />
        <Route path="admin/beneficiaries" element={<RoleRoute roles={['ADMINISTRATOR']} demoRole="ADMIN"><BeneficiaryManagement /></RoleRoute>} />
        <Route path="admin/applications" element={<RoleRoute roles={['ADMINISTRATOR']} demoRole="ADMIN"><ApplicationManagement /></RoleRoute>} />
        <Route path="admin/eligibility" element={<RoleRoute roles={['ADMINISTRATOR']} demoRole="ADMIN"><EligibilityOverview /></RoleRoute>} />
        <Route path="admin/verification" element={<RoleRoute roles={['ADMINISTRATOR']} demoRole="ADMIN"><VerificationManagement /></RoleRoute>} />
        <Route path="admin/disbursements" element={<RoleRoute roles={['ADMINISTRATOR']} demoRole="ADMIN"><DisbursementTracking /></RoleRoute>} />
        <Route path="admin/reports" element={<RoleRoute roles={['ADMINISTRATOR','AUDITOR']} demoRole="ADMIN"><ReportsAnalytics /></RoleRoute>} />
        <Route path="admin/compliance" element={<RoleRoute roles={['ADMINISTRATOR','AUDITOR']} demoRole="ADMIN"><ComplianceManagement /></RoleRoute>} />
        <Route path="admin/audit" element={<RoleRoute roles={['ADMINISTRATOR','AUDITOR']} demoRole="ADMIN"><AuditTrail /></RoleRoute>} />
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
        <Route path="beneficiary/profile" element={<RoleRoute roles={['BENEFICIARY']} demoRole="BENEFICIARY"><BeneficiaryProfile /></RoleRoute>} />

        {/* Officer Routes */}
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
  )
}

