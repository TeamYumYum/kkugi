/*
 * 모델 버전 화면(`/admin/models`, REQ-ADMIN-13·17, S15P31E101-655). 관리자 웹의 세 번째 화면이다(Q-ADMIN-01).
 *
 * 사진 인식 모델의 레지스트리 버전을 높은 버전부터 보이고, 버전마다 근거 태그를 펼쳐 본다.
 * Staging 버전은 "승격", Archived 버전은 "되돌리기"로 Production에 올린다. 둘 다 확인을 거치고, 서버가 지금
 * Production을 보관한다. 화면이 본 Production 버전을 함께 보내므로 다른 관리자가 먼저 바꿨으면 아무것도 바뀌지 않는다.
 *
 * 인식 서버는 다시 시작할 때만 모델을 받는다. 그래서 Production 버전과 인식 서버가 쓰는 버전이 다르면 재시작 안내를 보인다.
 * 재시작은 이 화면에서 하지 않는다(ml/registry/README.md "교체와 되돌리기").
 */
import { useEffect, useRef, useState } from 'react';
import {
  listModelVersions,
  promoteModelVersion,
  type ModelStage,
  type ModelVersion,
  type ModelVersionOverview,
  type ServingModel,
} from '../../../api/admin';
import { ApiError } from '../../../api/client';
import type { components } from '../../../generated/api';
import { formatDateTime } from '../../../utils/format';
import styles from './ModelVersionsPage.module.css';

const STAGE_LABEL: Record<ModelStage, string> = {
  PRODUCTION: 'Production',
  STAGING: 'Staging',
  ARCHIVED: 'Archived',
  NONE: '후보 아님',
};

type LoadState =
  | { status: 'loading' }
  | { status: 'loaded'; overview: ModelVersionOverview }
  | { status: 'error' };

type Notice = { role: 'status' | 'alert'; text: string };

/** 올릴 버전과 그때 화면이 본 Production 버전 */
type Pending = { version: ModelVersion; expectedProduction: string | null };

/** 로더처럼 Production 가운데 가장 높은 버전 */
function currentProduction(versions: ModelVersion[]): string | null {
  const numbers = versions
    .filter((version) => version.stage === 'PRODUCTION')
    .map((version) => Number(version.version));
  return numbers.length > 0 ? String(Math.max(...numbers)) : null;
}

function actionLabel(stage: ModelStage): string | null {
  if (stage === 'STAGING') {
    return '승격';
  }
  if (stage === 'ARCHIVED') {
    return '되돌리기';
  }
  return null;
}

function errorCode(error: unknown): string | undefined {
  if (!(error instanceof ApiError)) {
    return undefined;
  }
  return (error.body as { error?: components['schemas']['ErrorDetail'] } | undefined)?.error?.code;
}

function promoteErrorNotice(error: unknown): Notice {
  const code = errorCode(error);
  if (code === 'ADMIN_MODEL_PRODUCTION_CHANGED') {
    return {
      role: 'alert',
      text: '다른 관리자가 먼저 Production을 바꿨어요. 최신 목록을 확인하고 다시 골라 주세요.',
    };
  }
  if (code === 'ADMIN_MODEL_VERSION_NOT_PROMOTABLE') {
    return {
      role: 'alert',
      text: '이 버전은 지금 Production으로 올릴 수 없어요. 목록을 확인해 주세요.',
    };
  }
  if (error instanceof ApiError && error.status === 403) {
    return { role: 'alert', text: '모델을 바꿀 권한이 없어요.' };
  }
  // 응답을 받지 못했어도 레지스트리에는 반영됐을 수 있다. 다시 불러온 목록에서 확인하게 한다
  return {
    role: 'alert',
    text: '모델을 바꿨는지 확인하지 못했어요. 다시 불러온 목록에서 상태를 확인해 주세요.',
  };
}

