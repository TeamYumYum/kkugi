/*
 * 검수 목록의 URL 쿼리와 필터 값(S15P31E101-205 D2·D3·D7). 필터와 페이지는 URL에 두어 상세에서 돌아와도 남는다.
 */
import type { CorrectionPairQuery } from '../../../api/admin';

export const PAGE_SIZE = 20;

/** 서버가 받는 가장 큰 페이지 번호(S15P31E101-202). 그보다 크면 이 값으로 본다 */
export const MAX_PAGE = 10000;

const DATE_PATTERN = /^\d{4}-\d{2}-\d{2}$/;

/** 수정 여부 필터. URL에 없으면 회원이 고친 쌍만 본다(Q-ADMIN-03) */
export type CorrectedFilter = 'true' | 'false' | 'all';

export type FilterValues = {
  from: string;
  to: string;
  corrected: CorrectedFilter;
  foodName: string;
  modelVersion: string;
  minConfidence: string;
  maxConfidence: string;
};

const TEXT_KEYS = [
  'from',
  'to',
  'foodName',
  'modelVersion',
  'minConfidence',
  'maxConfidence',
] as const;

export function readFilters(params: URLSearchParams): FilterValues {
  const corrected = params.get('corrected');
  const values = {
    corrected: corrected === 'false' || corrected === 'all' ? corrected : 'true',
  } as FilterValues;
  for (const key of TEXT_KEYS) {
    values[key] = params.get(key) ?? '';
  }
  // 날짜 입력란은 형식이 틀린 값을 빈칸으로 보이므로, 보이지 않는 값이 조건에 남지 않게 버린다
  for (const key of ['from', 'to'] as const) {
    if (!DATE_PATTERN.test(values[key])) {
      values[key] = '';
    }
  }
  return values;
}

export function readPage(params: URLSearchParams): number {
  const page = Number(params.get('page'));
  return Number.isInteger(page) && page > 0 ? Math.min(page, MAX_PAGE) : 0;
}

/** 필터 값과 페이지를 URL 쿼리로 만든다. 빈 값과 기본값(회원이 고친 쌍, 첫 페이지)은 적지 않는다 */
export function toSearchParams(values: FilterValues, page: number): URLSearchParams {
  const params = new URLSearchParams();
  for (const key of TEXT_KEYS) {
    const value = values[key].trim();
    if (value) {
      params.set(key, value);
    }
  }
  if (values.corrected !== 'true') {
    params.set('corrected', values.corrected);
  }
  if (page > 0) {
    params.set('page', String(page));
  }
  return params;
}

/** API 조건. 수정 여부 "전체"는 `corrected`를 보내지 않는다 */
export function toQuery(values: FilterValues, page: number): CorrectionPairQuery {
  const number = (text: string) => (text.trim() ? Number(text) : undefined);
  return {
    from: values.from || undefined,
    to: values.to || undefined,
    corrected: values.corrected === 'all' ? undefined : values.corrected === 'true',
    foodName: values.foodName.trim() || undefined,
    modelVersion: values.modelVersion.trim() || undefined,
    minConfidence: number(values.minConfidence),
    maxConfidence: number(values.maxConfidence),
    page,
    size: PAGE_SIZE,
  };
}

/** 요청 전에 막는 잘못된 조건. 문제가 없으면 null이다 */
export function validate(values: FilterValues): string | null {
  if (values.from && values.to && values.from > values.to) {
    return '시작일이 종료일보다 늦어요.';
  }
  const min = values.minConfidence.trim();
  const max = values.maxConfidence.trim();
  for (const text of [min, max]) {
    if (text && !(Number(text) >= 0 && Number(text) <= 1)) {
      return '신뢰도는 0부터 1 사이의 값으로 넣어 주세요.';
    }
  }
  if (min && max && Number(min) > Number(max)) {
    return '최소 신뢰도가 최대 신뢰도보다 커요.';
  }
  if (values.foodName.trim().length > 100) {
    return '음식 이름은 100자까지 넣을 수 있어요.';
  }
  return null;
}
