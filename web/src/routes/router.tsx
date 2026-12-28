import { createBrowserRouter, Outlet, type RouteObject } from 'react-router';
import AdminLayout from '../layouts/AdminLayout';
import AppLayout from '../layouts/AppLayout';
import CorrectionPairDetailPage from '../pages/admin/CorrectionPairDetailPage';
import CorrectionPairListPage from '../pages/admin/CorrectionPairListPage';
import ModelVersionsPage from '../pages/admin/ModelVersionsPage';
import LoginPage from '../pages/auth/LoginPage';
import HomePage from '../pages/dashboard/HomePage';
import ErrorPage from '../pages/error/ErrorPage';
import NotFoundPage from '../pages/error/NotFoundPage';
import LandingPage from '../pages/landing/LandingPage';
import PassPurchasePage from '../pages/payments/PassPurchasePage';
import PaymentResultPage from '../pages/payments/PaymentResultPage';
import AccountDeletionPage from '../pages/policy/AccountDeletionPage';
import PrivacyPolicyPage from '../pages/policy/PrivacyPolicyPage';
import { ROUTE_PATTERN } from './paths';
import RequireRole from './RequireRole';

/*
 * 공개 랜딩은 레이아웃 없이 `/`에 둔다. 계정 삭제 안내(`/account-deletion`)와 개인정보처리방침(`/privacy`)도
 * 가드와 레이아웃 없이 둔다(REQ-MEMBER-10, S15P31E101-278).
 * 사용자 대시보드는 AppLayout 아래, 관리자 화면은 `/admin/*` + 역할 가드 + AdminLayout 아래에 둔다(ADR-10).
 * 역할 가드는 로그인 전이면 `/login`으로 보낸다(S15P31E101-266). 대시보드의 로그인 가드는 아직 없다.
 * 이용권 결제(`/passes`)는 레이아웃 없이 회원 가드 아래에 둔다(ADR-0038).
 * 오류 화면은 레이아웃 없이 단독으로 보인다. 없는 경로는 `*`가, 그리다 난 오류는 각 묶음의 errorElement가 받는다.
 */
export const routes: RouteObject[] = [
  { path: ROUTE_PATTERN.landing, element: <LandingPage /> },
  { path: ROUTE_PATTERN.login, element: <LoginPage /> },
  { path: ROUTE_PATTERN.accountDeletion, element: <AccountDeletionPage /> },
  { path: ROUTE_PATTERN.privacy, element: <PrivacyPolicyPage /> },
  {
    element: <AppLayout />,
    errorElement: <ErrorPage />,
    children: [{ path: ROUTE_PATTERN.home, element: <HomePage /> }],
  },
  {
    element: (
      <RequireRole requiredRole="USER">
        <Outlet />
      </RequireRole>
    ),
    errorElement: <ErrorPage />,
    children: [
      { path: ROUTE_PATTERN.passes, element: <PassPurchasePage /> },
      { path: ROUTE_PATTERN.paymentResult, element: <PaymentResultPage /> },
    ],
  },
  {
    path: ROUTE_PATTERN.adminHome,
    element: (
      <RequireRole requiredRole="ADMIN">
        <AdminLayout />
      </RequireRole>
    ),
    errorElement: <ErrorPage />,
    children: [
      { index: true, element: <CorrectionPairListPage /> },
      { path: ROUTE_PATTERN.correctionPair, element: <CorrectionPairDetailPage /> },
      { path: ROUTE_PATTERN.modelVersions, element: <ModelVersionsPage /> },
    ],
  },
  { path: '*', element: <NotFoundPage /> },
];

export const router = createBrowserRouter(routes);
