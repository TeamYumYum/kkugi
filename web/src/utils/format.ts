/*
 * 화면 표시용 형식과 이름표(S15P31E101-205). 서버 시각은 오프셋이 있는 ISO-8601이고, 화면은 한국 시간으로 보인다(API 규약 3장).
 */

const SEOUL_DATE_TIME = new Intl.DateTimeFormat('sv-SE', {
  timeZone: 'Asia/Seoul',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
});

/** `2021-01-15T19:00:00+09:00` → `2021-01-15 19:00`(한국 시간) */
export function formatDateTime(iso: string): string {
  const date = new Date(iso);
  return Number.isNaN(date.getTime()) ? iso : SEOUL_DATE_TIME.format(date);
}

/** 0~1 신뢰도를 정수 백분율로 보인다. `0.876` → `88%` */
export function formatPercent(ratio: number): string {
  return `${Math.round(ratio * 100)}%`;
}

export const MEAL_TYPE_LABEL: Record<string, string> = {
  BREAKFAST: '아침',
  LUNCH: '점심',
  DINNER: '저녁',
  SNACK: '간식',
};

export const DECISION_LABEL: Record<string, string> = {
  APPROVED: '승인',
  REJECTED: '반려',
};

export const REJECT_REASON_LABEL: Record<string, string> = {
  PHOTO_UNUSABLE: '사진 불량',
  WRONG_VALUE: '확정값 오류',
  NOT_FOOD: '음식 아님',
  OTHER: '기타',
};
