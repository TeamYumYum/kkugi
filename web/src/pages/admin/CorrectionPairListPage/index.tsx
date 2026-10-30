/*
 * 검수 목록 화면(`/admin`, REQ-ADMIN-03·07, S15P31E101-205).
 *
 * 아직 검수하지 않은 쌍을 식사한 시각의 최신순으로 20건씩 보인다. 처음에는 회원이 고친 쌍만 보인다(Q-ADMIN-03).
 * 필터와 페이지는 URL 쿼리에 둔다. 회원을 알아볼 정보는 서버가 보내지 않는다(Q-ADMIN-02).
 *
 * 여러 쌍을 골라 한 번에 승인한다(REQ-ADMIN-06, S15P31E101-317). 선택은 페이지를 넘겨도 남고, 필터를 적용하거나
 * 승인을 마치면 비운다. 한 번에 50건까지다(Q-ADMIN-06).
 */
import { useEffect, useState, type FormEvent } from 'react';
import { Link, useLocation, useSearchParams } from 'react-router';
import {
  BULK_APPROVE_LIMIT,
  bulkApproveCorrectionPairs,
  listCorrectionPairs,
  type CorrectionBulkApproveResult,
  type CorrectionPairPage,
} from '../../../api/admin';
import { ApiError } from '../../../api/client';
import { path } from '../../../routes/paths';
import { formatDateTime, formatPercent, MEAL_TYPE_LABEL } from '../../../utils/format';
import styles from './CorrectionPairListPage.module.css';
import ReviewStats from './ReviewStats';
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

const LIMIT_MESSAGE = `한 번에 ${BULK_APPROVE_LIMIT}건까지 승인할 수 있어요. 선택을 줄여 주세요.`;

type Notice = { role: 'status' | 'alert'; text: string };

/** 고른 쌍과 고를 때의 필터 조건 */
type Selection = { key: string; ids: ReadonlySet<number> };

const NONE: ReadonlySet<number> = new Set();

function approvedNotice({ approvedCount, skippedCount }: CorrectionBulkApproveResult): Notice {
  const skipped =
    skippedCount > 0 ? ` 이미 검수했거나 검수 대상이 아닌 ${skippedCount}건은 건너뛰었어요.` : '';
  return { role: 'status', text: `${approvedCount}건을 승인했어요.${skipped}` };
}

function approveErrorNotice(error: unknown): Notice {
  if (error instanceof ApiError && error.status === 400) {
    return { role: 'alert', text: LIMIT_MESSAGE };
  }
  if (error instanceof ApiError && error.status === 403) {
    return { role: 'alert', text: '승인할 권한이 없어요.' };
  }
  return { role: 'alert', text: '승인하지 못했어요. 목록을 확인하고 다시 시도해 주세요.' };
}

export default function CorrectionPairListPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const location = useLocation();
  const filters = readFilters(searchParams);
  const page = readPage(searchParams);
  const invalid = validate(filters);
  const [loaded, setLoaded] = useState<Loaded | null>(null);
  const [attempt, setAttempt] = useState(0);
  // 선택은 그때의 필터 조건에 묶는다. 뒤로 가기처럼 주소만 바뀌어도 조건이 달라지면 선택은 비어 있다
  const filterKey = toSearchParams(filters, 0).toString();
  const [selection, setSelection] = useState<Selection>(() => ({ key: filterKey, ids: NONE }));
  const selected = selection.key === filterKey ? selection.ids : NONE;
  const [sending, setSending] = useState(false);
  const [notice, setNotice] = useState<Notice | null>(null);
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

  function toggle(ids: number[], checked: boolean) {
    setSelection((current) => {
      const next = new Set(current.key === filterKey ? current.ids : NONE);
      for (const id of ids) {
        if (checked) {
          next.add(id);
        } else {
          next.delete(id);
        }
      }
      return { key: filterKey, ids: next };
    });
  }

  function approve() {
    if (sending || selected.size === 0 || selected.size > BULK_APPROVE_LIMIT) {
      return;
    }
    setSending(true);
    setNotice(null);
    const sent = [...selected];
    bulkApproveCorrectionPairs(sent)
      .then(
        (result) => {
          // 보내는 동안 새로 고른 쌍은 남긴다
          setSelection((current) => {
            const next = new Set(current.ids);
            sent.forEach((id) => next.delete(id));
            return { key: current.key, ids: next };
          });
          setNotice(approvedNotice(result));
        },
        (error: unknown) => setNotice(approveErrorNotice(error)),
      )
      .finally(() => {
        setSending(false);
        // 실패해도 일부는 승인되었을 수 있으므로 목록을 다시 불러온다
        setAttempt((count) => count + 1);
      });
  }

  return (
    <main className={styles.page}>
      <h1 className={styles.title}>검수 목록</h1>
      {/* 현황은 기간과 모델 버전만 쓰므로 기간이 뒤집혔을 때만 요청하지 않는다 */}
      {!(filters.from && filters.to && filters.from > filters.to) && (
        <ReviewStats
          from={filters.from}
          to={filters.to}
          modelVersion={filters.modelVersion}
          reloadKey={attempt}
        />
      )}
      <FilterForm initial={filters} initialKey={queryKey} onApply={applyFilters} />
      {invalid ? (
        <p className={styles.error} role="alert">
          {invalid}
        </p>
      ) : (
        <>
          <BulkApproveBar
            count={selected.size}
            sending={sending}
            notice={notice}
            onApprove={approve}
          />
          <Results
            state={state}
            previous={previous}
            page={page}
            listSearch={location.search}
            selected={selected}
            onToggle={toggle}
            onPage={goToPage}
            onRetry={() => setAttempt((count) => count + 1)}
          />
        </>
      )}
    </main>
  );
}

