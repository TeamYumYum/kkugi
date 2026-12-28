/*
 * 결제 결과(`/passes/result`, ADR-0038). 결제창이 이 주소로 돌려보낸다.
 *
 * 승인 응답을 못 받았거나 서버가 확인 중이라고 답하면 실패로 보이지 않는다. 돈이 나갔을 수 있기 때문이다. 다시 결제하지 말라고 알리고
 * 주문 상태가 정해질 때까지 다시 묻는다. 새로고침해도 서버는 한 번만 승인한다.
 */
import { useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router';
import {
  confirmPaymentOrder,
  getPaymentOrder,
  isRefused,
  type PaymentOrder,
} from '../../../api/payments';
import { path } from '../../../routes/paths';
import styles from '../payments.module.css';

const FIRST_DELAY_MS = 2_000;
const MAX_DELAY_MS = 10_000;

type Result = 'confirming' | 'checking' | 'paid' | 'failed' | 'canceled' | 'refused';

const CONTENT: Record<Result, { title: string; text: string }> = {
  confirming: { title: '결제를 확인하고 있어요', text: '잠시만 기다려 주세요.' },
  checking: {
    title: '결제 결과를 확인하고 있어요',
    text: '결제사의 답을 기다리고 있어요. 다시 결제하지 마세요. 이 화면을 닫아도 확인은 계속되고, 결제됐으면 이용권이 들어와요.',
  },
  paid: { title: '결제했어요', text: 'AI 루틴 추천 이용권을 넣었어요. 앱에서 바로 쓸 수 있어요.' },
  failed: {
    title: '결제되지 않았어요',
    text: '돈은 나가지 않았어요. 카드를 확인하고 다시 시도해 주세요.',
  },
  canceled: { title: '결제를 끝내지 않았어요', text: '돈은 나가지 않았어요.' },
  refused: {
    title: '이 결제를 확인할 수 없어요',
    text: '주문 정보가 맞지 않아요. 구매 화면에서 이용권이 들어왔는지 먼저 확인해 주세요.',
  },
};

/** 상태가 정해졌으면 결과를, 더 기다려야 하면 null을 준다 */
function settled(order: PaymentOrder): Result | null {
  if (order.status === 'PAID') {
    return 'paid';
  }
  return order.status === 'FAILED' ? 'failed' : null;
}

export default function PaymentResultPage() {
  const [params] = useSearchParams();
  const orderNo = params.get('orderId');
  const paymentKey = params.get('paymentKey');
  const amount = Number(params.get('amount'));
  const ready = Boolean(orderNo && paymentKey) && Number.isSafeInteger(amount) && amount > 0;
  const [result, setResult] = useState<Result>('confirming');

  useEffect(() => {
    if (!ready || !orderNo || !paymentKey) {
      return;
    }
    let timer: number | undefined;
    let cancelled = false;

    async function check(order: string, key: string, confirm: boolean, delay: number) {
      let next: Result | null = null;
      let confirmNext = confirm;
      try {
        const current = confirm
          ? await confirmPaymentOrder(order, { paymentKey: key, amount })
          : await getPaymentOrder(order);
        next = settled(current);
        // READY면 승인 요청이 서버에 닿지 않았다. 다시 보내도 승인은 한 번이다
        confirmNext = current.status === 'READY';
      } catch (error) {
        if (isRefused(error)) {
          next = 'refused';
        } else {
          // 결과를 모른다. 다음에는 상태부터 묻는다
          confirmNext = false;
        }
      }
      if (cancelled) {
        return;
      }
      setResult(next ?? 'checking');
      if (next === null) {
        timer = window.setTimeout(
          () => void check(order, key, confirmNext, Math.min(delay * 1.5, MAX_DELAY_MS)),
          delay,
        );
      }
    }

    void check(orderNo, paymentKey, true, FIRST_DELAY_MS);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [ready, orderNo, paymentKey, amount]);

  const shown: Result = ready ? result : params.has('code') ? 'canceled' : 'refused';
  const waiting = shown === 'confirming' || shown === 'checking';
  const { title, text } = CONTENT[shown];

  return (
    <main className={styles.page}>
      <div className={styles.card}>
        <div role="status" aria-busy={waiting}>
          <h1 className={styles.title}>{title}</h1>
          <p>{text}</p>
        </div>
        {orderNo && <p className={styles.muted}>주문번호 {orderNo}</p>}
        {!waiting && (
          <Link className={styles.button} to={path.passes()}>
            이용권 화면으로
          </Link>
        )}
      </div>
    </main>
  );
}
