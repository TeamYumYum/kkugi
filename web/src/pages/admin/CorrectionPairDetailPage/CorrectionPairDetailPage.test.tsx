import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  getCorrectionPair,
  reviewCorrectionPair,
  type CorrectionPairDetail,
  type CorrectionReview,
} from '../../../api/admin';
import { ApiError } from '../../../api/client';
import CorrectionPairDetailPage from './index';

vi.mock('/src/api/admin', () => ({
  getCorrectionPair: vi.fn(),
  reviewCorrectionPair: vi.fn(),
}));

const PHOTO_URL = 'https://bucket.s3.amazonaws.com/meal-photos/7.jpeg?X-Amz-Signature=old';
const FRESH_URL = 'https://bucket.s3.amazonaws.com/meal-photos/7.jpeg?X-Amz-Signature=new';

function withPhoto(photoUrl: string | null): CorrectionPairDetail {
  const base = detail();
  return { ...base, pair: { ...base.pair, photoUrl } };
}

function detail(overrides: Partial<CorrectionPairDetail> = {}): CorrectionPairDetail {
  return {
    pair: {
      photoRecognitionId: 7,
      recognizedAt: '2021-01-15T18:59:00+09:00',
      model: { name: 'nyamnyam-vision', version: '3' },
      candidates: [
        {
          regionNo: 1,
          rank: 1,
          foodName: '김치찌개',
          foodId: 1,
          grams: 300,
          confidence: 0.876,
          modelFoodCode: '01',
        },
        {
          regionNo: 1,
          rank: 2,
          foodName: '된장찌개',
          foodId: 2,
          grams: 280,
          confidence: 0.1,
          modelFoodCode: '02',
        },
      ],
      items: [
        {
          foodName: '된장찌개',
          foodId: 2,
          personalFood: false,
          grams: 250,
          candidateRegionNo: 1,
          candidateRank: 2,
        },
        {
          foodName: '공기밥',
          foodId: null,
          personalFood: false,
          grams: 210,
          candidateRegionNo: null,
          candidateRank: null,
        },
      ],
      corrected: true,
      eatenAt: '2021-01-15T19:00:00+09:00',
      mealType: 'DINNER',
      deleted: true,
      photoUrl: PHOTO_URL,
    },
    review: null,
    ...overrides,
  };
}

function renderAt(entry: string | { pathname: string; state: unknown }) {
  const router = createMemoryRouter(
    [
      { path: '/admin', element: <h1>목록</h1> },
      {
        path: '/admin/correction-pairs/:photoRecognitionId',
        element: <CorrectionPairDetailPage />,
      },
    ],
    { initialEntries: [entry] },
  );
  render(<RouterProvider router={router} />);
  return router;
}

function reviewSection() {
  const heading = screen.getByRole('heading', { name: '검수 결과' });
  return within(heading.closest('section') as HTMLElement);
}

const APPROVED: CorrectionReview = {
  decision: 'APPROVED',
  rejectReason: null,
  reviewedAt: '2021-01-16T09:30:00+09:00',
};

function rows(caption: string) {
  const table = screen.getByRole('table', { name: caption });
  return within(table)
    .getAllByRole('row')
    .slice(1)
    .map((row) =>
      within(row)
        .getAllByRole('cell')
        .map((cell) => cell.textContent),
    );
}

beforeEach(() => {
  vi.mocked(getCorrectionPair).mockReset();
  vi.mocked(reviewCorrectionPair).mockReset();
});

afterEach(() => {
  cleanup();
});

