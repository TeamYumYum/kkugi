import { cleanup, fireEvent, render, screen, within } from '@testing-library/react';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { listCorrectionPairs, type CorrectionPair } from '../../../api/admin';
import { ApiError } from '../../../api/client';
import CorrectionPairListPage from './index';

vi.mock('/src/api/admin', () => ({ listCorrectionPairs: vi.fn() }));

function pair(id: number, overrides: Partial<CorrectionPair> = {}): CorrectionPair {
  return {
    photoRecognitionId: id,
    recognizedAt: '2021-01-15T18:59:00+09:00',
    model: { name: 'nyamnyam-vision', version: '3' },
    candidates: [
      { rank: 1, foodName: '김치찌개', foodId: 1, grams: 300, confidence: 0.876 },
      { rank: 2, foodName: '된장찌개', foodId: 2, grams: 300, confidence: 0.1 },
    ],
    items: [{ foodName: '된장찌개', foodId: 2, grams: 250, candidateRank: 2 }],
    corrected: true,
    eatenAt: '2021-01-15T19:00:00+09:00',
    mealType: 'DINNER',
    deleted: false,
    photoUrl: `/api/v1/admin/correction-pairs/${id}/photo`,
    ...overrides,
  };
}

function respond(items: CorrectionPair[], totalElements = items.length, page = 0) {
  vi.mocked(listCorrectionPairs).mockResolvedValue({ items, page, size: 20, totalElements });
}

function renderAt(url: string) {
  const router = createMemoryRouter(
    [
      { path: '/admin', element: <CorrectionPairListPage /> },
      { path: '/admin/correction-pairs/:photoRecognitionId', element: <h1>상세</h1> },
    ],
    { initialEntries: [url] },
  );
  render(<RouterProvider router={router} />);
  return router;
}

function lastQuery() {
  return vi.mocked(listCorrectionPairs).mock.calls.at(-1)?.[0];
}

function field(name: string) {
  return screen.getByLabelText(name) as HTMLInputElement | HTMLSelectElement;
}

function change(name: string, value: string) {
  fireEvent.change(field(name), { target: { value } });
}

beforeEach(() => {
  vi.mocked(listCorrectionPairs).mockReset();
});

afterEach(cleanup);

