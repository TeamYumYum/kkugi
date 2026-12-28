/*
 * AI 루틴 추천 이용권 구매(`/passes`, ADR-0038). 회원용 웹 대시보드는 폐기했고 결제만 웹에 둔다.
 *
 * 주문을 서버에 먼저 만들고 그 주문번호와 금액으로 결제창을 연다. 로컬 가짜 결제사(FAKE)면 결제창 없이 결과 화면으로 간다.
 */
import { useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router';
import {
  createPaymentOrder,
  getPaymentCatalog,
  getRecommendationBalance,
  type PaymentCatalog,
  type PaymentProduct,
} from '../../../api/payments';
import { path } from '../../../routes/paths';
import { openCardPayment } from '../../../utils/tossPayments';
import styles from '../payments.module.css';

type LoadState =
  | { status: 'loading' }
  | {
      status: 'loaded';
      catalog: PaymentCatalog;
      balance: { free: number; passes: number } | null;
    }
  | { status: 'error' };

export default function PassPurchasePage() {
  const navigate = useNavigate();
  const [state, setState] = useState<LoadState>({ status: 'loading' });
  const [attempt, setAttempt] = useState(0);
  const [buying, setBuying] = useState(false);
  const [error, setError] = useState<string | null>(null);
  /** 주문 요청의 식별자. 응답을 못 받고 다시 누르면 같은 값을 보내 주문이 둘 생기지 않게 한다 */
  const clientRequestId = useRef<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    Promise.all([getPaymentCatalog(), getRecommendationBalance().catch(() => null)]).then(
      ([catalog, balance]) => !cancelled && setState({ status: 'loaded', catalog, balance }),
      () => !cancelled && setState({ status: 'error' }),
    );
    return () => {
      cancelled = true;
    };
  }, [attempt]);

  function reload() {
    setAttempt((count) => count + 1);
  }

  async function buy(catalog: PaymentCatalog, product: PaymentProduct) {
    setBuying(true);
    setError(null);
    try {
      clientRequestId.current ??= crypto.randomUUID();
      const order = await createPaymentOrder({
        clientRequestId: clientRequestId.current,
        productCode: product.productCode,
      });
      clientRequestId.current = null;

      if (catalog.provider === 'FAKE') {
        const query = new URLSearchParams({
          paymentKey: `fake_${crypto.randomUUID()}`,
          orderId: order.orderNo,
          amount: String(order.amount),
        });
        navigate(`${path.paymentResult()}?${query}`);
        return;
      }
      const resultUrl = window.location.origin + path.paymentResult();
      await openCardPayment(catalog.clientKey ?? '', {
        amount: order.amount,
        orderId: order.orderNo,
        orderName: order.productName,
        successUrl: resultUrl,
        failUrl: resultUrl,
      });
    } catch {
      setError('결제창을 끝내지 못했어요. 결제되지 않았으니 다시 시도해 주세요.');
    } finally {
      setBuying(false);
    }
  }

  return (
    <main className={styles.page}>
      <div className={styles.card}>
        <h1 className={styles.title}>AI 루틴 추천 이용권</h1>
        {state.status === 'loading' && (
          <p className={styles.muted} role="status">
            상품을 불러오는 중이에요.
          </p>
        )}
        {state.status === 'error' && (
          <div role="alert">
            <p className={styles.error}>상품을 불러올 수 없어요. 잠시 뒤 다시 시도해 주세요.</p>
            <button type="button" className={styles.button} onClick={reload}>
              다시 시도
            </button>
          </div>
        )}
        {state.status === 'loaded' && (
          <>
            {state.balance && (
              <p className={styles.muted}>
                이번 주 무료 추천이 {state.balance.free}회, 이용권이 {state.balance.passes}회
                남았어요.
              </p>
            )}
            <p>무료 추천을 다 쓴 뒤에 이용권을 써요. 이용권은 주가 바뀌어도 사라지지 않아요.</p>
            {state.catalog.provider === 'OFF' ? (
              <p role="status">지금은 이용권을 팔지 않아요.</p>
            ) : state.catalog.checkingPayment ? (
              <div role="status">
                <p className={styles.notice}>
                  앞선 결제의 결과를 확인하고 있어요. 다시 결제하지 마세요. 결제됐으면 이용권이
                  들어와요.
                </p>
                <button type="button" className={styles.button} onClick={reload}>
                  다시 확인
                </button>
              </div>
            ) : (
              <>
                <p className={styles.notice}>테스트 결제예요. 실제로 돈이 나가지 않아요.</p>
                <ul className={styles.products}>
                  {state.catalog.products.map((product) => (
                    <li key={product.productCode} className={styles.product}>
                      <span>{product.name}</span>
                      <strong>{product.amount.toLocaleString('ko-KR')}원</strong>
                      <button
                        type="button"
                        className={styles.button}
                        disabled={buying}
                        aria-label={`${product.name} 구매`}
                        onClick={() => void buy(state.catalog, product)}
                      >
                        {buying ? '여는 중' : '구매'}
                      </button>
                    </li>
                  ))}
                </ul>
              </>
            )}
            {error && (
              <p className={styles.error} role="alert">
                {error}
              </p>
            )}
          </>
        )}
      </div>
    </main>
  );
}
