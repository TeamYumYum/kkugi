import { beforeEach, describe, expect, it, vi } from 'vitest';
import {
  bulkApproveCorrectionPairs,
  getCorrectionPair,
  getCorrectionPairPhoto,
  getCorrectionPairStats,
  listCorrectionPairs,
  reviewCorrectionPair,
} from './admin';
import { request, requestBlob } from './client';

vi.mock('/src/api/client', () => ({ request: vi.fn(), requestBlob: vi.fn() }));

beforeEach(() => {
  vi.mocked(request).mockReset();
  vi.mocked(requestBlob).mockReset();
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
  it('상세와 사진은 사진 인식 ID로 부른다', async () => {
    const detail = { pair: {}, review: null };
    vi.mocked(request).mockResolvedValue({ success: true, data: detail });
    const blob = new Blob(['x']);
    vi.mocked(requestBlob).mockResolvedValue(blob);

    expect(await getCorrectionPair(7)).toEqual(detail);
    expect(await getCorrectionPairPhoto(7)).toBe(blob);
    expect(request).toHaveBeenCalledWith('/admin/correction-pairs/7');
    expect(requestBlob).toHaveBeenCalledWith('/admin/correction-pairs/7/photo');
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
});