describe('CorrectionPairListPage', () => {
  // T4
  it('처음에는 회원이 고친 쌍을 20건 요청하고 행마다 비교 정보와 상세 링크를 보인다', async () => {
    respond([pair(7, { deleted: true })]);

    renderAt('/admin');

    expect(screen.getByRole('status').textContent).toBe('검수 목록을 불러오는 중이에요.');
    const row = (await screen.findAllByRole('row'))[1];
    expect(lastQuery()).toEqual(
      expect.objectContaining({ corrected: true, page: 0, size: 20, from: undefined }),
    );
    const cells = within(row)
      .getAllByRole('cell')
      .map((cell) => cell.textContent);
    expect(cells).toEqual([
      '2021-01-15 19:00 지운 식사',
      '저녁',
      '김치찌개 88%',
      '된장찌개',
      '고침',
      '3',
      '보기',
    ]);
    expect(
      within(row)
        .getByRole('link', { name: '보기: 2021-01-15 19:00 식사, 사진 인식 7' })
        .getAttribute('href'),
    ).toBe('/admin/correction-pairs/7');
    expect(screen.getByText('전체 1건')).toBeTruthy();
    expect(screen.getByRole('table', { name: '검수 대상 목록' })).toBeTruthy();
  });

  // T5
  it('필터를 적용하면 URL 쿼리가 바뀌고 첫 페이지부터 다시 요청한다', async () => {
    respond([pair(7)], 45);
    const router = renderAt('/admin?page=2');
    await screen.findAllByRole('row');

    change('시작일', '2021-01-01');
    change('종료일', '2021-01-31');
    change('음식 이름', '김치');
    change('모델 버전', '3');
    change('최소 신뢰도', '0.5');
    change('최대 신뢰도', '0.9');
    fireEvent.click(screen.getByRole('button', { name: '적용' }));

    await vi.waitFor(() =>
      expect(lastQuery()).toEqual({
        from: '2021-01-01',
        to: '2021-01-31',
        corrected: true,
        foodName: '김치',
        modelVersion: '3',
        minConfidence: 0.5,
        maxConfidence: 0.9,
        page: 0,
        size: 20,
      }),
    );
    expect(Object.fromEntries(new URLSearchParams(router.state.location.search))).toEqual({
      from: '2021-01-01',
      to: '2021-01-31',
      foodName: '김치',
      modelVersion: '3',
      minConfidence: '0.5',
      maxConfidence: '0.9',
    });
  });

  // T6
  it.each([
    ['all', undefined],
    ['false', false],
  ])('수정 여부 %s는 corrected를 %s로 보낸다', async (value, expected) => {
    respond([pair(7)]);
    const router = renderAt('/admin');
    await screen.findAllByRole('row');

    change('수정 여부', value);
    fireEvent.click(screen.getByRole('button', { name: '적용' }));

    await vi.waitFor(() =>
      expect(new URLSearchParams(router.state.location.search).get('corrected')).toBe(value),
    );
    await vi.waitFor(() => expect(lastQuery()?.corrected).toBe(expected));
  });

  // T7
  it('페이지를 넘기면 page를 바꿔 요청하고 양 끝에서는 버튼이 비활성이다', async () => {
    respond([pair(7)], 45);
    const router = renderAt('/admin');
    await screen.findAllByRole('row');
    const pager = screen.getByRole('navigation', { name: '페이지' });

    expect(within(pager).getByText('1 / 3 페이지')).toBeTruthy();
    expect(within(pager).getByRole('button', { name: '이전' })).toHaveProperty('disabled', true);
    fireEvent.click(within(pager).getByRole('button', { name: '다음' }));

    await vi.waitFor(() => expect(lastQuery()?.page).toBe(1));
    expect(router.state.location.search).toBe('?page=1');

    respond([pair(8)], 45, 2);
    await router.navigate('/admin?page=2');
    expect(await screen.findByText('3 / 3 페이지')).toBeTruthy();
    expect(screen.getByRole('button', { name: '다음' })).toHaveProperty('disabled', true);
    fireEvent.click(screen.getByRole('button', { name: '이전' }));
    await vi.waitFor(() => expect(lastQuery()?.page).toBe(1));
  });

  // T8
  it('쿼리가 있는 주소로 들어오면 입력란을 채우고 그 조건으로 요청한다', async () => {
    respond([pair(7)]);

    renderAt('/admin?from=2021-01-01&corrected=false&foodName=%EA%B9%80%EC%B9%98&page=1');

    await screen.findAllByRole('row');
    expect(field('시작일').value).toBe('2021-01-01');
    expect(field('수정 여부').value).toBe('false');
    expect(field('음식 이름').value).toBe('김치');
    expect(lastQuery()).toEqual(
      expect.objectContaining({ from: '2021-01-01', corrected: false, foodName: '김치', page: 1 }),
    );
  });

  // T9
  it('결과가 없으면 빈 결과 안내를 보인다', async () => {
    respond([]);

    renderAt('/admin');

    expect((await screen.findByText('조건에 맞는 검수 대상이 없어요.')).getAttribute('role')).toBe(
      'status',
    );
    expect(screen.queryByRole('table')).toBeNull();
  });

  // T10
  it.each([
    [{ 시작일: '2021-02-01', 종료일: '2021-01-01' }, '시작일이 종료일보다 늦어요.'],
    [{ '최소 신뢰도': '0.9', '최대 신뢰도': '0.5' }, '최소 신뢰도가 최대 신뢰도보다 커요.'],
    [{ '최대 신뢰도': '1.5' }, '신뢰도는 0부터 1 사이의 값으로 넣어 주세요.'],
  ])('잘못된 필터 %o는 안내만 하고 요청하지 않는다', async (inputs, message) => {
    respond([pair(7)]);
    renderAt('/admin');
    await screen.findAllByRole('row');
    const calls = vi.mocked(listCorrectionPairs).mock.calls.length;

    for (const [name, value] of Object.entries(inputs)) {
      change(name, value);
    }
    fireEvent.click(screen.getByRole('button', { name: '적용' }));

    expect(screen.getByRole('alert').textContent).toBe(message);
    expect(vi.mocked(listCorrectionPairs).mock.calls.length).toBe(calls);
  });

  // T10
  it('주소의 조건이 잘못됐으면 요청하지 않고 안내한다', () => {
    renderAt('/admin?from=2021-02-01&to=2021-01-01');

    expect(screen.getByRole('alert').textContent).toBe('시작일이 종료일보다 늦어요.');
    expect(listCorrectionPairs).not.toHaveBeenCalled();
  });

  // T11
  it.each([
    [400, '조건이 올바르지 않아요. 필터를 확인해 주세요.', false],
    [403, '검수 목록을 볼 권한이 없어요.', false],
    [500, '검수 목록을 불러오지 못했어요.', true],
  ])(
    '%i 오류는 안내를 보이고, 다시 시도할 수 있는 오류에만 버튼을 둔다',
    async (status, message, retry) => {
      vi.mocked(listCorrectionPairs).mockRejectedValue(new ApiError(status, undefined));

      renderAt('/admin');

      const alert = await screen.findByRole('alert');
      expect(within(alert).getByText(message)).toBeTruthy();
      const button = within(alert).queryByRole('button', { name: '다시 시도' });
      expect(button !== null).toBe(retry);
      if (button) {
        respond([pair(7)]);
        fireEvent.click(button);
        expect(await screen.findAllByRole('row')).toHaveLength(2);
        expect(listCorrectionPairs).toHaveBeenCalledTimes(2);
      }
    },
  );

  // 리뷰 F1: 다시 불러오는 동안 표와 버튼을 그대로 두어 키보드 초점을 지킨다
  it('다음 페이지와 필터 적용 뒤에도 누른 버튼에 초점이 남는다', async () => {
    respond([pair(7)], 45);
    renderAt('/admin');
    await screen.findAllByRole('row');

    const next = screen.getByRole('button', { name: '다음' });
    next.focus();
    respond([pair(8)], 45, 1);
    fireEvent.click(next);
    expect(screen.getByRole('status').textContent).toBe('검수 목록을 불러오는 중이에요.');
    await screen.findByText('2 / 3 페이지');
    expect(document.activeElement).toBe(next);

    const apply = screen.getByRole('button', { name: '적용' });
    apply.focus();
    change('음식 이름', '김치');
    fireEvent.click(apply);
    await vi.waitFor(() => expect(lastQuery()?.foodName).toBe('김치'));
    expect(document.activeElement).toBe(apply);
    expect(field('음식 이름').value).toBe('김치');
  });

  // 리뷰 F2
  it('전체 건수가 있는데 이 페이지가 비었으면 첫 페이지로 갈 수 있다', async () => {
    respond([], 21, 5);
    const router = renderAt('/admin?page=5');

    expect(await screen.findByText('이 페이지에는 검수 대상이 없어요.')).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: '첫 페이지로' }));

    await vi.waitFor(() => expect(router.state.location.search).toBe(''));
    await vi.waitFor(() => expect(lastQuery()?.page).toBe(0));
  });

  // 리뷰 F2
  it('서버 상한을 넘는 페이지는 상한으로 요청한다', async () => {
    respond([pair(7)], 1);

    renderAt('/admin?page=99999');

    await vi.waitFor(() => expect(lastQuery()?.page).toBe(10000));
  });

  // 리뷰 F3
  it('주소의 날짜 형식이 틀리면 그 값을 버리고, 신뢰도 형식이 틀리면 입력란에 보인 채 안내한다', async () => {
    respond([pair(7)]);
    renderAt('/admin?from=2021-13&minConfidence=abc');

    expect(field('시작일').value).toBe('');
    expect(field('최소 신뢰도').value).toBe('abc');
    expect(screen.getByRole('alert').textContent).toBe(
      '신뢰도는 0부터 1 사이의 값으로 넣어 주세요.',
    );
    expect(listCorrectionPairs).not.toHaveBeenCalled();

    change('최소 신뢰도', '0.5.');
    fireEvent.click(screen.getByRole('button', { name: '적용' }));
    expect(
      within(screen.getByRole('form', { name: '검수 목록 필터' })).getByRole('alert').textContent,
    ).toBe('신뢰도는 0부터 1 사이의 값으로 넣어 주세요.');
    expect(listCorrectionPairs).not.toHaveBeenCalled();
  });

  // 리뷰 F6: 음식 이름 100자 상한(서버 규칙과 같다)
  it('음식 이름이 100자를 넘으면 안내만 하고 요청하지 않는다', async () => {
    respond([pair(7)]);
    renderAt('/admin');
    await screen.findAllByRole('row');
    const calls = vi.mocked(listCorrectionPairs).mock.calls.length;

    change('음식 이름', '가'.repeat(101));
    fireEvent.click(screen.getByRole('button', { name: '적용' }));

    expect(screen.getByRole('alert').textContent).toBe('음식 이름은 100자까지 넣을 수 있어요.');
    expect(vi.mocked(listCorrectionPairs).mock.calls.length).toBe(calls);
  });
});