type BulkApproveBarProps = {
  count: number;
  sending: boolean;
  notice: Notice | null;
  onApprove: () => void;
};

function BulkApproveBar({ count, sending, notice, onApprove }: BulkApproveBarProps) {
  const overLimit = count > BULK_APPROVE_LIMIT;
  return (
    <section className={styles.bulk} aria-label="일괄 승인">
      <button
        className={styles.apply}
        type="button"
        onClick={onApprove}
        disabled={sending || count === 0 || overLimit}
      >
        {sending ? '승인하는 중…' : `선택한 ${count}건 승인`}
      </button>
      {overLimit && (
        <p className={styles.error} role="alert">
          {LIMIT_MESSAGE}
        </p>
      )}
      {notice && (
        <p className={notice.role === 'alert' ? styles.error : styles.status} role={notice.role}>
          {notice.text}
        </p>
      )}
    </section>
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
  selected: ReadonlySet<number>;
  onToggle: (ids: number[], checked: boolean) => void;
  onPage: (page: number) => void;
  onRetry: () => void;
};

function Results({
  state,
  previous,
  page,
  listSearch,
  selected,
  onToggle,
  onPage,
  onRetry,
}: ResultsProps) {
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
        <PairTable
          data={previous}
          page={page}
          listSearch={listSearch}
          selected={selected}
          onToggle={onToggle}
          onPage={onPage}
          busy
        />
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
      <PairTable
        data={state.page}
        page={page}
        listSearch={listSearch}
        selected={selected}
        onToggle={onToggle}
        onPage={onPage}
      />
    </>
  );
}

type PairTableProps = {
  data: CorrectionPairPage;
  page: number;
  listSearch: string;
  selected: ReadonlySet<number>;
  onToggle: (ids: number[], checked: boolean) => void;
  onPage: (page: number) => void;
  /** 다음 결과를 불러오는 중이다 */
  busy?: boolean;
};

function PairTable({
  data,
  page,
  listSearch,
  selected,
  onToggle,
  onPage,
  busy = false,
}: PairTableProps) {
  const { items, totalElements } = data;
  const totalPages = Math.max(1, Math.ceil(totalElements / PAGE_SIZE));
  const pageIds = items.map((pair) => pair.photoRecognitionId);
  const allSelected = pageIds.length > 0 && pageIds.every((id) => selected.has(id));

  return (
    <section className={styles.card} aria-label="검수 대상" aria-busy={busy}>
      <p className={styles.summary}>전체 {totalElements}건</p>
      <div className={styles.tableWrap}>
        <table className={styles.table}>
          <caption className={styles.caption}>검수 대상 목록</caption>
          <thead>
            <tr>
              <th scope="col">
                <input
                  type="checkbox"
                  aria-label="이 페이지 전체 선택"
                  checked={allSelected}
                  onChange={(e) => onToggle(pageIds, e.target.checked)}
                />
              </th>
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
                    <input
                      type="checkbox"
                      aria-label={`선택: ${formatDateTime(pair.eatenAt)} 식사, 사진 인식 ${pair.photoRecognitionId}`}
                      checked={selected.has(pair.photoRecognitionId)}
                      onChange={(e) => onToggle([pair.photoRecognitionId], e.target.checked)}
                    />
                  </td>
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
