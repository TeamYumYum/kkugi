/*
 * 검수 현황(REQ-ADMIN-08, S15P31E101-320). 검수 목록 필터 가운데 기간과 모델 버전만 받아 검수 대상 쌍의
 * 대기·승인·반려 건수와 수정률을 보인다. 목록의 수정 여부·음식 이름·신뢰도 조건은 적용하지 않는다.
 *
 * 목록의 불러오는 중·빈 결과 안내(role="status")와 겹치지 않게 이 영역의 안내는 aria-busy와 일반 문단으로 둔다.
 */
import { useEffect, useState } from 'react';
import { getCorrectionPairStats, type CorrectionPairStats } from '../../../api/admin';
import { ApiError } from '../../../api/client';
import { formatPercent } from '../../../utils/format';
import styles from './CorrectionPairListPage.module.css';

type Props = {
  from: string;
  to: string;
  modelVersion: string;
  /** 바뀌면 같은 조건으로 다시 불러온다. 일괄 승인처럼 검수 결과가 바뀐 뒤에 쓴다 */
  reloadKey: number;
};

type Loaded = { key: string } & (
  { status: 'loaded'; stats: CorrectionPairStats } | { status: 'error'; error: unknown }
);

function errorMessage(error: unknown): string {
  if (error instanceof ApiError && error.status === 400) {
    return '조건이 올바르지 않아 검수 현황을 불러오지 못했어요.';
  }
  if (error instanceof ApiError && error.status === 403) {
    return '검수 현황을 볼 권한이 없어요.';
  }
  return '검수 현황을 불러오지 못했어요.';
}

export default function ReviewStats({ from, to, modelVersion, reloadKey }: Props) {
  const [loaded, setLoaded] = useState<Loaded | null>(null);
  const [attempt, setAttempt] = useState(0);
  const version = modelVersion.trim();
  const requestKey = `${from}|${to}|${version}#${reloadKey}#${attempt}`;
  const state = loaded?.key === requestKey ? loaded : null;

  useEffect(() => {
    let cancelled = false;
    getCorrectionPairStats({
      from: from || undefined,
      to: to || undefined,
      modelVersion: version || undefined,
    }).then(
      (stats) => !cancelled && setLoaded({ key: requestKey, status: 'loaded', stats }),
      (error: unknown) => !cancelled && setLoaded({ key: requestKey, status: 'error', error }),
    );
    return () => {
      cancelled = true;
    };
  }, [from, to, version, requestKey]);

  return (
    <section className={styles.card} aria-label="검수 현황" aria-busy={state === null}>
      <h2 className={styles.statsTitle}>검수 현황</h2>
      <p className={styles.summary}>기간과 모델 버전 조건만 적용해요.</p>
      {state === null && <p className={styles.status}>검수 현황을 불러오는 중이에요.</p>}
      {state?.status === 'error' && (
        <div className={styles.error} role="alert">
          <p>{errorMessage(state.error)}</p>
          {!(state.error instanceof ApiError && [400, 403].includes(state.error.status)) && (
            <button type="button" onClick={() => setAttempt((count) => count + 1)}>
              다시 시도
            </button>
          )}
        </div>
      )}
      {state?.status === 'loaded' && <StatsList stats={state.stats} />}
    </section>
  );
}

function StatsList({ stats }: { stats: CorrectionPairStats }) {
  const rate = stats.correctionRate;
  return (
    <>
      <dl className={styles.stats}>
        <div>
          <dt>검수 대기</dt>
          <dd>{stats.pendingCount}건</dd>
        </div>
        <div>
          <dt>승인</dt>
          <dd>{stats.approvedCount}건</dd>
        </div>
        <div>
          <dt>반려</dt>
          <dd>{stats.rejectedCount}건</dd>
        </div>
        <div>
          <dt>전체 쌍</dt>
          <dd>{stats.pairCount}건</dd>
        </div>
        <div>
          <dt>수정률</dt>
          <dd>
            {rate === null
              ? '없음'
              : `${formatPercent(rate)} (${stats.correctedCount} / ${stats.pairCount})`}
          </dd>
        </div>
      </dl>
      {stats.pairCount === 0 && <p className={styles.status}>조건에 맞는 쌍이 없어요.</p>}
    </>
  );
}
