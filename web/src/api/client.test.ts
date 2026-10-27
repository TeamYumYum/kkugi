import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

/*
 * `VITE_API_BASE_URL`과 세션은 모듈을 불러올 때 읽으므로 테스트마다 환경 변수와 저장소를 정한 뒤 모듈을 새로 불러온다.
 */
async function loadClient(baseUrl: string) {
  vi.stubEnv('VITE_API_BASE_URL', baseUrl);
  vi.resetModules();
  const client = await import('./client');
  const session = await import('./session');
  return { ...client, ...session };
}

function json(status: number, body: unknown) {
  return new Response(body === undefined ? '' : JSON.stringify(body), { status });
}

function stubFetch(status: number, body: string) {
  const fetchMock = vi.fn().mockResolvedValue(new Response(body, { status }));
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

const SESSION_KEY = 'kkugi.auth.session';

function signIn(accessToken = 'old-access', refreshToken = 'old-refresh') {
  window.sessionStorage.setItem(
    SESSION_KEY,
    JSON.stringify({ accessToken, refreshToken, role: 'ADMIN' }),
  );
}

function headersOf(
  fetchMock: { mock: { calls: unknown[][] } },
  call: number,
): Record<string, string> {
  return (fetchMock.mock.calls[call][1] as RequestInit).headers as Record<string, string>;
}

function urlOf(fetchMock: { mock: { calls: unknown[][] } }, call: number): string {
  return fetchMock.mock.calls[call][0] as string;
}

const renewed = {
  success: true,
  data: { accessToken: 'new-access', refreshToken: 'new-refresh', role: 'ADMIN' },
  error: null,
};

beforeEach(() => {
  window.sessionStorage.clear();
});

afterEach(() => {
  vi.unstubAllEnvs();
  vi.unstubAllGlobals();
});

describe('request', () => {
  it('VITE_API_BASE_URL을 출처로 /api/v1 경로에 요청한다', async () => {
    const fetchMock = stubFetch(200, '{"ok":true}');
    const { request } = await loadClient('http://localhost:8080/');

    const data = await request<{ ok: boolean }>('/health');

    expect(data).toEqual({ ok: true });
    expect(fetchMock).toHaveBeenCalledWith(
      'http://localhost:8080/api/v1/health',
      expect.objectContaining({ method: 'GET' }),
    );
  });

  it('VITE_API_BASE_URL이 비면 같은 출처로 요청한다', async () => {
    const fetchMock = stubFetch(200, '');
    const { request } = await loadClient('');

    const data = await request<void>('/health', { method: 'DELETE' });

    expect(data).toBeUndefined();
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/v1/health',
      expect.objectContaining({ method: 'DELETE' }),
    );
  });

  it('2xx가 아니면 상태 코드와 본문을 담은 ApiError를 던진다', async () => {
    stubFetch(403, '{"code":"FORBIDDEN"}');
    const { request, ApiError } = await loadClient('');

    const error = await request('/admin').catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status: 403, body: { code: 'FORBIDDEN' } });
  });
});