export default function ModelVersionsPage() {
  const [state, setState] = useState<LoadState>({ status: 'loading' });
  const [attempt, setAttempt] = useState(0);
  const [pending, setPending] = useState<Pending | null>(null);
  const [sending, setSending] = useState(false);
  const [notice, setNotice] = useState<Notice | null>(null);

  useEffect(() => {
    let cancelled = false;
    listModelVersions().then(
      (overview) => !cancelled && setState({ status: 'loaded', overview }),
      () => !cancelled && setState({ status: 'error' }),
    );
    return () => {
      cancelled = true;
    };
  }, [attempt]);

  function reload() {
    setAttempt((count) => count + 1);
  }

  function confirm() {
    if (!pending || sending) {
      return;
    }
    const { version, expectedProduction } = pending;
    const label = actionLabel(version.stage);
    setSending(true);
    setNotice(null);
    promoteModelVersion(version.version, expectedProduction)
      .then(
        () =>
          setNotice({
            role: 'status',
            text: `v${version.version}을 Production으로 ${label === '되돌리기' ? '되돌렸어요' : '올렸어요'}. 인식 서버를 다시 시작해야 사진 인식에 쓰여요.`,
          }),
        (error: unknown) => setNotice(promoteErrorNotice(error)),
      )
      .finally(() => {
        setSending(false);
        setPending(null);
        // 실패해도 다른 관리자가 바꿨을 수 있으므로 다시 불러온다
        reload();
      });
  }

  return (
    <main className={styles.page}>
      <h1 className={styles.title}>모델 버전</h1>
      {notice && (
        <p className={notice.role === 'alert' ? styles.error : styles.notice} role={notice.role}>
          {notice.text}
        </p>
      )}
      {state.status === 'loading' && (
        <p className={styles.status} role="status">
          모델 정보를 불러오는 중이에요.
        </p>
      )}
      {state.status === 'error' && (
        <div className={styles.error} role="alert">
          <p>모델 정보를 불러올 수 없어요. 잠시 뒤 다시 시도해 주세요.</p>
          <button type="button" onClick={reload}>
            다시 시도
          </button>
        </div>
      )}
      {state.status === 'loaded' && (
        <Overview
          overview={state.overview}
          pending={pending}
          sending={sending}
          onChoose={(version) =>
            setPending({
              version,
              expectedProduction: currentProduction(state.overview.versions),
            })
          }
          onCancel={() => setPending(null)}
          onConfirm={confirm}
        />
      )}
    </main>
  );
}

type OverviewProps = {
  overview: ModelVersionOverview;
  pending: Pending | null;
  sending: boolean;
  onChoose: (version: ModelVersion) => void;
  onCancel: () => void;
  onConfirm: () => void;
};

