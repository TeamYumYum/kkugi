/*
 * 관리자 검수 조회와 판정(REQ-ADMIN-03·04·05, S15P31E101-202·204·205·206). ADMIN만 부른다. 인가는 서버가 다시 확인한다.
 *
 * 요청·응답 타입은 생성 타입만 쓴다(ADR-09). 응답은 `ApiResponse`로 포장되어 오므로 `data`를 꺼내 돌려준다.
 */
import type { components, operations } from '../generated/api';
import { request, requestBlob } from './client';

type Schemas = components['schemas'];

export type CorrectionPairQuery = NonNullable<
  operations['listCorrectionPairs']['parameters']['query']
>;
export type CorrectionPairPage = Schemas['CorrectionPairPageResponse'];
export type CorrectionPair = Schemas['CorrectionPairResponse'];
export type CorrectionPairDetail = Schemas['CorrectionPairDetailResponse'];
export type CorrectionReview = Schemas['CorrectionReviewResponse'];
export type CorrectionReviewRequest = Schemas['CorrectionReviewRequest'];

const PATH = '/admin/correction-pairs';

/** 아직 검수하지 않은 쌍의 한 페이지. 값이 없는(빈 문자열·null·undefined) 조건은 보내지 않는다 */
export async function listCorrectionPairs(query: CorrectionPairQuery): Promise<CorrectionPairPage> {
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries(query)) {
    if (value !== undefined && value !== null && value !== '') {
      params.set(key, String(value));
    }
  }
  const search = params.toString();
  const response = await request<Schemas['ApiResponseCorrectionPairPageResponse']>(
    search ? `${PATH}?${search}` : PATH,
  );
  return required(response.data);
}

/** 쌍 하나와 그 검수 결과. 검수 대상이 아니면 404 `ApiError`다 */
export async function getCorrectionPair(photoRecognitionId: number): Promise<CorrectionPairDetail> {
  const response = await request<Schemas['ApiResponseCorrectionPairDetailResponse']>(
    `${PATH}/${photoRecognitionId}`,
  );
  return required(response.data);
}

/** 위치 정보를 지운 쌍의 사진. `<img>`는 Bearer를 보낼 수 없어 바이트로 받는다 */
export function getCorrectionPairPhoto(photoRecognitionId: number): Promise<Blob> {
  return requestBlob(`${PATH}/${photoRecognitionId}/photo`);
}

/**
 * 쌍 하나를 승인하거나 반려한다. 반려에는 사유가 필수이고 승인은 사유가 null이다.
 * 이미 검수한 쌍이면 409 `ADMIN_ALREADY_REVIEWED`, 대상이 아니면 404 `ApiError`다
 */
export async function reviewCorrectionPair(
  photoRecognitionId: number,
  body: CorrectionReviewRequest,
): Promise<CorrectionReview> {
  const response = await request<Schemas['ApiResponseCorrectionReviewResponse']>(
    `${PATH}/${photoRecognitionId}/review`,
    { method: 'POST', body },
  );
  return required(response.data);
}

function required<T>(data: T | undefined): T {
  if (data === undefined) {
    throw new Error('응답에 data가 없다');
  }
  return data;
}
