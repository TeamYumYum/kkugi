/*
 * 라우트 경로. 화면은 `harness scaffold web screen <Name> --var area=<영역>`이 출력한 조각을 여기와
 * router.tsx에 붙인다. 관리자 화면은 `/admin/*` 아래에 둔다(ADR-10).
 * `/`는 로그인 앞 공개 랜딩이고, 대시보드는 `/dashboard` 아래에 둔다. 로그인 화면은 `/login`이다.
 * `/account-deletion`은 로그인 없이 여는 계정 삭제 안내다(REQ-MEMBER-10). `/privacy`는 로그인 없이 여는
 * 개인정보처리방침이다(S15P31E101-278). `/passes`는 회원이 이용권을 사는 화면이다(ADR-0038).
 */
export const ROUTE_PATTERN = {
  landing: '/',
  home: '/dashboard',
  login: '/login',
  accountDeletion: '/account-deletion',
  privacy: '/privacy',
  passes: '/passes',
  paymentResult: '/passes/result',
  adminHome: '/admin',
  correctionPair: '/admin/correction-pairs/:photoRecognitionId',
  modelVersions: '/admin/models',
};

export const path = {
  landing: () => ROUTE_PATTERN.landing,
  home: () => ROUTE_PATTERN.home,
  /** 로그인 화면. `next`는 로그인한 뒤 돌아갈 앱 안의 경로다 */
  login: (next?: string) =>
    next ? `${ROUTE_PATTERN.login}?next=${encodeURIComponent(next)}` : ROUTE_PATTERN.login,
  /** 계정 삭제 안내. 로그인 없이 연다(REQ-MEMBER-10) */
  accountDeletion: () => ROUTE_PATTERN.accountDeletion,
  /** 개인정보처리방침. 로그인 없이 연다(S15P31E101-278) */
  privacy: () => ROUTE_PATTERN.privacy,
  /** AI 루틴 추천 이용권 구매. 회원 로그인이 필요하다 */
  passes: () => ROUTE_PATTERN.passes,
  /** 결제창이 돌아오는 화면 */
  paymentResult: () => ROUTE_PATTERN.paymentResult,
  /** 관리자 첫 화면. 검수 목록이다(S15P31E101-205) */
  adminHome: () => ROUTE_PATTERN.adminHome,
  correctionPair: (photoRecognitionId: number) => `/admin/correction-pairs/${photoRecognitionId}`,
  /** 모델 버전과 Production 승격·되돌리기(S15P31E101-655) */
  modelVersions: () => ROUTE_PATTERN.modelVersions,
};

/**
 * 로그인한 뒤 갈 경로. 같은 앱 안의 경로(`/`로 시작하고 `//`나 `/\`로 시작하지 않음)만 받고, 그 밖이면 관리자 홈이다.
 * 외부 주소로 보내는 열린 리디렉션을 막는다.
 */
export function safeNextPath(next: string | null): string {
  if (!next || !next.startsWith('/') || next.startsWith('//') || next.startsWith('/\\')) {
    return ROUTE_PATTERN.adminHome;
  }
  if (next === ROUTE_PATTERN.login || next.startsWith(`${ROUTE_PATTERN.login}?`)) {
    return ROUTE_PATTERN.adminHome;
  }
  return next;
}
