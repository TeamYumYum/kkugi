/*
 * 검수 상세 화면(`/admin/correction-pairs/:photoRecognitionId`, REQ-ADMIN-02·04·16, S15P31E101-205).
 *
 * 사진, 모델의 예측(후보·신뢰도·모델 이름과 버전), 회원이 저장한 값, 식사 시각과 검수 결과를 함께 보인다.
 * 회원이 지운 식사의 쌍도 볼 수 있다(REQ-NF-09). 미검수 쌍은 승인·반려할 수 있다(REQ-ADMIN-05, S15P31E101-206).
 * 판정이 성공하면 응답으로 상세를 바꾸고, 다른 관리자가 먼저 검수했으면(409) 안내하고 다시 불러온다(S15P31E101-206 D4·D5).
 */
import { useEffect, useRef, useState, type ReactNode } from 'react';
import { Link, useLocation, useParams } from 'react-router';
import {
  getCorrectionPair,
  type CorrectionPairDetail,
  type CorrectionReview,
} from '../../../api/admin';
import { ApiError } from '../../../api/client';
import { path } from '../../../routes/paths';
import {
  DECISION_LABEL,
  formatDateTime,
  formatPercent,
  MEAL_TYPE_LABEL,
  REJECT_REASON_LABEL,
} from '../../../utils/format';
import styles from './CorrectionPairDetailPage.module.css';
import PairPhoto from './PairPhoto';
import ReviewForm from './ReviewForm';

type LoadState =
  | { status: 'loading' }
  | { status: 'loaded'; detail: CorrectionPairDetail }
  | { status: 'error'; error: unknown };

/** 받은 결과와 그 요청의 키. 키가 지금 쌍·시도와 다르면 아직 불러오는 중이다 */
type Loaded = { key: string } & (
  { status: 'loaded'; detail: CorrectionPairDetail } | { status: 'error'; error: unknown }
);

/** 판정 뒤의 안내. 그 쌍의 화면에서만 보인다 */
type Notice = { id: number; role: 'status' | 'alert'; text: string };

function parseId(raw: string | undefined): number | null {
  const id = Number(raw);
  return Number.isSafeInteger(id) && id > 0 ? id : null;
}

export default function CorrectionPairDetailPage() {
  const params = useParams();
  const location = useLocation();
  const id = parseId(params.photoRecognitionId);
  const listSearch = (location.state as { listSearch?: string } | null)?.listSearch ?? '';
  const [loaded, setLoaded] = useState<Loaded | null>(null);
  const [attempt, setAttempt] = useState(0);
  const requestKey = `${id}#${attempt}`;
  const state: LoadState = loaded?.key === requestKey ? loaded : { status: 'loading' };
  const [notice, setNotice] = useState<Notice | null>(null);
  const noticeRef = useRef<HTMLParagraphElement>(null);
  const shownNotice = notice !== null && notice.id === id ? notice : null;

  // 판정하면 버튼이 사라지므로 초점을 안내로 옮긴다
  useEffect(() => {
    noticeRef.current?.focus();
  }, [notice]);

  useEffect(() => {
    if (id === null) {
      return;
    }
    let cancelled = false;
    getCorrectionPair(id).then(
      (detail) => !cancelled && setLoaded({ key: requestKey, status: 'loaded', detail }),
      (error: unknown) => !cancelled && setLoaded({ key: requestKey, status: 'error', error }),
    );
    return () => {
      cancelled = true;
    };
  }, [id, requestKey]);

  function handleReviewed(review: CorrectionReview) {
    if (id === null || loaded?.key !== requestKey || loaded.status !== 'loaded') {
      return;
    }
    setLoaded({ ...loaded, detail: { ...loaded.detail, review } });
    setNotice({
      id,
      role: 'status',
      text: review.decision === 'APPROVED' ? '승인했어요.' : '반려했어요.',
    });
  }

  function handleConflict() {
    if (id === null) {
      return;
    }
    setNotice({ id, role: 'alert', text: '이미 검수한 쌍이에요. 검수 결과를 다시 불러와요.' });
    setAttempt((count) => count + 1);
  }

  const backLink = (
    <Link className={styles.back} to={`${path.adminHome()}${listSearch}`}>
      검수 목록으로
    </Link>
  );

  if (id === null || (state.status === 'error' && isNotFound(state.error))) {
    return (
      <main className={styles.page}>
        {backLink}
        <h1 className={styles.title}>검수 상세</h1>
        <p role="alert">검수 대상이 아니에요. 목록에서 다시 골라 주세요.</p>
      </main>
    );
  }

  return (
    <main className={styles.page}>
      {backLink}
      <h1 className={styles.title}>검수 상세</h1>
      {shownNotice && (
        <p ref={noticeRef} role={shownNotice.role} tabIndex={-1} className={styles.notice}>
          {shownNotice.text}
        </p>
      )}
      {state.status === 'loading' && (
        <p className={styles.status} role="status">
          검수 상세를 불러오는 중이에요.
        </p>
      )}
      {state.status === 'error' && (
        <div className={styles.card} role="alert">
          <p>
            {state.error instanceof ApiError && state.error.status === 403
              ? '검수 상세를 볼 권한이 없어요.'
              : '검수 상세를 불러오지 못했어요.'}
          </p>
          {!(state.error instanceof ApiError && state.error.status === 403) && (
            <button type="button" onClick={() => setAttempt((count) => count + 1)}>
              다시 시도
            </button>
          )}
        </div>
      )}
      {state.status === 'loaded' && (
        <DetailBody
          detail={state.detail}
          reviewForm={
            <ReviewForm
              photoRecognitionId={state.detail.pair.photoRecognitionId}
              onReviewed={handleReviewed}
              onConflict={handleConflict}
              onGone={() => setAttempt((count) => count + 1)}
            />
          }
        />
      )}
    </main>
  );
}

