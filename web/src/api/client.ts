/*
 * 공통 HTTP 클라이언트.
 *
 * src/api/의 도메인 함수는 모두 이 모듈의 `request()`을 거친다. 기본 경로, 헤더, 오류 변환, 인증을 한곳에 둔다.
 *
 * 서버 출처는 `VITE_API_BASE_URL`(빌드 시점 환경 변수, .env.example)로 정한다. 비우면 같은 출처로 요청하고
 * 개발 서버 프록시나 배포 리버스 프록시가 넘긴다고 가정한다.
 * 요청·응답 타입은 src/generated/의 openapi-typescript 타입을 쓴다(ADR-09, 수동 DTO 금지).
 *
 * 인증(docs/design/auth.md 3장·5.3절, S15P31E101-266):
 * - 로그인 상태면 `Authorization: Bearer <access>`를 붙인다. 서버는 쿠키를 받지 않으므로 `credentials`를 쓰지 않는다.
 * - 401이면 재발급을 한 번 하고 원래 요청을 한 번 다시 보낸다. 동시에 온 401은 재발급 한 번으로 모은다.
 * - 재발급이 401·400이면 세션을 지우고 만료로 표시한다. 역할 가드가 로그인 화면으로 보낸다.
 *   연결 실패와 5xx는 세션을 두고 오류만 낸다.
 */
import type { components } from '../generated/api';
import { clearSession, getSession, saveSession, toSession } from './session';

/** 서버 출처. 끝의 `/`는 떼어 경로와 겹치지 않게 한다 */
const API_ORIGIN = (import.meta.env.VITE_API_BASE_URL ?? '').replace(/\/+$/, '');

/** 모든 요청 경로 앞에 붙는다 */
const API_BASE = `${API_ORIGIN}/api/v1`;

const REFRESH_PATH = '/auth/refresh';

export type RequestOptions = {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE';
  /** JSON으로 보낼 본문. 없으면 `Content-Type`을 붙이지 않는다 */
  body?: unknown;
  /** 토큰 없이 보낸다. 로그인처럼 토큰을 얻는 요청이다. 401이어도 재발급하지 않는다 */
  anonymous?: boolean;
};

/** 2xx가 아닌 응답. 상태 코드와 본문(JSON이면 객체)을 담는다 */
export class ApiError extends Error {
  readonly status: number;
  readonly body: unknown;

  constructor(status: number, body: unknown) {
    super(`API 요청이 실패했다: ${status}`);
    this.name = 'ApiError';
    this.status = status;
    this.body = body;
  }
}

/** API 요청 한 건. 본문이 없는 응답은 `undefined`로 돌려주므로 그런 API의 타입은 `void`로 둔다 */
export async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  return unwrap<T>(await sendWithAuth(path, options, 'json'));
}

/**
 * 바이트를 돌려주는 GET 요청(사진 등, API 규약 4장의 예외). 인증·재발급은 `request`와 같다.
 * 성공 응답은 `Blob`이고, 실패 응답은 JSON 본문을 담은 `ApiError`다(S15P31E101-205).
 */
export async function requestBlob(path: string): Promise<Blob> {
  return unwrap<Blob>(await sendWithAuth(path, {}, 'blob'));
}

type ResponseKind = 'json' | 'blob';

async function sendWithAuth(
  path: string,
  options: RequestOptions,
  kind: ResponseKind,
): Promise<RawResponse> {
  const usedToken = options.anonymous ? null : (getSession()?.accessToken ?? null);
  const first = await send(path, options, usedToken, kind);
  const current = getSession();

  if (first.status === 401 && usedToken && current) {
    // 기다리는 사이 다른 요청이 이미 재발급했으면 그 토큰으로 다시 보낸다
    const accessToken =
      current.accessToken !== usedToken ? current.accessToken : await refreshOnce();
    return send(path, options, accessToken, kind);
  }

  return first;
}

type RawResponse = { ok: boolean; status: number; data: unknown };

async function send(
  path: string,
  { method = 'GET', body }: RequestOptions,
  accessToken: string | null | undefined,
  kind: ResponseKind = 'json',
): Promise<RawResponse> {
  const headers: Record<string, string> = {
    Accept: kind === 'blob' ? 'image/*, application/json' : 'application/json',
  };

  if (body !== undefined) {
    headers['Content-Type'] = 'application/json; charset=utf-8';
  }
  if (accessToken) {
    headers.Authorization = `Bearer ${accessToken}`;
  }

  const response = await fetch(`${API_BASE}${path}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const data = kind === 'blob' && response.ok ? await response.blob() : await parse(response);
  return { ok: response.ok, status: response.status, data };
}

function unwrap<T>(response: RawResponse): T {
  if (!response.ok) {
    throw new ApiError(response.status, response.data);
  }
  return response.data as T;
}

type TokenEnvelope = components['schemas']['ApiResponseTokenResponse'];

/** 진행 중인 재발급. 동시에 온 401이 같은 재발급을 기다린다 */
let refreshing: Promise<string> | null = null;

function refreshOnce(): Promise<string> {
  refreshing ??= refresh().finally(() => {
    refreshing = null;
  });
  return refreshing;
}

async function refresh(): Promise<string> {
  const refreshToken = getSession()?.refreshToken;
  if (!refreshToken) {
    clearSession('expired');
    throw new ApiError(401, undefined);
  }

  const response = await send(REFRESH_PATH, { method: 'POST', body: { refreshToken } }, null);
  const tokens = (response.data as TokenEnvelope | undefined)?.data;

  if (response.ok && tokens) {
    saveSession(toSession(tokens));
    return tokens.accessToken;
  }
  // 리프레시 토큰이 틀렸거나 회전됐거나 본문이 틀렸다. 다시 로그인해야 한다(인증 설계 6장)
  if (response.status === 401 || response.status === 400) {
    clearSession('expired');
  }
  throw new ApiError(response.status, response.data);
}

async function parse(response: Response): Promise<unknown> {
  const text = await response.text();

  if (!text) {
    return undefined;
  }

  try {
    return JSON.parse(text);
  } catch {
    return text;
  }
}
