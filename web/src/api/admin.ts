/*
 * 관리자 검수 조회와 판정(REQ-ADMIN-03·04·05·06, S15P31E101-202·204·205·206·317). ADMIN만 부른다. 인가는 서버가 다시 확인한다.
 *
 * 요청·응답 타입은 생성 타입만 쓴다(ADR-09). 응답은 `ApiResponse`로 포장되어 오므로 `data`를 꺼내 돌려준다.
 */
import type { components, operations } from '../generated/api';
import { request } from './client';

type Schemas = components['schemas'];

export type CorrectionPairQuery = NonNullable<
  operations['listCorrectionPairs']['parameters']['query']
>;
export type CorrectionPairPage = Schemas['CorrectionPairPageResponse'];
export type CorrectionPair = Schemas['CorrectionPairResponse'];
export type CorrectionPairDetail = Schemas['CorrectionPairDetailResponse'];
export type CorrectionReview = Schemas['CorrectionReviewResponse'];
export type CorrectionReviewRequest = Schemas['CorrectionReviewRequest'];
export type CorrectionPairStatsQuery = NonNullable<
  operations['getCorrectionPairStats']['parameters']['query']
>;
export type CorrectionPairStats = Schemas['CorrectionPairStatsResponse'];
export type CorrectionBulkApproveResult = Schemas['CorrectionBulkApproveResponse'];

/** 한 번에 승인할 수 있는 건수(Q-ADMIN-06) */
export const BULK_APPROVE_LIMIT = 50;

const PATH = '/admin/correction-pairs';

/** 아직 검수하지 않은 쌍의 한 페이지. 값이 없는(빈 문자열·null·undefined) 조건은 보내지 않는다 */
export async function listCorrectionPairs(query: CorrectionPairQuery): Promise<CorrectionPairPage> {
  const response = await request<Schemas['ApiResponseCorrectionPairPageResponse']>(
    withQuery(PATH, query),
  );
  return required(response.data);
}

/** 기간·모델 버전에 맞는 검수 대상 쌍의 건수와 수정률(REQ-ADMIN-08). 값이 없는 조건은 보내지 않는다 */
export async function getCorrectionPairStats(
  query: CorrectionPairStatsQuery,
): Promise<CorrectionPairStats> {
  const response = await request<Schemas['ApiResponseCorrectionPairStatsResponse']>(
    withQuery(`${PATH}/stats`, query),
  );
  return required(response.data);
}

/**
 * 쌍 하나와 그 검수 결과. 검수 대상이 아니면 404 `ApiError`다.
 * 사진은 `pair.photoUrl`(S3 presigned URL, 10분 유효)로 읽으며, 유효 시간이 지나면 이 함수로 새 주소를 받는다
 */
export async function getCorrectionPair(photoRecognitionId: number): Promise<CorrectionPairDetail> {
  const response = await request<Schemas['ApiResponseCorrectionPairDetailResponse']>(
    `${PATH}/${photoRecognitionId}`,
  );
  return required(response.data);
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

/**
 * 고른 쌍을 한 번에 승인한다(REQ-ADMIN-06, S15P31E101-317). 한 번에 50건까지이고 넘으면 400 `ApiError`다.
 * 이미 검수했거나 검수 대상이 아닌 쌍은 서버가 건너뛰고 건수만 돌려준다
 */
export async function bulkApproveCorrectionPairs(
  photoRecognitionIds: number[],
): Promise<CorrectionBulkApproveResult> {
  const body: Schemas['CorrectionBulkApproveRequest'] = { photoRecognitionIds };
  const response = await request<Schemas['ApiResponseCorrectionBulkApproveResponse']>(
    `${PATH}/bulk-approve`,
    { method: 'POST', body },
  );
  return required(response.data);
}

export type ModelVersionOverview = Schemas['ModelVersionOverviewResponse'];
export type ModelVersion = Schemas['ModelVersionResponse'];
export type ModelStage = ModelVersion['stage'];
export type ServingModel = NonNullable<ModelVersionOverview['serving']>;

const MODEL_PATH = '/admin/model-versions';

/**
 * 사진 인식 모델의 레지스트리 버전(높은 버전부터)과 인식 서버가 지금 쓰는 모델(REQ-ADMIN-17, S15P31E101-655).
 * 레지스트리에 닿지 못하면 503 `ADMIN_MODEL_REGISTRY_UNAVAILABLE` `ApiError`다. 인식 서버에 닿지 못하면 `serving`만 null이다
 */
export async function listModelVersions(): Promise<ModelVersionOverview> {
  const response = await request<Schemas['ApiResponseModelVersionOverviewResponse']>(MODEL_PATH);
  return required(response.data);
}

/**
 * Staging(승격)이나 Archived(되돌리기) 버전을 Production으로 올린다. 서버가 지금 Production을 보관하고 승인자를 태그로 남긴다.
 * `expectedProductionVersion`은 화면에서 본 Production 버전이고, 서버의 지금 값과 다르면 409 `ADMIN_MODEL_PRODUCTION_CHANGED`다.
 * 인식 서버는 다시 시작해야 새 버전을 쓴다
 */
export async function promoteModelVersion(
  version: string,
  expectedProductionVersion: string | null,
): Promise<ModelVersion> {
  const body: Schemas['ModelPromoteRequest'] = { expectedProductionVersion };
  const response = await request<Schemas['ApiResponseModelVersionResponse']>(
    `${MODEL_PATH}/${encodeURIComponent(version)}/promote`,
    { method: 'POST', body },
  );
  return required(response.data);
}

function withQuery(path: string, query: object): string {
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries(query)) {
    if (value !== undefined && value !== null && value !== '') {
      params.set(key, String(value));
    }
  }
  const search = params.toString();
  return search ? `${path}?${search}` : path;
}

function required<T>(data: T | undefined): T {
  if (data === undefined) {
    throw new Error('응답에 data가 없다');
  }
  return data;
}
