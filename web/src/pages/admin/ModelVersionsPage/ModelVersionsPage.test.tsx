import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  listModelVersions,
  promoteModelVersion,
  type ModelVersion,
  type ModelVersionOverview,
} from '../../../api/admin';
import { ApiError } from '../../../api/client';
import ModelVersionsPage from './index';

vi.mock('/src/api/admin', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../../api/admin')>()),
  listModelVersions: vi.fn(),
  promoteModelVersion: vi.fn(),
}));

function version(
  number: string,
  stage: ModelVersion['stage'],
  tags: ModelVersion['tags'] = [],
): ModelVersion {
  return {
    version: number,
    stage,
    status: 'READY',
    createdAt: '2026-11-10T21:04:00+09:00',
    lastUpdatedAt: '2026-11-12T10:15:00+09:00',
    runId: `run-${number}`,
    description: null,
    tags,
  };
}

const OVERVIEW: ModelVersionOverview = {
  modelName: 'nyamnyam-vision',
  serving: { version: '1', stage: 'Production', ready: true, source: 'REGISTRY' },
  versions: [
    version('3', 'STAGING', [{ key: 'gate_passed', value: 'true' }]),
    version('2', 'PRODUCTION', [{ key: 'approved_by', value: 'member:9' }]),
    version('1', 'ARCHIVED'),
  ],
};

function conflict(code: string) {
  return new ApiError(409, { success: false, data: null, error: { code, message: '' } });
}

function rowOf(versionLabel: string) {
  return screen.getByRole('rowheader', { name: versionLabel }).closest('tr') as HTMLElement;
}

beforeEach(() => {
  vi.mocked(listModelVersions).mockReset().mockResolvedValue(OVERVIEW);
  vi.mocked(promoteModelVersion).mockReset();
});

afterEach(cleanup);

