/*
 * 검수 목록 화면(`/admin`, REQ-ADMIN-03·07, S15P31E101-205).
 *
 * 아직 검수하지 않은 쌍을 식사한 시각의 최신순으로 20건씩 보인다. 처음에는 회원이 고친 쌍만 보인다(Q-ADMIN-03).
 * 필터와 페이지는 URL 쿼리에 둔다. 회원을 알아볼 정보는 서버가 보내지 않는다(Q-ADMIN-02).
 */
import { useEffect, useState, type FormEvent } from 'react';
import { Link, useLocation, useSearchParams } from 'react-router';
import { listCorrectionPairs, type CorrectionPairPage } from '../../../api/admin';
import { ApiError } from '../../../api/client';
import { path } from '../../../routes/paths';
import { formatDateTime, formatPercent, MEAL_TYPE_LABEL } from '../../../utils/format';
import styles from './CorrectionPairListPage.module.css';
import {
  PAGE_SIZE,
  readFilters,
  readPage,
  toQuery,
  toSearchParams,
  validate,
  type FilterValues,
} from './filters';

type LoadState =
  | { status: 'loading' }
  | { status: 'loaded'; page: CorrectionPairPage }
  | { status: 'error'; error: unknown };

/** 받은 결과와 그 요청의 키. 키가 지금 조건과 다르면 아직 불러오는 중이다 */
type Loaded = { key: string } & (
  { status: 'loaded'; page: CorrectionPairPage } | { status: 'error'; error: unknown }
);

function errorMessage(error: unknown): string {
  if (error instanceof ApiError && error.status === 400) {
    return '조건이 올바르지 않아요. 필터를 확인해 주세요.';
  }
  if (error instanceof ApiError && error.status === 403) {
    return '검수 목록을 볼 권한이 없어요.';
  }
  return '검수 목록을 불러오지 못했어요.';
}

export default function CorrectionPairListPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const location = useLocation();
  const filters = readFilters(searchParams);
  const page = readPage(searchParams);
  const invalid = validate(filters);
  const [loaded, setLoaded] = useState<Loaded | null>(null);
  const [attempt, setAttempt] = useState(0);
  const queryKey = searchParams.toString();
  const requestKey = `${queryKey}#${attempt}`;
  const state: LoadState = loaded?.key === requestKey ? loaded : { status: 'loading' };
  // 다시 불러오는 동안 앞의 결과를 그대로 두어 표와 페이지 버튼, 키보드 초점이 사라지지 않게 한다
  const previous = loaded?.status === 'loaded' ? loaded.page : null;

  useEffect(() => {
    if (invalid) {
      return;
    }
    let cancelled = false;
    // 조건은 URL 쿼리 문자열로만 바뀐다
    const params = new URLSearchParams(queryKey);
    listCorrectionPairs(toQuery(readFilters(params), readPage(params))).then(
      (page) => !cancelled && setLoaded({ key: requestKey, status: 'loaded', page }),
      (error: unknown) => !cancelled && setLoaded({ key: requestKey, status: 'error', error }),
    );
    return () => {
      cancelled = true;
    };
  }, [queryKey, requestKey, invalid]);

  function applyFilters(values: FilterValues) {
    setSearchParams(toSearchParams(values, 0));
  }

  function goToPage(next: number) {
    setSearchParams(toSearchParams(filters, next));
  }

  return (
    <main className={styles.page}>
      <h1 className={styles.title}>검수 목록</h1>
      <FilterForm initial={filters} initialKey={queryKey} onApply={applyFilters} />
      {invalid ? (
        <p className={styles.error} role="alert">
          {invalid}
        </p>
      ) : (
        <Results
          state={state}
          previous={previous}
          page={page}
          listSearch={location.search}
          onPage={goToPage}
          onRetry={() => setAttempt((count) => count + 1)}
        />
      )}
    </main>
  );
}

type FilterFormProps = {
  initial: FilterValues;
  /** URL 쿼리. 뒤로 가기처럼 바깥에서 바뀌면 입력란을 그 조건으로 다시 채운다 */
  initialKey: string;
  onApply: (values: FilterValues) => void;
};

function FilterForm({ initial, initialKey, onApply }: FilterFormProps) {
  const [values, setValues] = useState(initial);
  const [syncedKey, setSyncedKey] = useState(initialKey);
  const [error, setError] = useState<string | null>(null);

  // 폼을 다시 만들지 않고 값만 바꿔 적용 버튼의 초점을 지킨다
  if (syncedKey !== initialKey) {
    setSyncedKey(initialKey);
    setValues(initial);
    setError(null);
  }

  function update<K extends keyof FilterValues>(key: K, value: FilterValues[K]) {
    setValues((current) => ({ ...current, [key]: value }));
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const message = validate(values);
    setError(message);
    if (!message) {
      onApply(values);
    }
  }

  return (
    <form className={styles.filters} onSubmit={handleSubmit} aria-label="검수 목록 필터" noValidate>
      <label className={styles.field}>
        시작일
        <input type="date" value={values.from} onChange={(e) => update('from', e.target.value)} />
      </label>
      <label className={styles.field}>
        종료일
        <input type="date" value={values.to} onChange={(e) => update('to', e.target.value)} />
      </label>
      <label className={styles.field}>
        수정 여부
        <select
          value={values.corrected}
          onChange={(e) => update('corrected', e.target.value as FilterValues['corrected'])}
        >
          <option value="true">회원이 고친 쌍</option>
          <option value="false">고치지 않은 쌍</option>
          <option value="all">전체</option>
        </select>
      </label>
      <label className={styles.field}>
        음식 이름
        <input value={values.foodName} onChange={(e) => update('foodName', e.target.value)} />
      </label>
      <label className={styles.field}>
        모델 버전
        <input
          value={values.modelVersion}
          onChange={(e) => update('modelVersion', e.target.value)}
        />
      </label>
      <label className={styles.field}>
        최소 신뢰도
        <input
          inputMode="decimal"
          placeholder="0~1"
          value={values.minConfidence}
          onChange={(e) => update('minConfidence', e.target.value)}
        />
      </label>
      <label className={styles.field}>
        최대 신뢰도
        <input
          inputMode="decimal"
          placeholder="0~1"
          value={values.maxConfidence}
          onChange={(e) => update('maxConfidence', e.target.value)}
        />
      </label>
      <button className={styles.apply} type="submit">
        적용
      </button>
      {error && (
        <p className={styles.error} role="alert">
          {error}
        </p>
      )}
    </form>
  );
}

