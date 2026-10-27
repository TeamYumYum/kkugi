/*
 * 로그인 세션(토큰과 역할) 보관(docs/design/auth.md 2장 웹, S15P31E101-266).
 *
 * `sessionStorage`에 둔다. 새로고침에는 남고 탭을 닫으면 사라진다. 저장소를 읽거나 쓸 수 없는 환경(사생활 보호 모드 등)에서는
 * 이 탭의 메모리에만 둔다. 역할은 화면을 가르는 데만 쓴다. 서버는 요청마다 토큰의 역할을 다시 확인한다.
 */
import type { components } from '../generated/api';

type LoginResponse = components['schemas']['LoginResponse'];

export type Role = NonNullable<LoginResponse['role']>;

export type Session = {
  accessToken: string;
  refreshToken: string;
  role: Role;
};

const SESSION_KEY = 'kkugi.auth.session';
/** 재발급이 실패해 로그인 화면으로 보낼 때 남기는 표시. 로그인 화면이 만료 안내를 한 번 보여 주고 지운다 */
const EXPIRED_KEY = 'kkugi.auth.expired';

let memory: Session | null = null;
let loaded = false;
/** 로그아웃이 진행 중이다. 이 사이에 재발급이 실패해도 만료로 표시하지 않는다 */
let loggingOut = false;
const listeners = new Set<() => void>();

function readStorage(): Session | null {
  try {
    const raw = window.sessionStorage.getItem(SESSION_KEY);
    if (!raw) {
      return null;
    }
    const parsed = JSON.parse(raw) as Partial<Session>;
    if (typeof parsed.accessToken !== 'string' || typeof parsed.refreshToken !== 'string') {
      return null;
    }
    return {
      accessToken: parsed.accessToken,
      refreshToken: parsed.refreshToken,
      role: parsed.role === 'ADMIN' ? 'ADMIN' : 'USER',
    };
  } catch {
    return null;
  }
}

function writeStorage(session: Session | null) {
  try {
    if (session) {
      window.sessionStorage.setItem(SESSION_KEY, JSON.stringify(session));
    } else {
      window.sessionStorage.removeItem(SESSION_KEY);
    }
  } catch {
    // 저장소를 쓸 수 없으면 메모리에만 둔다
  }
}

function notify() {
  listeners.forEach((listener) => listener());
}

export function getSession(): Session | null {
  if (!loaded) {
    memory = readStorage();
    loaded = true;
  }
  return memory;
}

/** 로그인·재발급 응답을 세션으로 만든다. 서버는 `role`을 늘 채우지만 없으면 권한이 가장 작은 USER로 본다 */
export function toSession(tokens: {
  accessToken: string;
  refreshToken: string;
  role?: Role;
}): Session {
  return {
    accessToken: tokens.accessToken,
    refreshToken: tokens.refreshToken,
    role: tokens.role ?? 'USER',
  };
}

export function saveSession(session: Session) {
  memory = session;
  loaded = true;
  writeStorage(session);
  notify();
}

/**
 * 세션을 지운다. `expired`면 로그인 화면이 만료 안내를 보여 준다(REQ-MEMBER-04).
 * 로그아웃 중이거나 `logout`이면 만료로 표시하지 않고 남은 표시도 지운다. 사용자가 스스로 로그아웃한 것이기 때문이다.
 */
export function clearSession(reason: 'logout' | 'expired' = 'logout') {
  memory = null;
  loaded = true;
  writeStorage(null);
  try {
    if (reason === 'expired' && !loggingOut) {
      window.sessionStorage.setItem(EXPIRED_KEY, '1');
    } else {
      window.sessionStorage.removeItem(EXPIRED_KEY);
    }
  } catch {
    // 표시를 남기거나 지우지 못해도 로그인 화면으로는 간다
  }
  notify();
}

/** 로그아웃을 시작하고 끝낸다. 그 사이의 세션 만료는 로그아웃으로 다룬다 */
export function setLoggingOut(value: boolean) {
  loggingOut = value;
}

/** 만료 표시가 있으면 지우고 true를 돌려준다 */
export function consumeExpiredNotice(): boolean {
  try {
    const expired = window.sessionStorage.getItem(EXPIRED_KEY) === '1';
    window.sessionStorage.removeItem(EXPIRED_KEY);
    return expired;
  } catch {
    return false;
  }
}

export function subscribeSession(listener: () => void): () => void {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}