describe('ModelVersionsPage', () => {
  // T20
  it('버전마다 상태와 등록 시각을 보이고 Production 행에는 버튼이 없다', async () => {
    render(<ModelVersionsPage />);

    const table = await screen.findByRole('table', { name: 'nyamnyam-vision 버전' });
    const rows = within(table).getAllByRole('row').slice(1);
    expect(rows.map((row) => within(row).getByRole('rowheader').textContent)).toEqual([
      'v3',
      'v2',
      'v1',
    ]);
    expect(within(rowOf('v2')).getByText('Production')).toBeTruthy();
    expect(within(rowOf('v2')).getByText('2026-11-10 21:04')).toBeTruthy();
    expect(within(rowOf('v2')).queryByRole('button')).toBeNull();
    expect(within(rowOf('v3')).getByRole('button', { name: 'v3 승격' })).toBeTruthy();
    expect(within(rowOf('v1')).getByRole('button', { name: 'v1 되돌리기' })).toBeTruthy();
    expect(within(rowOf('v3')).getByText('gate_passed')).toBeTruthy();
  });

  // T20
  it('Production과 인식 서버의 버전이 다르면 다시 시작하라고 안내한다', async () => {
    render(<ModelVersionsPage />);

    const summary = await screen.findByRole('region', { name: '사용 중인 모델' });
    expect(within(summary).getByText('v2')).toBeTruthy();
    expect(within(summary).getByText('v1')).toBeTruthy();
    expect(within(summary).getByRole('note').textContent).toContain('다시 시작해야 반영돼요');
  });

  it('버전이 같으면 안내하지 않고, 인식 서버를 모르면 알 수 없음으로 보인다', async () => {
    vi.mocked(listModelVersions).mockResolvedValue({
      ...OVERVIEW,
      serving: { version: '2', stage: 'Production', ready: true, source: 'REGISTRY' },
    });
    render(<ModelVersionsPage />);
    const summary = await screen.findByRole('region', { name: '사용 중인 모델' });
    expect(within(summary).queryByRole('note')).toBeNull();
    cleanup();

    vi.mocked(listModelVersions).mockResolvedValue({ ...OVERVIEW, serving: null });
    render(<ModelVersionsPage />);
    const unknown = await screen.findByRole('region', { name: '사용 중인 모델' });
    expect(within(unknown).getByText('알 수 없음')).toBeTruthy();
    expect(within(unknown).queryByRole('note')).toBeNull();
  });

  // T21
  it('승격은 확인을 거쳐 화면이 본 Production과 함께 보내고 목록을 다시 불러온다', async () => {
    vi.mocked(promoteModelVersion).mockResolvedValue(version('3', 'PRODUCTION'));
    render(<ModelVersionsPage />);

    fireEvent.click(await screen.findByRole('button', { name: 'v3 승격' }));
    const dialog = screen.getByRole('alertdialog', { name: 'v3 승격' });
    expect(dialog.textContent).toContain('v2은 Archived로 보관돼요');
    const confirmButton = within(dialog).getByRole('button', { name: '승격 확인' });
    expect(document.activeElement).toBe(confirmButton);
    expect(promoteModelVersion).not.toHaveBeenCalled();

    fireEvent.click(confirmButton);

    expect(await screen.findByRole('status')).toBeTruthy();
    await waitFor(() => expect(listModelVersions).toHaveBeenCalledTimes(2));
    expect(promoteModelVersion).toHaveBeenCalledWith('3', '2');
    expect(screen.getByText(/v3을 Production으로 올렸어요/)).toBeTruthy();
    expect(screen.queryByRole('alertdialog')).toBeNull();
  });

  // T21
  it('취소하거나 Esc를 누르면 보내지 않는다', async () => {
    render(<ModelVersionsPage />);

    fireEvent.click(await screen.findByRole('button', { name: 'v3 승격' }));
    fireEvent.click(screen.getByRole('button', { name: '취소' }));
    expect(screen.queryByRole('alertdialog')).toBeNull();

    fireEvent.click(screen.getByRole('button', { name: 'v1 되돌리기' }));
    fireEvent.keyDown(screen.getByRole('alertdialog'), { key: 'Escape' });
    expect(screen.queryByRole('alertdialog')).toBeNull();
    expect(promoteModelVersion).not.toHaveBeenCalled();
  });

  // T22
  it('되돌리기도 같은 API로 보낸다', async () => {
    vi.mocked(promoteModelVersion).mockResolvedValue(version('1', 'PRODUCTION'));
    render(<ModelVersionsPage />);

    fireEvent.click(await screen.findByRole('button', { name: 'v1 되돌리기' }));
    fireEvent.click(screen.getByRole('button', { name: '되돌리기 확인' }));

    expect(await screen.findByText(/v1을 Production으로 되돌렸어요/)).toBeTruthy();
    expect(promoteModelVersion).toHaveBeenCalledWith('1', '2');
  });

  // T22
  it('다른 관리자가 먼저 바꿨으면 알리고 목록을 다시 불러온다', async () => {
    vi.mocked(promoteModelVersion).mockRejectedValue(conflict('ADMIN_MODEL_PRODUCTION_CHANGED'));
    render(<ModelVersionsPage />);

    fireEvent.click(await screen.findByRole('button', { name: 'v3 승격' }));
    fireEvent.click(screen.getByRole('button', { name: '승격 확인' }));

    expect((await screen.findByRole('alert')).textContent).toContain(
      '다른 관리자가 먼저 Production을 바꿨어요',
    );
    await waitFor(() => expect(listModelVersions).toHaveBeenCalledTimes(2));
  });

  // 리뷰 R1 F1: 응답을 못 받으면 반영 여부를 목록에서 확인하게 한다
  it('승격 응답을 받지 못하면 바꿨다고 단정하지 않고 목록을 다시 불러온다', async () => {
    vi.mocked(promoteModelVersion).mockRejectedValue(new ApiError(503, undefined));
    render(<ModelVersionsPage />);

    fireEvent.click(await screen.findByRole('button', { name: 'v3 승격' }));
    fireEvent.click(screen.getByRole('button', { name: '승격 확인' }));

    expect((await screen.findByRole('alert')).textContent).toContain('확인하지 못했어요');
    await waitFor(() => expect(listModelVersions).toHaveBeenCalledTimes(2));
  });

  // T22
  it('레지스트리에 닿지 못하면 오류 내용 대신 안내하고 다시 시도할 수 있다', async () => {
    vi.mocked(listModelVersions).mockRejectedValueOnce(
      new ApiError(503, {
        success: false,
        data: null,
        error: { code: 'ADMIN_MODEL_REGISTRY_UNAVAILABLE', message: 'x' },
      }),
    );
    render(<ModelVersionsPage />);

    const alert = await screen.findByRole('alert');
    expect(alert.textContent).toContain('모델 정보를 불러올 수 없어요');
    fireEvent.click(within(alert).getByRole('button', { name: '다시 시도' }));

    expect(await screen.findByRole('table', { name: 'nyamnyam-vision 버전' })).toBeTruthy();
  });
});
