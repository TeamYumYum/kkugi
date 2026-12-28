import { act, cleanup, render, screen } from '@testing-library/react';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError, request } from '../../../api/client';
import PaymentResultPage from './index';

vi.mock('/src/api/client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../../api/client')>()),
  request: vi.fn(),
}));

const CONFIRM = '/payments/orders/KK-1/confirm';
const ORDER = '/payments/orders/KK-1';
const SUCCESS = '/passes/result?paymentKey=tgen_1&orderId=KK-1&amount=3900';

const status = (value: string) => ({ data: { orderNo: 'KK-1', status: value } });

async function renderAt(url: string) {
  const router = createMemoryRouter([{ path: '/passes/result', element: <PaymentResultPage /> }], {
    initialEntries: [url],
  });
  await act(async () => {
    render(<RouterProvider router={router} />);
  });
}

const wait = (ms: number) => act(() => vi.advanceTimersByTimeAsync(ms));
const heading = () => screen.getByRole('heading', { level: 1 }).textContent;
const calledPaths = () => vi.mocked(request).mock.calls.map(([url]) => url);

beforeEach(() => {
  vi.useFakeTimers();
  vi.mocked(request).mockReset();
});
afterEach(() => {
  cleanup();
  vi.useRealTimers();
});

describe('PaymentResultPage', () => {
  it('결제창이 준 값을 그대로 승인에 보내고 결제됐다고 알린다', async () => {
    vi.mocked(request).mockResolvedValue(status('PAID'));
    await renderAt(SUCCESS);

    expect(request).toHaveBeenCalledWith(CONFIRM, {
      method: 'POST',
      body: { paymentKey: 'tgen_1', amount: 3900 },
    });
    expect(heading()).toBe('결제했어요');
  });

  it('승인 응답을 못 받으면 실패로 보이지 않고, 다시 결제하지 말라고 알린 뒤 상태를 다시 묻는다', async () => {
    vi.mocked(request)
      .mockRejectedValueOnce(new TypeError('network'))
      .mockResolvedValueOnce(status('UNKNOWN'))
      .mockResolvedValueOnce(status('PAID'));
    await renderAt(SUCCESS);

    expect(screen.getByText(/다시 결제하지 마세요/)).toBeTruthy();
    expect(screen.queryByRole('link')).toBeNull();
    await wait(2_000);
    expect(heading()).toBe('결제 결과를 확인하고 있어요');
    await wait(3_000);
    expect(heading()).toBe('결제했어요');
    expect(calledPaths()).toEqual([CONFIRM, ORDER, ORDER]);
  });

  it('승인 요청이 서버에 닿지 않았으면 승인을 다시 보낸다', async () => {
    vi.mocked(request)
      .mockRejectedValueOnce(new ApiError(502, undefined))
      .mockResolvedValueOnce(status('READY'))
      .mockResolvedValueOnce(status('PAID'));
    await renderAt(SUCCESS);
    await wait(2_000);
    await wait(3_000);

    expect(calledPaths()).toEqual([CONFIRM, ORDER, CONFIRM]);
    expect(heading()).toBe('결제했어요');
  });

  it('카드사가 거절하면 돈이 나가지 않았다고 알리고 더 묻지 않는다', async () => {
    vi.mocked(request).mockResolvedValue(status('FAILED'));
    await renderAt(SUCCESS);
    await wait(60_000);

    expect(heading()).toBe('결제되지 않았어요');
    expect(request).toHaveBeenCalledTimes(1);
  });

  it('금액이 주문과 다르다고 서버가 거부하면 확인할 수 없다고 알린다', async () => {
    vi.mocked(request).mockRejectedValue(new ApiError(400, undefined));
    await renderAt(SUCCESS);

    expect(heading()).toBe('이 결제를 확인할 수 없어요');
  });

  it('결제창을 닫고 돌아오면 승인을 부르지 않고, 주소에 담긴 문구를 보이지 않는다', async () => {
    await renderAt('/passes/result?code=PAY_PROCESS_CANCELED&message=속이는문구&orderId=KK-1');

    expect(heading()).toBe('결제를 끝내지 않았어요');
    expect(screen.queryByText(/속이는문구/)).toBeNull();
    expect(request).not.toHaveBeenCalled();
  });

  it('금액이 숫자가 아니면 승인을 부르지 않는다', async () => {
    await renderAt('/passes/result?paymentKey=tgen_1&orderId=KK-1&amount=abc');

    expect(heading()).toBe('이 결제를 확인할 수 없어요');
    expect(request).not.toHaveBeenCalled();
  });
});