type ResultsProps = {
  state: LoadState;
  previous: CorrectionPairPage | null;
  page: number;
  listSearch: string;
  onPage: (page: number) => void;
  onRetry: () => void;
};

function Results({ state, previous, page, listSearch, onPage, onRetry }: ResultsProps) {
  if (state.status === 'loading') {
    const loadingNotice = (
      <p className={styles.status} role="status">
        검수 목록을 불러오는 중이에요.
      </p>
    );
    if (!previous || previous.items.length === 0) {
      return loadingNotice;
    }
    return (
      <>
        {loadingNotice}
        <PairTable data={previous} page={page} listSearch={listSearch} onPage={onPage} busy />
      </>
    );
  }
  // 불러오는 중과 같은 구조(안내 자리, 표 자리)로 두어 React가 표를 다시 만들지 않게 한다
  if (state.status === 'error') {
    const retryable = !(state.error instanceof ApiError && [400, 403].includes(state.error.status));
    return (
      <div className={`${styles.card} ${styles.error}`} role="alert">
        <p>{errorMessage(state.error)}</p>
        {retryable && (
          <button type="button" onClick={onRetry}>
            다시 시도
          </button>
        )}
      </div>
    );
  }

  const { items, totalElements } = state.page;
  if (items.length === 0 && totalElements > 0) {
    // 다른 관리자가 검수해 뒤 페이지가 비었거나, 주소의 페이지가 범위를 넘었다
    return (
      <div className={styles.card} role="status">
        <p className={styles.status}>이 페이지에는 검수 대상이 없어요.</p>
        <button type="button" onClick={() => onPage(0)}>
          첫 페이지로
        </button>
      </div>
    );
  }
  if (items.length === 0) {
    return (
      <p className={`${styles.card} ${styles.status}`} role="status">
        조건에 맞는 검수 대상이 없어요.
      </p>
    );
  }

  return (
    <>
      {null}
      <PairTable data={state.page} page={page} listSearch={listSearch} onPage={onPage} />
    </>
  );
}

type PairTableProps = {
  data: CorrectionPairPage;
  page: number;
  listSearch: string;
  onPage: (page: number) => void;
  /** 다음 결과를 불러오는 중이다 */
  busy?: boolean;
};

function PairTable({ data, page, listSearch, onPage, busy = false }: PairTableProps) {
  const { items, totalElements } = data;
  const totalPages = Math.max(1, Math.ceil(totalElements / PAGE_SIZE));

  return (
    <section className={styles.card} aria-label="검수 대상" aria-busy={busy}>
      <p className={styles.summary}>전체 {totalElements}건</p>
      <div className={styles.tableWrap}>
        <table className={styles.table}>
          <caption className={styles.caption}>검수 대상 목록</caption>
          <thead>
            <tr>
              <th scope="col">식사 시각</th>
              <th scope="col">끼니</th>
              <th scope="col">1순위 예측</th>
              <th scope="col">회원이 저장한 음식</th>
              <th scope="col">수정 여부</th>
              <th scope="col">모델 버전</th>
              <th scope="col">상세</th>
            </tr>
          </thead>
          <tbody>
            {items.map((pair) => {
              const top = pair.candidates.find((candidate) => candidate.rank === 1);
              return (
                <tr key={pair.photoRecognitionId}>
                  <td>
                    {formatDateTime(pair.eatenAt)}
                    {pair.deleted && (
                      <>
                        {' '}
                        <span className={styles.badge}>지운 식사</span>
                      </>
                    )}
                  </td>
                  <td>{MEAL_TYPE_LABEL[pair.mealType] ?? pair.mealType}</td>
                  <td>{top ? `${top.foodName} ${formatPercent(top.confidence)}` : '없음'}</td>
                  <td>{pair.items.map((item) => item.foodName).join(', ')}</td>
                  <td>
                    <span
                      className={
                        pair.corrected ? `${styles.chip} ${styles.chipCorrected}` : styles.chip
                      }
                    >
                      {pair.corrected ? '고침' : '그대로'}
                    </span>
                  </td>
                  <td>{pair.model.version}</td>
                  <td>
                    <Link
                      className={styles.viewLink}
                      to={path.correctionPair(pair.photoRecognitionId)}
                      state={{ listSearch }}
                      aria-label={`보기: ${formatDateTime(pair.eatenAt)} 식사, 사진 인식 ${pair.photoRecognitionId}`}
                    >
                      보기
                    </Link>
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
      <nav className={styles.pager} aria-label="페이지">
        <button type="button" onClick={() => onPage(page - 1)} disabled={page <= 0}>
          이전
        </button>
        <span>
          {page + 1} / {totalPages} 페이지
        </span>
        <button type="button" onClick={() => onPage(page + 1)} disabled={page + 1 >= totalPages}>
          다음
        </button>
      </nav>
    </section>
  );
}