describe('CorrectionPairDetailPage', () => {
  // T12
  it('예측과 회원이 저장한 값, 식사, 지운 식사 안내, 미검수 상태를 함께 보인다', async () => {
    vi.mocked(getCorrectionPair).mockResolvedValue(detail());

    renderAt('/admin/correction-pairs/7');

    expect(screen.getByRole('status').textContent).toBe('검수 상세를 불러오는 중이에요.');
    expect(await screen.findByRole('heading', { name: '모델의 예측' })).toBeTruthy();
    expect(getCorrectionPair).toHaveBeenCalledWith(7);
    expect(screen.getByText('nyamnyam-vision 3')).toBeTruthy();
    expect(screen.getByText('2021-01-15 18:59')).toBeTruthy();
    expect(rows('예측 후보')).toEqual([
      ['1', '김치찌개', '300', '88%'],
      ['2', '된장찌개', '280', '10%'],
    ]);
    expect(rows('저장한 음식')).toEqual([
      ['된장찌개', '250', '2순위'],
      ['공기밥', '210', '직접 입력'],
    ]);
    expect(screen.getByText('2021-01-15 19:00')).toBeTruthy();
    expect(screen.getByText('저녁')).toBeTruthy();
    expect(screen.getByText('회원이 고침')).toBeTruthy();
    expect(screen.getByText('회원이 지운 식사예요.')).toBeTruthy();
    expect(screen.getByText('아직 검수하지 않았어요.')).toBeTruthy();
  });

  // 플랜 S15P31E101-681 T2
  it('영역이 여럿인 쌍은 후보와 고른 후보를 영역 번호와 순위로 구분한다', async () => {
    const consoleError = vi.spyOn(console, 'error').mockImplementation(() => {});
    const base = detail();
    vi.mocked(getCorrectionPair).mockResolvedValue({
      ...base,
      pair: {
        ...base.pair,
        candidates: [
          {
            regionNo: 1,
            rank: 1,
            foodName: '김치찌개',
            foodId: 1,
            grams: 300,
            confidence: 0.876,
            modelFoodCode: '01',
          },
          {
            regionNo: 2,
            rank: 1,
            foodName: '된장찌개',
            foodId: 2,
            grams: 280,
            confidence: 0.1,
            modelFoodCode: '02',
          },
          {
            regionNo: 3,
            rank: 1,
            foodName: '공기밥',
            foodId: 3,
            grams: 210,
            confidence: 0.02,
            modelFoodCode: '03',
          },
        ],
        items: [
          {
            foodName: '된장찌개',
            foodId: 2,
            personalFood: false,
            grams: 250,
            candidateRegionNo: 2,
            candidateRank: 1,
          },
          {
            foodName: '깍두기',
            foodId: null,
            personalFood: false,
            grams: 50,
            candidateRegionNo: null,
            candidateRank: null,
          },
        ],
      },
    });

    renderAt('/admin/correction-pairs/7');

    expect(await screen.findByRole('heading', { name: '모델의 예측' })).toBeTruthy();
    expect(rows('예측 후보')).toEqual([
      ['영역 1 · 1순위', '김치찌개', '300', '88%'],
      ['영역 2 · 1순위', '된장찌개', '280', '10%'],
      ['영역 3 · 1순위', '공기밥', '210', '2%'],
    ]);
    expect(rows('저장한 음식')).toEqual([
      ['된장찌개', '250', '영역 2 · 1순위'],
      ['깍두기', '50', '직접 입력'],
    ]);
    expect(consoleError).not.toHaveBeenCalled();
    consoleError.mockRestore();
  });

  // T13
  it('검수한 쌍은 판정, 반려 사유, 검수 시각을 보인다', async () => {
    vi.mocked(getCorrectionPair).mockResolvedValue(
      detail({
        review: {
          decision: 'REJECTED',
          rejectReason: 'WRONG_VALUE',
          reviewedAt: '2021-01-16T09:30:00+09:00',
        },
      }),
    );

    renderAt('/admin/correction-pairs/7');

    const section = (await screen.findByRole('heading', { name: '검수 결과' })).closest('section');
    const review = within(section as HTMLElement);
    expect(review.getByText('반려')).toBeTruthy();
    expect(review.getByText('확정값 오류')).toBeTruthy();
    expect(review.getByText('2021-01-16 09:30')).toBeTruthy();
    expect(review.queryByText('아직 검수하지 않았어요.')).toBeNull();
  });

  // 플랜 S15P31E101-389 T1
  it('사진 주소를 img src로 바로 쓰고 리퍼러를 보내지 않는다', async () => {
    vi.mocked(getCorrectionPair).mockResolvedValue(detail());

    renderAt('/admin/correction-pairs/7');

    const image = await screen.findByRole('img', { name: '검수 대상 식사 사진' });
    expect(image.getAttribute('src')).toBe(PHOTO_URL);
    expect(image.getAttribute('referrerpolicy')).toBe('no-referrer');
    expect(getCorrectionPair).toHaveBeenCalledTimes(1);
  });

  // 플랜 S15P31E101-389 T2
  it('사진 주소가 없으면 사진 없음 안내를 보인다', async () => {
    vi.mocked(getCorrectionPair).mockResolvedValue(withPhoto(null));

    renderAt('/admin/correction-pairs/7');

    expect(await screen.findByText('사진 없음')).toBeTruthy();
    expect(screen.queryByRole('img')).toBeNull();
  });

  // 플랜 S15P31E101-389 T3
  it('사진을 읽지 못하면 상세를 한 번 다시 불러 새 주소로 바꾼다', async () => {
    vi.mocked(getCorrectionPair)
      .mockResolvedValueOnce(detail())
      .mockResolvedValueOnce(withPhoto(FRESH_URL));

    renderAt('/admin/correction-pairs/7');
    fireEvent.error(await screen.findByRole('img', { name: '검수 대상 식사 사진' }));

    await waitFor(() =>
      expect(screen.getByRole('img', { name: '검수 대상 식사 사진' }).getAttribute('src')).toBe(
        FRESH_URL,
      ),
    );
    expect(getCorrectionPair).toHaveBeenCalledTimes(2);
    expect(getCorrectionPair).toHaveBeenLastCalledWith(7);
    expect(screen.getByRole('heading', { name: '모델의 예측' })).toBeTruthy();
  });

  // 플랜 S15P31E101-389 T4
  it('새 주소로도 읽지 못하면 더 부르지 않고 안내를 보인다', async () => {
    vi.mocked(getCorrectionPair)
      .mockResolvedValueOnce(detail())
      .mockResolvedValueOnce(withPhoto(FRESH_URL));

    renderAt('/admin/correction-pairs/7');
    fireEvent.error(await screen.findByRole('img', { name: '검수 대상 식사 사진' }));
    await waitFor(() =>
      expect(screen.getByRole('img', { name: '검수 대상 식사 사진' }).getAttribute('src')).toBe(
        FRESH_URL,
      ),
    );
    fireEvent.error(screen.getByRole('img', { name: '검수 대상 식사 사진' }));

    expect(await screen.findByText('사진을 불러오지 못했어요.')).toBeTruthy();
    expect(screen.queryByRole('img')).toBeNull();
    expect(getCorrectionPair).toHaveBeenCalledTimes(2);
  });

  // 플랜 S15P31E101-389 T5
  it('다시 부르기가 실패하면 안내를 보인다', async () => {
    vi.mocked(getCorrectionPair)
      .mockResolvedValueOnce(detail())
      .mockRejectedValueOnce(new ApiError(500, undefined));

    renderAt('/admin/correction-pairs/7');
    fireEvent.error(await screen.findByRole('img', { name: '검수 대상 식사 사진' }));

    expect(await screen.findByText('사진을 불러오지 못했어요.')).toBeTruthy();
    expect(screen.queryByRole('img')).toBeNull();
    expect(getCorrectionPair).toHaveBeenCalledTimes(2);
  });

  // T15
  it('검수 대상이 아니면 안내와 들어오기 전 조건을 유지한 목록 링크를 보인다', async () => {
    vi.mocked(getCorrectionPair).mockRejectedValue(new ApiError(404, undefined));

    renderAt({
      pathname: '/admin/correction-pairs/7',
      state: { listSearch: '?corrected=all&page=2' },
    });

    expect((await screen.findByRole('alert')).textContent).toBe(
      '검수 대상이 아니에요. 목록에서 다시 골라 주세요.',
    );
    expect(screen.getByRole('link', { name: '검수 목록으로' }).getAttribute('href')).toBe(
      '/admin?corrected=all&page=2',
    );
  });

  // T15
  it('숫자가 아닌 ID는 요청하지 않고 같은 안내를 보인다', () => {
    renderAt('/admin/correction-pairs/abc');

    expect(screen.getByRole('alert').textContent).toBe(
      '검수 대상이 아니에요. 목록에서 다시 골라 주세요.',
    );
    expect(getCorrectionPair).not.toHaveBeenCalled();
    expect(screen.getByRole('link', { name: '검수 목록으로' }).getAttribute('href')).toBe('/admin');
  });

  // D8
  it('그 밖의 오류는 다시 시도할 수 있다', async () => {
    vi.mocked(getCorrectionPair).mockRejectedValueOnce(new ApiError(503, undefined));
    vi.mocked(getCorrectionPair).mockResolvedValueOnce(detail());

    renderAt('/admin/correction-pairs/7');

    fireEvent.click(await screen.findByRole('button', { name: '다시 시도' }));

    expect(await screen.findByRole('heading', { name: '모델의 예측' })).toBeTruthy();
    expect(getCorrectionPair).toHaveBeenCalledTimes(2);
  });

  // 리뷰 F6
  it('권한이 없으면 권한 안내를 보이고 다시 시도 버튼을 두지 않는다', async () => {
    vi.mocked(getCorrectionPair).mockRejectedValue(new ApiError(403, undefined));

    renderAt('/admin/correction-pairs/7');

    expect((await screen.findByRole('alert')).textContent).toBe('검수 상세를 볼 권한이 없어요.');
    expect(screen.queryByRole('button', { name: '다시 시도' })).toBeNull();
  });

  // 플랜 S15P31E101-206 T2
  it('승인하면 사유 없이 보내고 응답의 검수 결과를 보인다', async () => {
    vi.mocked(getCorrectionPair).mockResolvedValue(detail());
    vi.mocked(reviewCorrectionPair).mockResolvedValue(APPROVED);

    renderAt('/admin/correction-pairs/7');
    fireEvent.click(await screen.findByRole('button', { name: '승인' }));

    const status = await screen.findByText('승인했어요.');
    expect(status.getAttribute('role')).toBe('status');
    // 초점은 안내가 그려진 뒤 effect에서 옮기므로 기다린다(S15P31E101-395)
    await waitFor(() => expect(document.activeElement).toBe(status));
    expect(reviewCorrectionPair).toHaveBeenCalledWith(7, {
      decision: 'APPROVED',
      rejectReason: null,
    });
    expect(reviewSection().getByText('승인')).toBeTruthy();
    expect(reviewSection().getByText('2021-01-16 09:30')).toBeTruthy();
    expect(screen.queryByRole('button', { name: '승인' })).toBeNull();
    expect(screen.queryByRole('button', { name: '반려' })).toBeNull();
    expect(getCorrectionPair).toHaveBeenCalledTimes(1);
  });

  // 플랜 S15P31E101-206 T3
  it('사유를 골라 반려하면 사유와 함께 보내고 반려 결과를 보인다', async () => {
    vi.mocked(getCorrectionPair).mockResolvedValue(detail());
    vi.mocked(reviewCorrectionPair).mockResolvedValue({
      decision: 'REJECTED',
      rejectReason: 'NOT_FOOD',
      reviewedAt: '2021-01-16T09:30:00+09:00',
    });

    renderAt('/admin/correction-pairs/7');
    const reasons = await screen.findByRole('group', { name: '반려 사유' });
    expect(
      within(reasons)
        .getAllByRole('radio')
        .map((radio) => radio.closest('label')?.textContent),
    ).toEqual(['사진 불량', '확정값 오류', '음식 아님', '기타']);
    fireEvent.click(within(reasons).getByRole('radio', { name: '음식 아님' }));
    fireEvent.click(screen.getByRole('button', { name: '반려' }));

    expect(await screen.findByText('반려했어요.')).toBeTruthy();
    expect(reviewCorrectionPair).toHaveBeenCalledWith(7, {
      decision: 'REJECTED',
      rejectReason: 'NOT_FOOD',
    });
    expect(reviewSection().getByText('반려')).toBeTruthy();
    expect(reviewSection().getByText('음식 아님')).toBeTruthy();
  });

  // 플랜 S15P31E101-206 T4
  it('사유 없이 반려하면 보내지 않고 사유를 고르라고 안내한다', async () => {
    vi.mocked(getCorrectionPair).mockResolvedValue(detail());

    renderAt('/admin/correction-pairs/7');
    fireEvent.click(await screen.findByRole('button', { name: '반려' }));

    expect(screen.getByRole('alert').textContent).toBe('반려 사유를 골라 주세요.');
    expect(reviewCorrectionPair).not.toHaveBeenCalled();
  });

  // 플랜 S15P31E101-206 T5
  it('응답을 기다리는 동안 버튼을 끄고 한 번만 보낸다', async () => {
    vi.mocked(getCorrectionPair).mockResolvedValue(detail());
    let resolve: (review: CorrectionReview) => void = () => {};
    vi.mocked(reviewCorrectionPair).mockReturnValue(
      new Promise((done) => {
        resolve = done;
      }),
    );

    renderAt('/admin/correction-pairs/7');
    const approve = await screen.findByRole('button', { name: '승인' });
    fireEvent.click(approve);
    fireEvent.click(approve);
    fireEvent.click(screen.getByRole('button', { name: '반려' }));

    expect(reviewCorrectionPair).toHaveBeenCalledTimes(1);
    expect((approve as HTMLButtonElement).disabled).toBe(true);
    expect((screen.getByRole('button', { name: '반려' }) as HTMLButtonElement).disabled).toBe(true);

    await act(async () => resolve(APPROVED));
    expect(screen.getByText('승인했어요.')).toBeTruthy();
  });

  // 플랜 S15P31E101-206 T6
  it('이미 검수한 쌍이면 안내하고 상세를 다시 불러와 서버의 결과를 보인다', async () => {
    vi.mocked(getCorrectionPair)
      .mockResolvedValueOnce(detail())
      .mockResolvedValueOnce(
        detail({
          review: {
            decision: 'REJECTED',
            rejectReason: 'PHOTO_UNUSABLE',
            reviewedAt: '2021-01-16T08:00:00+09:00',
          },
        }),
      );
    vi.mocked(reviewCorrectionPair).mockRejectedValue(
      new ApiError(409, {
        success: false,
        error: { code: 'ADMIN_ALREADY_REVIEWED', message: '이미 검수한 쌍이다' },
      }),
    );

    renderAt('/admin/correction-pairs/7');
    fireEvent.click(await screen.findByRole('button', { name: '승인' }));

    expect((await screen.findByRole('alert')).textContent).toBe(
      '이미 검수한 쌍이에요. 검수 결과를 다시 불러와요.',
    );
    expect(await screen.findByText('사진 불량')).toBeTruthy();
    expect(getCorrectionPair).toHaveBeenCalledTimes(2);
    expect(reviewSection().getByText('반려')).toBeTruthy();
    expect(screen.queryByRole('button', { name: '승인' })).toBeNull();
  });

  // 플랜 S15P31E101-206 T7
  it('그 밖의 오류는 안내하고 다시 누를 수 있다', async () => {
    vi.mocked(getCorrectionPair).mockResolvedValue(detail());
    vi.mocked(reviewCorrectionPair)
      .mockRejectedValueOnce(new ApiError(500, undefined))
      .mockResolvedValueOnce(APPROVED);

    renderAt('/admin/correction-pairs/7');
    fireEvent.click(await screen.findByRole('button', { name: '승인' }));

    expect((await screen.findByRole('alert')).textContent).toBe(
      '판정을 저장하지 못했어요. 다시 시도해 주세요.',
    );
    const approve = screen.getByRole('button', { name: '승인' }) as HTMLButtonElement;
    expect(approve.disabled).toBe(false);
    fireEvent.click(approve);

    expect(await screen.findByText('승인했어요.')).toBeTruthy();
    expect(reviewCorrectionPair).toHaveBeenCalledTimes(2);
  });

  // 플랜 S15P31E101-206 T8
  it('이미 검수한 쌍에는 승인·반려 버튼이 없다', async () => {
    vi.mocked(getCorrectionPair).mockResolvedValue(detail({ review: APPROVED }));

    renderAt('/admin/correction-pairs/7');

    expect(await screen.findByRole('heading', { name: '검수 결과' })).toBeTruthy();
    expect(screen.queryByRole('button', { name: '승인' })).toBeNull();
    expect(screen.queryByRole('button', { name: '반려' })).toBeNull();
    expect(screen.queryByRole('group', { name: '반려 사유' })).toBeNull();
  });
});
