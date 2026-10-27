/*
 * 현재 사용자 역할(S15P31E101-266). 로그인 세션의 역할을 읽고, 로그인 전이면 null이다.
 *
 * 세션이 바뀌면(로그인, 재발급, 로그아웃, 만료) 다시 그린다. 역할은 화면을 가르는 데만 쓴다. 서버가 요청마다 역할을 다시 확인한다.
 */
import { useSyncExternalStore } from 'react';
import { getSession, subscribeSession, type Role } from '../api/session';

export type { Role };

function currentRole(): Role | null {
  return getSession()?.role ?? null;
}

export function useCurrentRole(): Role | null {
  return useSyncExternalStore(subscribeSession, currentRole, currentRole);
}
