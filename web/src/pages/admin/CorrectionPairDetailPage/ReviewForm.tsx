/*
 * 미검수 쌍의 승인·반려(REQ-ADMIN-05, S15P31E101-206 D2·D3·D6).
 *
 * 반려하려면 사유 네 가지 가운데 하나를 골라야 한다(Q-ADMIN-04). 전송 중에는 버튼을 끄고 ref로도 막아 한 번만 보낸다.
 * 성공·409·404는 상세 화면이 처리하고, 그 밖의 오류는 이 폼에 안내를 보이고 다시 누를 수 있게 둔다.
 */
import { useRef, useState } from 'react';
import {
  reviewCorrectionPair,
  type CorrectionReview,
  type CorrectionReviewRequest,
} from '../../../api/admin';
import { ApiError } from '../../../api/client';
import type { components } from '../../../generated/api';
import { REJECT_REASON_LABEL } from '../../../utils/format';
import styles from './CorrectionPairDetailPage.module.css';

type Decision = CorrectionReviewRequest['decision'];
type RejectReason = NonNullable<CorrectionReviewRequest['rejectReason']>;

const REJECT_REASONS: RejectReason[] = ['PHOTO_UNUSABLE', 'WRONG_VALUE', 'NOT_FOOD', 'OTHER'];

type Props = {
  photoRecognitionId: number;
  /** 서버가 남긴 검수 결과 */
  onReviewed: (review: CorrectionReview) => void;
  /** 다른 관리자가 먼저 검수했다(409 `ADMIN_ALREADY_REVIEWED`) */
  onConflict: () => void;
  /** 검수 대상이 아니게 됐다(404) */
  onGone: () => void;
};

export default function ReviewForm({ photoRecognitionId, onReviewed, onConflict, onGone }: Props) {
  const [reason, setReason] = useState<RejectReason | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  // 같은 틱에 두 번 눌러도 상태가 반영되기 전에 다시 보내지 않게 한다
  const inFlight = useRef(false);

  async function submit(decision: Decision) {
    if (inFlight.current) {
      return;
    }
    if (decision === 'REJECTED' && reason === null) {
      setError('반려 사유를 골라 주세요.');
      return;
    }
    inFlight.current = true;
    setSubmitting(true);
    setError(null);
    try {
      const review = await reviewCorrectionPair(photoRecognitionId, {
        decision,
        rejectReason: decision === 'REJECTED' ? reason : null,
      });
      onReviewed(review);
    } catch (caught) {
      if (
        caught instanceof ApiError &&
        caught.status === 409 &&
        errorCode(caught) === 'ADMIN_ALREADY_REVIEWED'
      ) {
        onConflict();
      } else if (caught instanceof ApiError && caught.status === 404) {
        onGone();
      } else if (caught instanceof ApiError && caught.status === 403) {
        setError('검수할 권한이 없어요.');
      } else {
        setError('판정을 저장하지 못했어요. 다시 시도해 주세요.');
      }
    } finally {
      inFlight.current = false;
      setSubmitting(false);
    }
  }

  return (
    <div className={styles.reviewForm}>
      <p>아직 검수하지 않았어요.</p>
      <fieldset className={styles.reasons} disabled={submitting}>
        <legend>반려 사유</legend>
        {REJECT_REASONS.map((value) => (
          <label key={value}>
            <input
              type="radio"
              name="reject-reason"
              value={value}
              checked={reason === value}
              onChange={() => {
                setReason(value);
                setError(null);
              }}
            />
            <span>{REJECT_REASON_LABEL[value]}</span>
          </label>
        ))}
      </fieldset>
      <div className={styles.actions}>
        <button
          className={styles.approve}
          type="button"
          disabled={submitting}
          onClick={() => void submit('APPROVED')}
        >
          승인
        </button>
        <button type="button" disabled={submitting} onClick={() => void submit('REJECTED')}>
          반려
        </button>
      </div>
      {error && (
        <p className={styles.formError} role="alert">
          {error}
        </p>
      )}
    </div>
  );
}

function errorCode(error: ApiError): string | undefined {
  return (error.body as { error?: components['schemas']['ErrorDetail'] } | undefined)?.error?.code;
}
