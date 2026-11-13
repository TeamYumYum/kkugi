import { beforeEach, describe, expect, it, vi } from 'vitest';
import {
  bulkApproveCorrectionPairs,
  getCorrectionPair,
  getCorrectionPairStats,
  listCorrectionPairs,
  listModelVersions,
  promoteModelVersion,
  reviewCorrectionPair,
} from './admin';
import { request } from './client';

vi.mock('/src/api/client', () => ({ request: vi.fn() }));

beforeEach(() => {
  vi.mocked(request).mockReset();
});

describe('admin api', () => {
  // 플랜 S15P31E101-205 T1
  it('목록은 값이 있는 조건만 쿼리로 보내고 data를 꺼내 돌려준다', async () => {
    const page = { items: [], page: 1, size: 20, totalElements: 0 };
    vi.mocked(request).mockResolvedValue({ success: true, data: page });

    const result = await listCorrectionPairs({
      from: '2021-01-01',
      to: undefined,
      corrected: false,
      foodName: '',
      modelVersion: null,
      minConfidence: 0.5,
      page: 1,
      size: 20,
    });

    expect(result).toEqual(page);
    expect(request).toHaveBeenCalledWith(
      '/admin/correction-pairs?from=2021-01-01&corrected=false&minConfidence=0.5&page=1&size=20',
    );
  });

  // 플랜 S15P31E101-205 T2
  it('상세는 사진 인식 ID로 부른다', async () => {
    const detail = { pair: {}, review: null };
    vi.mocked(request).mockResolvedValue({ success: true, data: detail });

    expect(await getCorrectionPair(7)).toEqual(detail);
    expect(request).toHaveBeenCalledWith('/admin/correction-pairs/7');
  });

  // 플랜 S15P31E101-206 T1
  it('판정은 본문을 POST로 보내고 검수 결과를 돌려준다', async () => {
    const review = {
      decision: 'REJECTED',
      rejectReason: 'WRONG_VALUE',
      reviewedAt: '2021-01-16T09:30:00+09:00',
    };
    vi.mocked(request).mockResolvedValue({ success: true, data: review });

    const result = await reviewCorrectionPair(7, {
      decision: 'REJECTED',
      rejectReason: 'WRONG_VALUE',
    });

    expect(result).toEqual(review);
    expect(request).toHaveBeenCalledWith('/admin/correction-pairs/7/review', {
      method: 'POST',
      body: { decision: 'REJECTED', rejectReason: 'WRONG_VALUE' },
    });
  });

  // 플랜 S15P31E101-317 T1
  it('일괄 승인은 ID 목록을 POST로 보내고 건수를 돌려준다', async () => {
    const result = { approvedCount: 1, skippedCount: 1 };
    vi.mocked(request).mockResolvedValue({ success: true, data: result });

    expect(await bulkApproveCorrectionPairs([7, 8])).toEqual(result);
    expect(request).toHaveBeenCalledWith('/admin/correction-pairs/bulk-approve', {
      method: 'POST',
      body: { photoRecognitionIds: [7, 8] },
    });
  });

  // 플랜 S15P31E101-320 T1
  it('현황은 값이 있는 조건만 쿼리로 보내고 data를 꺼내 돌려준다', async () => {
    const stats = {
      pendingCount: 0,
      approvedCount: 0,
      rejectedCount: 0,
      pairCount: 0,
      correctedCount: 0,
      correctionRate: null,
    };
    vi.mocked(request).mockResolvedValue({ success: true, data: stats });

    const result = await getCorrectionPairStats({
      from: '2021-01-01',
      to: undefined,
      modelVersion: '3',
    });

    expect(result).toEqual(stats);
    expect(request).toHaveBeenCalledWith(
      '/admin/correction-pairs/stats?from=2021-01-01&modelVersion=3',
    );
  });

  // 플랜 S15P31E101-655 T19
  it('모델 버전 목록은 GET으로 부르고 data를 꺼내 돌려준다', async () => {
    const overview = { modelName: 'nyamnyam-vision', serving: null, versions: [] };
    vi.mocked(request).mockResolvedValue({ success: true, data: overview });

    expect(await listModelVersions()).toEqual(overview);
    expect(request).toHaveBeenCalledWith('/admin/model-versions');
  });

  // 플랜 S15P31E101-655 T19
  it('승격은 화면이 본 Production 버전을 본문에 싣는다', async () => {
    const promoted = { version: '2', stage: 'PRODUCTION' };
    vi.mocked(request).mockResolvedValue({ success: true, data: promoted });

    expect(await promoteModelVersion('2', '1')).toEqual(promoted);
    expect(request).toHaveBeenCalledWith('/admin/model-versions/2/promote', {
      method: 'POST',
      body: { expectedProductionVersion: '1' },
    });

    await promoteModelVersion('1', null);
    expect(request).toHaveBeenLastCalledWith('/admin/model-versions/1/promote', {
      method: 'POST',
      body: { expectedProductionVersion: null },
    });
  });
});
