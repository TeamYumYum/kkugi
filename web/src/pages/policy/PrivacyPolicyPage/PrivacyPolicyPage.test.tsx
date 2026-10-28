import { cleanup, render, screen, within } from '@testing-library/react';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';
import PrivacyPolicyPage from './index';

/*
 * 플랜 S15P31E101-278 T2~T7. 처리 항목은 Play 데이터 보안 답변과, 보관·처리 기간은 REQ-NF-09·Q-NF-04와
 * 계정 삭제 안내 페이지와 맞춰 고정한다. 문구를 바꾸려면 기준과 대조한 뒤 이 테스트도 함께 고친다.
 */
function renderPage() {
  const router = createMemoryRouter([{ path: '/', element: <PrivacyPolicyPage /> }]);
  render(<RouterProvider router={router} />);
}

function section(name: string): HTMLElement {
  return screen.getByRole('region', { name });
}

afterEach(cleanup);

describe('PrivacyPolicyPage', () => {
  // T2
  it('처리하는 개인정보 항목을 Play 데이터 보안 답변과 같게 보여 준다', () => {
    renderPage();

    const items = within(
      screen.getByRole('list', { name: '회원 가입과 서비스 이용에 아래 정보를 처리해요.' }),
    )
      .getAllByRole('listitem')
      .map((item) => item.textContent ?? '');
    expect(items).toEqual([
      '소셜 로그인 정보: 카카오 또는 구글 계정의 회원 식별자',
      '소셜 계정 이메일 주소(소셜 서비스가 제공하는 경우에만)',
      '닉네임',
      '프로필: 건강 목표, 성별, 생년월일, 키, 몸무게, 활동량',
      '체중 기록',
      '운동 기록: 루틴과 운동 일정, 운동 종목, 세트별 무게·횟수·시간, 운동 시작·종료 시각',
      '식사 기록: 음식 이름과 양, 영양 정보, 먹은 시각, 끼니 구분',
      '식사 사진과 그 사진에서 음식을 알아본 인식 결과, 회원이 고친 값',
    ]);
    const generated = within(
      screen.getByRole('list', { name: '위 정보로 꾸기가 아래 정보를 만들어 함께 보관해요.' }),
    )
      .getAllByRole('listitem')
      .map((item) => item.textContent ?? '');
    expect(generated).toEqual([
      '코칭 기록: 목표 칼로리와 영양 비율, 하루 목표, 주간 운동 목표와 달성 판정',
      '꾸기 성장 기록: 하루·주간 목표 달성 판정과 연속 기록',
    ]);
  });

  // T3
  it('탈퇴 후 최대 2일 안에 삭제·비식별화한다고 안내한다', () => {
    renderPage();

    const retention = section('3. 보유·이용 기간');
    expect(within(retention).getByText(/탈퇴 후 최대 2일 안에/)).toBeTruthy();
    expect(
      within(retention).getByText(/\(비식별화\) 꾸기 서비스를 종료할 때까지 보관해요/),
    ).toBeTruthy();
  });

  // T4
  it('사진에 얼굴이 담길 수 있고 촬영 위치는 저장하기 전에 지운다고 안내한다', () => {
    renderPage();

    const items = section('2. 처리하는 개인정보 항목');
    expect(
      within(items).getByText(/얼굴처럼 누구인지 알아볼 수 있는 모습이 함께 찍힐 수 있어요/),
    ).toBeTruthy();
    expect(within(items).getByText(/촬영 위치\(GPS\)는 저장하기 전에 지워요/)).toBeTruthy();
    expect(screen.queryByText(/원본 사진에 함께 저장돼요/)).toBeNull();
  });

  // T5
  it('처리 위탁과 제3자 제공 여부를 보여 준다', () => {
    renderPage();

    const sharing = section('5. 개인정보의 제3자 제공과 처리 위탁');
    expect(
      within(sharing).getByText('꾸기는 회원의 개인정보를 다른 회사나 기관에 제공하지 않아요.'),
    ).toBeTruthy();
    const table = within(sharing).getByRole('table', { name: '처리 위탁' });
    expect(within(table).getByRole('cell', { name: 'Amazon Web Services(AWS)' })).toBeTruthy();
  });

  // T6
  it('메일 요청을 10일 안에 처리하고 계정 삭제 안내로 이어 준다', () => {
    renderPage();

    const rights = section('6. 회원의 권리와 행사 방법');
    expect(within(rights).getByText(/요청을 받은 날부터 10일 이내에/)).toBeTruthy();
    expect(
      within(rights).getByRole('link', { name: '꾸기 계정 삭제 안내' }).getAttribute('href'),
    ).toBe('/account-deletion');
    expect(
      within(section('9. 개인정보 보호책임자'))
        .getByRole('link', { name: 'ssafykkugi@gmail.com' })
        .getAttribute('href'),
    ).toBe('mailto:ssafykkugi@gmail.com');
  });

  // T7
  it('만 14세 미만은 이용할 수 없다고 안내한다', () => {
    renderPage();

    expect(
      within(section('8. 만 14세 미만 아동')).getByText(
        '꾸기는 만 14세 미만 아동이 이용할 수 없어요.',
      ),
    ).toBeTruthy();
  });
});
