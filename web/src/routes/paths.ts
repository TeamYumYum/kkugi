/*
 * 라우트 경로. 화면은 `harness scaffold web screen <Name> --var area=<영역>`이 출력한 조각을 여기와
 * router.tsx에 붙인다. 관리자 화면은 `/admin/*` 아래에 둔다(ADR-10).
 * `/`는 로그인 앞 공개 랜딩이고, 대시보드는 `/dashboard` 아래에 둔다.
 */
export const ROUTE_PATTERN = {
  landing: '/',
  home: '/dashboard',
  adminHome: '/admin',
};

export const path = {
  landing: () => ROUTE_PATTERN.landing,
  home: () => ROUTE_PATTERN.home,
  adminHome: () => ROUTE_PATTERN.adminHome,
};