describe('request 인증', () => {
  // T6
  it('로그인 상태면 Bearer 헤더를 붙이고, 로그아웃 상태면 붙이지 않으며 쿠키를 쓰지 않는다', async () => {
    const fetchMock = vi.fn<typeof fetch>(() => Promise.resolve(json(200, {})));
    vi.stubGlobal('fetch', fetchMock);
    signIn();
    const { request, clearSession } = await loadClient('');

    await request('/admin/correction-pairs');
    clearSession();
    await request('/admin/correction-pairs');

    expect(headersOf(fetchMock, 0).Authorization).toBe('Bearer old-access');
    expect(headersOf(fetchMock, 1).Authorization).toBeUndefined();
    expect(fetchMock.mock.calls[0][1]).not.toHaveProperty('credentials');
  });

  // T7
  it('401이면 재발급한 토큰으로 원래 요청을 한 번 다시 보내고 새 세션을 저장한다', async () => {
    signIn();
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(json(401, { error: { code: 'UNAUTHORIZED' } }))
      .mockResolvedValueOnce(json(200, renewed))
      .mockResolvedValueOnce(json(200, { data: 'ok' }));
    vi.stubGlobal('fetch', fetchMock);
    const { request, getSession } = await loadClient('');

    const data = await request<{ data: string }>('/admin/correction-pairs');

    expect(data).toEqual({ data: 'ok' });
    expect(urlOf(fetchMock, 1)).toBe('/api/v1/auth/refresh');
    expect(JSON.parse((fetchMock.mock.calls[1][1] as RequestInit).body as string)).toEqual({
      refreshToken: 'old-refresh',
    });
    expect(headersOf(fetchMock, 1).Authorization).toBeUndefined();
    expect(headersOf(fetchMock, 2).Authorization).toBe('Bearer new-access');
    expect(getSession()).toEqual({
      accessToken: 'new-access',
      refreshToken: 'new-refresh',
      role: 'ADMIN',
    });
    expect(JSON.parse(window.sessionStorage.getItem(SESSION_KEY) ?? '{}').accessToken).toBe(
      'new-access',
    );
  });

  // T8
  it('동시에 온 401은 재발급 한 번으로 모으고 두 요청을 모두 다시 보낸다', async () => {
    signIn();
    let releaseRefresh: (response: Response) => void = () => {};
    const fetchMock = vi.fn((url: string, init: RequestInit) => {
      const auth = (init.headers as Record<string, string>).Authorization;
      if (url.endsWith('/auth/refresh')) {
        return new Promise<Response>((resolve) => {
          releaseRefresh = resolve;
        });
      }
      return Promise.resolve(
        auth === 'Bearer new-access' ? json(200, { data: url }) : json(401, {}),
      );
    });
    vi.stubGlobal('fetch', fetchMock);
    const { request } = await loadClient('');

    const both = Promise.all([request('/admin/a'), request('/admin/b')]);
    await vi.waitFor(() => expect(fetchMock.mock.calls.length).toBe(3));
    releaseRefresh(json(200, renewed));
    const results = await both;

    expect(fetchMock.mock.calls.filter(([url]) => url.endsWith('/auth/refresh'))).toHaveLength(1);
    expect(results).toEqual([{ data: '/api/v1/admin/a' }, { data: '/api/v1/admin/b' }]);
  });

  // T9
  it.each([
    [401, { error: { code: 'AUTH_REFRESH_INVALID' } }],
    [400, { error: { code: 'INVALID_INPUT' } }],
  ])('재발급이 %i이면 세션을 지우고 만료로 표시하며 ApiError로 끝난다', async (status, body) => {
    signIn();
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(json(401, {}))
      .mockResolvedValueOnce(json(status, body));
    vi.stubGlobal('fetch', fetchMock);
    const { request, getSession, subscribeSession, consumeExpiredNotice, ApiError } =
      await loadClient('');
    const listener = vi.fn();
    subscribeSession(listener);

    const error = await request('/admin/correction-pairs').catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ApiError);
    expect(getSession()).toBeNull();
    expect(window.sessionStorage.getItem(SESSION_KEY)).toBeNull();
    expect(listener).toHaveBeenCalledTimes(1);
    expect(consumeExpiredNotice()).toBe(true);
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  // T10
  it.each([
    ['연결 실패', () => Promise.reject(new TypeError('Failed to fetch'))],
    ['503', () => Promise.resolve(json(503, {}))],
  ])('재발급이 %s이면 세션을 두고 오류를 던진다', async (_, refreshResult) => {
    signIn();
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(json(401, {}))
      .mockImplementationOnce(refreshResult);
    vi.stubGlobal('fetch', fetchMock);
    const { request, getSession, consumeExpiredNotice } = await loadClient('');

    await expect(request('/admin/correction-pairs')).rejects.toBeTruthy();

    expect(getSession()?.accessToken).toBe('old-access');
    expect(consumeExpiredNotice()).toBe(false);
  });

  // T11
  it('토큰 없이 보내는 로그인 요청은 401이어도 재발급하지 않는다', async () => {
    signIn();
    const fetchMock = stubFetch(401, '{}');
    const { request, ApiError } = await loadClient('');

    const error = await request('/auth/login/dev', {
      method: 'POST',
      body: { email: 'a@b.c' },
      anonymous: true,
    }).catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ApiError);
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(headersOf(fetchMock, 0).Authorization).toBeUndefined();
  });
});

// 플랜 S15P31E101-205 T3
describe('requestBlob', () => {
  it('Bearer를 붙여 바이트를 Blob으로 돌려준다', async () => {
    signIn();
    const fetchMock = vi.fn<typeof fetch>(() =>
      Promise.resolve(
        new Response(new Uint8Array([1, 2, 3]), { headers: { 'Content-Type': 'image/jpeg' } }),
      ),
    );
    vi.stubGlobal('fetch', fetchMock);
    const { requestBlob } = await loadClient('');

    const blob = await requestBlob('/admin/correction-pairs/7/photo');

    expect(new Uint8Array(await blob.arrayBuffer())).toEqual(new Uint8Array([1, 2, 3]));
    expect(blob.type).toBe('image/jpeg');
    expect(urlOf(fetchMock, 0)).toBe('/api/v1/admin/correction-pairs/7/photo');
    expect(headersOf(fetchMock, 0).Authorization).toBe('Bearer old-access');
  });

  it('401이면 재발급한 토큰으로 다시 받는다', async () => {
    signIn();
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(json(401, {}))
      .mockResolvedValueOnce(json(200, renewed))
      .mockResolvedValueOnce(new Response(new Uint8Array([9])));
    vi.stubGlobal('fetch', fetchMock);
    const { requestBlob } = await loadClient('');

    const blob = await requestBlob('/admin/correction-pairs/7/photo');

    expect(new Uint8Array(await blob.arrayBuffer())).toEqual(new Uint8Array([9]));
    expect(headersOf(fetchMock, 2).Authorization).toBe('Bearer new-access');
  });

  it('실패하면 JSON 본문을 담은 ApiError를 던진다', async () => {
    signIn();
    vi.stubGlobal(
      'fetch',
      vi.fn(() => Promise.resolve(json(404, { error: { code: 'NOT_FOUND' } }))),
    );
    const { requestBlob, ApiError } = await loadClient('');

    const error = await requestBlob('/admin/correction-pairs/7/photo').catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status: 404, body: { error: { code: 'NOT_FOUND' } } });
  });
});