function Overview({ overview, pending, sending, onChoose, onCancel, onConfirm }: OverviewProps) {
  const production = currentProduction(overview.versions);
  return (
    <>
      <ServingSummary
        modelName={overview.modelName}
        production={production}
        serving={overview.serving}
      />
      {pending && (
        <ConfirmPanel
          pending={pending}
          sending={sending}
          onCancel={onCancel}
          onConfirm={onConfirm}
        />
      )}
      <section className={styles.card} aria-labelledby="model-versions-caption">
        {overview.versions.length === 0 ? (
          <p className={styles.status}>등록된 버전이 없어요.</p>
        ) : (
          <div className={styles.tableWrap}>
            <table className={styles.table}>
              <caption id="model-versions-caption" className={styles.caption}>
                {overview.modelName} 버전
              </caption>
              <thead>
                <tr>
                  <th scope="col">버전</th>
                  <th scope="col">상태</th>
                  <th scope="col">등록 시각</th>
                  <th scope="col">근거 태그</th>
                  <th scope="col">
                    <span className={styles.visuallyHidden}>동작</span>
                  </th>
                </tr>
              </thead>
              <tbody>
                {overview.versions.map((version) => (
                  <VersionRow
                    key={version.version}
                    version={version}
                    disabled={pending !== null || sending}
                    onChoose={onChoose}
                  />
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </>
  );
}

type ServingSummaryProps = {
  modelName: string;
  production: string | null;
  serving: ServingModel | null;
};

function ServingSummary({ modelName, production, serving }: ServingSummaryProps) {
  const servingVersion = serving?.version ?? null;
  const outOfSync = serving !== null && production !== null && servingVersion !== production;
  return (
    <section className={styles.card} aria-label="사용 중인 모델">
      <dl className={styles.summary}>
        <div>
          <dt>모델</dt>
          <dd>{modelName}</dd>
        </div>
        <div>
          <dt>Production 버전</dt>
          <dd>{production ? `v${production}` : '없음'}</dd>
        </div>
        <div>
          <dt>사진 인식에 쓰는 버전</dt>
          <dd>{servingText(serving)}</dd>
        </div>
      </dl>
      {serving === null && <p className={styles.status}>인식 서버의 상태를 불러오지 못했어요.</p>}
      {outOfSync && (
        <p className={styles.warning} role="note">
          Production은 v{production}인데 인식 서버는{' '}
          {servingVersion ? `v${servingVersion}` : '모델 없이'} 동작하고 있어요. 인식 서버를 다시
          시작해야 반영돼요.
        </p>
      )}
    </section>
  );
}

function servingText(serving: ServingModel | null): string {
  if (serving === null) {
    return '알 수 없음';
  }
  if (!serving.version) {
    return '모델 없음';
  }
  const source = serving.source === 'CACHE' ? ', 레지스트리 장애로 캐시 사용' : '';
  const ready = serving.ready ? '' : ', 인식 불가';
  return `v${serving.version}${source}${ready}`;
}

type VersionRowProps = {
  version: ModelVersion;
  disabled: boolean;
  onChoose: (version: ModelVersion) => void;
};

function VersionRow({ version, disabled, onChoose }: VersionRowProps) {
  const label = actionLabel(version.stage);
  const ready = version.status === 'READY';
  return (
    <tr>
      <th scope="row">v{version.version}</th>
      <td>
        <span className={styles.stage} data-stage={version.stage}>
          {STAGE_LABEL[version.stage]}
        </span>
        {!ready && <span className={styles.statusText}> ({version.status})</span>}
      </td>
      <td>{version.createdAt ? formatDateTime(version.createdAt) : '-'}</td>
      <td>
        {version.tags.length === 0 ? (
          '-'
        ) : (
          <details>
            <summary>태그 {version.tags.length}개</summary>
            <dl className={styles.tags}>
              {version.tags.map((tag) => (
                <div key={tag.key}>
                  <dt>{tag.key}</dt>
                  <dd>{tag.value}</dd>
                </div>
              ))}
            </dl>
          </details>
        )}
      </td>
      <td>
        {label && ready && (
          <button
            type="button"
            disabled={disabled}
            onClick={() => onChoose(version)}
            aria-label={`v${version.version} ${label}`}
          >
            {label}
          </button>
        )}
      </td>
    </tr>
  );
}

type ConfirmPanelProps = {
  pending: Pending;
  sending: boolean;
  onCancel: () => void;
  onConfirm: () => void;
};

function ConfirmPanel({ pending, sending, onCancel, onConfirm }: ConfirmPanelProps) {
  const confirmRef = useRef<HTMLButtonElement>(null);
  const { version, expectedProduction } = pending;
  const label = actionLabel(version.stage) ?? '승격';

  useEffect(() => {
    confirmRef.current?.focus();
  }, []);

  // Esc로 닫는다. 보내는 중에는 닫지 않는다
  useEffect(() => {
    function onKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape' && !sending) {
        onCancel();
      }
    }
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, [sending, onCancel]);

  return (
    <section
      className={styles.confirm}
      role="alertdialog"
      aria-labelledby="model-confirm-title"
      aria-describedby="model-confirm-description"
    >
      <h2 id="model-confirm-title" className={styles.confirmTitle}>
        v{version.version} {label}
      </h2>
      <p id="model-confirm-description">
        v{version.version}을 Production으로 올려요.{' '}
        {expectedProduction
          ? `지금 Production인 v${expectedProduction}은 Archived로 보관돼요.`
          : '지금 Production인 버전은 없어요.'}{' '}
        승인한 관리자와 시각이 버전 태그로 남고, 인식 서버를 다시 시작해야 사진 인식에 쓰여요.
      </p>
      <div className={styles.confirmActions}>
        <button type="button" onClick={onCancel} disabled={sending}>
          취소
        </button>
        <button
          ref={confirmRef}
          type="button"
          className={styles.primary}
          onClick={onConfirm}
          disabled={sending}
        >
          {sending ? '바꾸는 중' : `${label} 확인`}
        </button>
      </div>
    </section>
  );
}
