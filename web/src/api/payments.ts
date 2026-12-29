/*
 * AI 루틴 추천 이용권 결제(ADR-0038). 로그인한 회원 자신의 주문만 다룬다.
 *
 * 금액과 결제 결과의 기준은 서버다. 화면은 결제창이 돌려준 값을 그대로 넘기고 서버가 준 주문 상태만 믿는다.
 */
import type { components, paths } from '../generated/api';
import { ApiError, request } from './client';

type Schemas = components['schemas'];

export type PaymentCatalog = Schemas['PaymentCatalogResponse'];
export type PaymentProduct = Schemas['PaymentProductItem'];
export type PaymentOrder = Schemas['PaymentOrderResponse'];
type OrderCreateRequest = Schemas['PaymentOrderCreateRequest'];
type ConfirmRequest = Schemas['PaymentConfirmRequest'];

/** 계약에 있는 주소. 없는 주소를 적으면 빌드가 실패한다 */
type ApiPath = keyof paths extends infer P ? (P extends `/api/v1${infer R}` ? R : never) : never;

const PRODUCTS_PATH = '/payments/products' satisfies ApiPath;
const ORDERS_PATH = '/payments/orders' satisfies ApiPath;
/** 이번 주에 남은 AI 루틴 추천과 이용권 수 */
const RECOMMENDATIONS_PATH = '/routine-recommendations/ai' satisfies ApiPath;

/** 파는 상품과 결제창을 여는 데 필요한 값 */
export async function getPaymentCatalog(): Promise<PaymentCatalog> {
  const response = await request<Schemas['ApiResponsePaymentCatalogResponse']>(PRODUCTS_PATH);
  return required(response.data);
}

/** 주문을 만든다. 같은 `clientRequestId`로 다시 부르면 처음 만든 주문을 준다 */
export async function createPaymentOrder(body: OrderCreateRequest): Promise<PaymentOrder> {
  const response = await request<Schemas['ApiResponsePaymentOrderResponse']>(ORDERS_PATH, {
    method: 'POST',
    body,
  });
  return required(response.data);
}

export async function getPaymentOrder(orderNo: string): Promise<PaymentOrder> {
  const response = await request<Schemas['ApiResponsePaymentOrderResponse']>(
    `${ORDERS_PATH}/${encodeURIComponent(orderNo)}`,
  );
  return required(response.data);
}

/** 결제창 인증을 마친 결제를 승인한다. 여러 번 불러도 서버는 한 번만 승인한다 */
export async function confirmPaymentOrder(
  orderNo: string,
  body: ConfirmRequest,
): Promise<PaymentOrder> {
  const response = await request<Schemas['ApiResponsePaymentOrderResponse']>(
    `${ORDERS_PATH}/${encodeURIComponent(orderNo)}/confirm`,
    { method: 'POST', body },
  );
  return required(response.data);
}

/** 지금 쓸 수 있는 AI 루틴 추천 횟수. 이번 주 무료 횟수와 이용권을 나누어 준다 */
export async function getRecommendationBalance(): Promise<{ free: number; passes: number }> {
  const response =
    await request<Schemas['ApiResponseAiRoutineRecommendationUsageResponse']>(RECOMMENDATIONS_PATH);
  const usage = required(response.data);
  return { free: usage.remainingCount - usage.passCount, passes: usage.passCount };
}

/** 다시 보내도 같은 답이 오는 거절인가. 응답을 못 받았거나 서버 오류면 결제 결과를 모르는 것이다 */
export function isRefused(error: unknown): boolean {
  return (
    error instanceof ApiError &&
    error.status >= 400 &&
    error.status < 500 &&
    error.status !== 408 &&
    error.status !== 429
  );
}

function required<T>(data: T | null | undefined): T {
  if (data === null || data === undefined) {
    throw new Error('응답에 data가 없다');
  }
  return data;
}
