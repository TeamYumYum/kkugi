import { cleanup, fireEvent, render, screen, within } from '@testing-library/react';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  getCorrectionPairStats,
  listCorrectionPairs,
  type CorrectionPairStats,
} from '../../../api/admin';
import { ApiError } from '../../../api/client';
import CorrectionPairListPage from './index';

vi.mock('/src/api/admin', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../../api/admin')>()),
  listCorrectionPairs: vi.fn(),
  getCorrectionPairStats: vi.fn(),
}));

const STATS: CorrectionPairStats = {
  pendingCount: 2,
  approvedCount: 1,
  rejectedCount: 1,
  pairCount: 4,
  correctedCount: 1,
  correctionRate: 0.25,
};

const EMPTY: CorrectionPairStats = {
  pendingCount: 0,
  approvedCount: 0,
  rejectedCount: 0,
  pairCount: 0,
  correctedCount: 0,
  correctionRate: null,
};

// 검수 목록 화면 안에서 보므로 화면 전체를 띄운다
function renderAt(url: string) {
  const router = createMemoryRouter([{ path: '/admin', element: <CorrectionPairListPage /> }], {
    initialEntries: [url],
  });
  render(<RouterProvider router={router} />);
  return router;
}

function statsRegion() {
  return screen.getByRole('region', { name: '검수 현황' });
}

/** 현황의 "이름 → 값" 목록 */
async function statValues() {
  const terms = await within(statsRegion()).findAllByRole('term');
  const values: Record<string, string> = {};
  for (const term of terms) {
    values[term.textContent ?? ''] = term.nextElementSibling?.textContent ?? '';
  }
  return values;
}

beforeEach(() => {
  vi.mocked(listCorrectionPairs).mockReset();
  vi.mocked(listCorrectionPairs).mockResolvedValue({
    items: [],
    page: 0,
    size: 20,
    totalElements: 0,
  });
  vi.mocked(getCorrectionPairStats).mockReset();
});

afterEach(cleanup);

describe('ReviewStats', () => {
  // T2
  it('건수와 수정률을 보인다', async () => {
    vi.mocked(getCorrectionPairStats).mockResolvedValue(STATS);

    renderAt('/admin');

    expect(await statValues()).toEqual({
      '검수 대기': '2건',
      승인: '1건',
      반려: '1건',
      '전체 쌍': '4건',
      수정률: '25% (1 / 4)',
    });
    expect(getCorrectionPairStats).toHaveBeenCalledWith({
      from: undefined,
      to: undefined,
      modelVersion: undefined,
    });
  });

  // T3
  it('기간과 모델 버전 조건이 바뀌면 그 조건으로 다시 불러온다', async () => {
    vi.mocked(getCorrectionPairStats).mockResolvedValue(STATS);
    const router = renderAt('/admin?from=2021-01-01&to=2021-01-31&foodName=김치&corrected=all');
    await statValues();
    expect(getCorrectionPairStats).toHaveBeenLastCalledWith({
      from: '2021-01-01',
      to: '2021-01-31',
      modelVersion: undefined,
    });

    vi.mocked(getCorrectionPairStats).mockResolvedValue({ ...STATS, pairCount: 9 });
    fireEvent.change(screen.getByLabelText('모델 버전'), { target: { value: ' 4 ' } });
    fireEvent.click(screen.getByRole('button', { name: '적용' }));

    expect(await within(statsRegion()).findByText('9건')).toBeTruthy();
    expect(router.state.location.search).toContain('modelVersion=4');
    expect(getCorrectionPairStats).toHaveBeenLastCalledWith({
      from: '2021-01-01',
      to: '2021-01-31',
      modelVersion: '4',
    });
  });

  // T4
  it('쌍이 없으면 수정률이 없다고 보인다', async () => {
    vi.mocked(getCorrectionPairStats).mockResolvedValue(EMPTY);

    renderAt('/admin');

    expect((await statValues())['수정률']).toBe('없음');
    expect(within(statsRegion()).getByText('조건에 맞는 쌍이 없어요.')).toBeTruthy();
  });

  // T5
  it('불러오지 못하면 안내와 다시 시도를 보이고, 다시 시도하면 건수를 보인다', async () => {
    vi.mocked(getCorrectionPairStats).mockRejectedValueOnce(new ApiError(500, undefined));
    vi.mocked(getCorrectionPairStats).mockResolvedValueOnce(STATS);

    renderAt('/admin');

    const alert = await within(statsRegion()).findByRole('alert');
    expect(alert.textContent).toContain('검수 현황을 불러오지 못했어요.');
    fireEvent.click(within(alert).getByRole('button', { name: '다시 시도' }));

    expect((await statValues())['전체 쌍']).toBe('4건');
    expect(getCorrectionPairStats).toHaveBeenCalledTimes(2);
  });
  // 리뷰 F2. 400·403은 다시 시도해도 같으므로 버튼을 숨긴다
  it('권한이 없으면 안내만 보이고 다시 시도는 숨긴다', async () => {
    vi.mocked(getCorrectionPairStats).mockRejectedValue(new ApiError(403, undefined));

    renderAt('/admin');

    const alert = await within(statsRegion()).findByRole('alert');
    expect(alert.textContent).toBe('검수 현황을 볼 권한이 없어요.');
    expect(within(alert).queryByRole('button')).toBeNull();
  });

  // 리뷰 F1·F2. 기간이 뒤집혔을 때만 요청하지 않고, 현황과 상관없는 필터 오류에는 그대로 보인다
  it('기간이 뒤집히면 현황을 요청하지 않고, 신뢰도 오류에는 현황을 보인다', async () => {
    vi.mocked(getCorrectionPairStats).mockResolvedValue(STATS);

    renderAt('/admin?from=2021-01-31&to=2021-01-01');
    expect(await screen.findByText('시작일이 종료일보다 늦어요.')).toBeTruthy();
    expect(screen.queryByRole('region', { name: '검수 현황' })).toBeNull();
    expect(getCorrectionPairStats).not.toHaveBeenCalled();
    cleanup();

    renderAt('/admin?minConfidence=2');
    expect((await statValues())['전체 쌍']).toBe('4건');
  });
});