function isNotFound(error: unknown): boolean {
  return error instanceof ApiError && error.status === 404;
}

function DetailBody({
  detail,
  reviewForm,
}: {
  detail: CorrectionPairDetail;
  /** 미검수일 때 검수 결과 자리에 보인다 */
  reviewForm: ReactNode;
}) {
  const { pair, review } = detail;
  // 옛 후보를 영역별 1순위로 옮긴 쌍(S15P31E101-660 Q4 안 B)처럼 영역이 여럿이면 영역 번호를 함께 보인다
  const multiRegion = new Set(pair.candidates.map((candidate) => candidate.regionNo)).size > 1;
  const candidateLabel = (regionNo: number, rank: number) =>
    multiRegion ? `영역 ${regionNo} · ${rank}순위` : `${rank}순위`;

  return (
    <div className={styles.body}>
      <section className={`${styles.card} ${styles.photoSection}`} aria-labelledby="pair-photo">
        <h2 id="pair-photo">사진</h2>
        <PairPhoto
          key={`${pair.photoRecognitionId}:${pair.photoUrl ?? ''}`}
          photoUrl={pair.photoUrl}
          onRefresh={() =>
            getCorrectionPair(pair.photoRecognitionId).then((fresh) => fresh.pair.photoUrl)
          }
        />
      </section>

      <section className={styles.card} aria-labelledby="pair-meal">
        <h2 id="pair-meal">식사</h2>
        <dl className={styles.facts}>
          <dt>식사 시각</dt>
          <dd>{formatDateTime(pair.eatenAt)}</dd>
          <dt>끼니</dt>
          <dd>{MEAL_TYPE_LABEL[pair.mealType] ?? pair.mealType}</dd>
          <dt>수정 여부</dt>
          <dd>{pair.corrected ? '회원이 고침' : '회원이 그대로 저장'}</dd>
        </dl>
        {pair.deleted && <p className={styles.notice}>회원이 지운 식사예요.</p>}
      </section>

      <section className={styles.card} aria-labelledby="pair-prediction">
        <h2 id="pair-prediction">모델의 예측</h2>
        <dl className={styles.facts}>
          <dt>모델</dt>
          <dd>
            {pair.model.name} {pair.model.version}
          </dd>
          <dt>인식 시각</dt>
          <dd>{formatDateTime(pair.recognizedAt)}</dd>
        </dl>
        <table className={styles.table}>
          <caption>예측 후보</caption>
          <thead>
            <tr>
              <th scope="col">순위</th>
              <th scope="col">음식</th>
              <th scope="col">양(g)</th>
              <th scope="col">신뢰도</th>
            </tr>
          </thead>
          <tbody>
            {pair.candidates.map((candidate) => (
              <tr key={`${candidate.regionNo}-${candidate.rank}`}>
                <td>
                  {multiRegion
                    ? candidateLabel(candidate.regionNo, candidate.rank)
                    : candidate.rank}
                </td>
                <td>{candidate.foodName}</td>
                <td>{candidate.grams}</td>
                <td>{formatPercent(candidate.confidence)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </section>

      <section className={styles.card} aria-labelledby="pair-saved">
        <h2 id="pair-saved">회원이 저장한 값</h2>
        <table className={styles.table}>
          <caption>저장한 음식</caption>
          <thead>
            <tr>
              <th scope="col">음식</th>
              <th scope="col">양(g)</th>
              <th scope="col">고른 후보</th>
            </tr>
          </thead>
          <tbody>
            {pair.items.map((item, index) => (
              <tr key={`${item.foodName}-${index}`}>
                <td>{item.foodName}</td>
                <td>{item.grams}</td>
                <td>
                  {item.candidateRegionNo === null || item.candidateRank === null
                    ? '직접 입력'
                    : candidateLabel(item.candidateRegionNo, item.candidateRank)}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </section>

      <section className={styles.card} aria-labelledby="pair-review">
        <h2 id="pair-review">검수 결과</h2>
        {review ? (
          <dl className={styles.facts}>
            <dt>판정</dt>
            <dd>{DECISION_LABEL[review.decision] ?? review.decision}</dd>
            {review.rejectReason && (
              <>
                <dt>반려 사유</dt>
                <dd>{REJECT_REASON_LABEL[review.rejectReason] ?? review.rejectReason}</dd>
              </>
            )}
            <dt>검수 시각</dt>
            <dd>{formatDateTime(review.reviewedAt)}</dd>
          </dl>
        ) : (
          reviewForm
        )}
      </section>
    </div>
  );
}
