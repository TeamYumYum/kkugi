/*
 * 로그인·로그아웃(docs/design/auth.md 5.4·5.5절, S15P31E101-266).
 *
 * 웹은 개발용 이메일 로그인만 쓴다. 서버에 `AUTH_DEV_LOGIN_ENABLED`가 켜져 있어야 하고, 꺼져 있으면 404다.
 */
import type { components, paths } from '../generated/api';
import { request } from './client';
import { clearSession, saveSession, setLoggingOut, toSession, type Session } from './session';

type DevLoginRequest =
  paths['/api/v1/auth/login/dev']['post']['requestBody']['content']['application/json'];
type LoginEnvelope = components['schemas']['ApiResponseLoginResponse'];

/** 이메일로 로그인하고 세션을 저장한다 */
export async function loginWithDevEmail(email: string): Promise<Session> {
  const body: DevLoginRequest = { email };
  const response = await request<LoginEnvelope>('/auth/login/dev', {
    method: 'POST',
    body,
    anonymous: true,
  });
  if (!response.data) {
    throw new Error('로그인 응답에 토큰이 없다');
  }
  const session = toSession(response.data);
  saveSession(session);
  return session;
}

/** 서버의 리프레시 토큰을 지운다. 서버가 실패해도 이 탭의 세션은 지운다 */
export async function logout(): Promise<void> {
  setLoggingOut(true);
  try {
    await request<void>('/auth/logout', { method: 'POST' });
  } catch {
    // 액세스 토큰은 만료까지 유효하다(인증 설계 5.4절). 이 탭에서는 지운다
  } finally {
    clearSession('logout');
    setLoggingOut(false);
  }
}
