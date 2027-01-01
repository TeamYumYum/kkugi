import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { request } from '../../../api/client';
import { openCardPayment } from '../../../utils/tossPayments';
import PassPurchasePage from './index';

vi.mock('/src/api/client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../../api/client')>()),
  request: vi.fn(),
}));
vi.mock('/src/utils/tossPayments', () => ({ openCardPayment: vi.fn() }));

const ORDER = {
  orderNo: 'KK-1',
  productCode: 'AI_ROUTINE_5',
  productName: 'AI 루틴 추천 5회',
  amount: 3900,
  status: 'READY',
};

function serve(
  provider: string,
  order: () => unknown = () => ({ data: ORDER }),
  checkingPayment = false,
) {
  vi.mocked(request).mockImplementation(async (url: string) => {
    if (url === '/payments/products') {
      return {
        data: {
          provider,
          clientKey: provider === 'TOSS' ? 'test_ck_1' : null,
          checkingPayment,
          products: [{ productCode: 'AI_ROUTINE_5', name: 'AI 루틴 추천 5회', amount: 3900 }],
        },
      };
    }
    if (url === '/payments/orders') {
      return order();
    }
    if (url === '/routine-recommendations/ai') {
      return { data: { remainingCount: 7, passCount: 5 } };
    }
    throw new Error(`모르는 주소다: ${url}`);
  });
}

function renderPage() {
  const router = createMemoryRouter(
    [
      { path: '/passes', element: <PassPurchasePage /> },
      { path: '/passes/result', element: <h1>결과</h1> },
    ],
    { initialEntries: ['/passes'] },
  );
  render(<RouterProvider router={router} />);
  return router;
}

const buyButton = () => screen.findByRole('button', { name: 'AI 루틴 추천 5회 구매' });

beforeEach(() => {
  vi.mocked(request).mockReset();
  vi.mocked(openCardPayment).mockReset();
});
afterEach(cleanup);

describe('PassPurchasePage', () => {
  it('무료 횟수와 이용권을 나누어 보이고, 서버가 만든 주문번호와 금액으로 결제창을 연다', async () => {
    serve('TOSS');
    renderPage();

    fireEvent.click(await buyButton());

    expect(screen.getByText(/무료 추천이 2회, 이용권이 5회/)).toBeTruthy();
    await waitFor(() =>
      expect(openCardPayment).toHaveBeenCalledWith('test_ck_1', {
        amount: 3900,
        orderId: 'KK-1',
        orderName: 'AI 루틴 추천 5회',
        successUrl: `${window.location.origin}/passes/result`,
        failUrl: `${window.location.origin}/passes/result`,
      }),
    );
  });

  it('주문 응답을 못 받고 다시 누르면 같은 식별자를 보내 주문을 하나만 만든다', async () => {
    let calls = 0;
    serve('TOSS', () => {
      calls += 1;
      if (calls === 1) {
        throw new TypeError('network');
      }
      return { data: ORDER };
    });
    renderPage();

    fireEvent.click(await buyButton());
    expect((await screen.findByRole('alert')).textContent).toContain('결제되지 않았으니');
    fireEvent.click(await buyButton());
    await waitFor(() => expect(openCardPayment).toHaveBeenCalled());

    const ids = vi
      .mocked(request)
      .mock.calls.filter(([url]) => url === '/payments/orders')
      .map(([, options]) => (options?.body as { clientRequestId: string }).clientRequestId);
    expect(ids).toHaveLength(2);
    expect(ids[0]).toBe(ids[1]);
  });

  it('로컬 가짜 결제사면 결제창 없이 결과 화면으로 간다', async () => {
    serve('FAKE');
    const router = renderPage();

    fireEvent.click(await buyButton());

    expect(await screen.findByRole('heading', { name: '결과' })).toBeTruthy();
    expect(router.state.location.search).toMatch(/paymentKey=fake_.+&orderId=KK-1&amount=3900/);
    expect(openCardPayment).not.toHaveBeenCalled();
  });

  it('결과를 확인 중인 결제가 있으면 다시 사지 못하게 한다', async () => {
    serve('TOSS', undefined, true);
    renderPage();

    expect(await screen.findByText(/다시 결제하지 마세요/)).toBeTruthy();
    expect(screen.queryByRole('button', { name: /구매/ })).toBeNull();
    expect(screen.getByRole('button', { name: '다시 확인' })).toBeTruthy();
  });

  it('결제를 받지 않는 서버면 구매 버튼이 없다', async () => {
    serve('OFF');
    renderPage();

    expect(await screen.findByText('지금은 이용권을 팔지 않아요.')).toBeTruthy();
    expect(screen.queryByRole('button')).toBeNull();
  });
});
