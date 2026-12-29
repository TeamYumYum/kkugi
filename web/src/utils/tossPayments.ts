/*
 * 토스페이먼츠 결제창(SDK v2, ADR-0038). 결제창을 열 때만 SDK를 내려받는다.
 *
 * 결제창은 인증까지만 한다. 돈은 서버가 승인할 때 나간다. 인증이 끝나면 `successUrl`에 `paymentKey`, `orderId`, `amount`를 붙여
 * 돌아오고, 취소나 실패면 `failUrl`에 `code`, `message`를 붙여 돌아온다.
 */
const SDK_URL = 'https://js.tosspayments.com/v2/standard';

type CardPaymentRequest = {
  method: 'CARD';
  amount: { currency: 'KRW'; value: number };
  orderId: string;
  orderName: string;
  successUrl: string;
  failUrl: string;
};

type TossPaymentsFactory = {
  (clientKey: string): {
    payment(options: { customerKey: string }): {
      requestPayment(request: CardPaymentRequest): Promise<void>;
    };
  };
  ANONYMOUS: string;
};

declare global {
  interface Window {
    TossPayments?: TossPaymentsFactory;
  }
}

let loading: Promise<TossPaymentsFactory> | null = null;

function loadSdk(): Promise<TossPaymentsFactory> {
  if (window.TossPayments) {
    return Promise.resolve(window.TossPayments);
  }
  loading ??= new Promise<TossPaymentsFactory>((resolve, reject) => {
    const script = document.createElement('script');
    script.src = SDK_URL;
    script.onload = () =>
      window.TossPayments
        ? resolve(window.TossPayments)
        : reject(new Error('결제창 SDK가 비어 있다'));
    script.onerror = () => {
      script.remove();
      reject(new Error('결제창 SDK를 내려받지 못했다'));
    };
    document.head.append(script);
  }).catch((error: unknown) => {
    // 다음에 다시 내려받는다
    loading = null;
    throw error;
  });
  return loading;
}

/** 카드 결제창을 연다. 성공하면 브라우저가 `successUrl`로 옮겨 가고, 회원이 창을 닫으면 거부된다 */
export async function openCardPayment(
  clientKey: string,
  request: Omit<CardPaymentRequest, 'method' | 'amount'> & { amount: number },
): Promise<void> {
  const toss = await loadSdk();
  // 회원 번호를 결제사에 넘기지 않는다
  await toss(clientKey)
    .payment({ customerKey: toss.ANONYMOUS })
    .requestPayment({
      ...request,
      method: 'CARD',
      amount: { currency: 'KRW', value: request.amount },
    });
}
