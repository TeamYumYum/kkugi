import { cleanup, render, screen, within } from '@testing-library/react';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';
import AccountDeletionPage from './index';

/*
 * 플랜 S15P31E101-287 T2~T7. 지워지는 데이터와 남는 데이터 문구는 REQ-NF-09·Q-NF-04에 맞춰 고정한다.
 * 문구를 바꾸려면 요구사항과 대조한 뒤 이 테스트도 함께 고친다.
 */
function renderPage() {
  const router = createMemoryRouter([{ path: '/', element: <AccountDeletionPage /> }]);
  render(<RouterProvider router={router} />);
}

function listItems(name: string): string[] {
  return within(screen.getByRole('list', { name }))
    .getAllByRole('listitem')
    .map((item) => item.textContent ?? '');
}

function section(name: string): HTMLElement {
  return screen.getByRole('region', { name });
}

afterEach(cleanup);

describe('AccountDeletionPage', () => {
  // T2
  it('앱의 마이 탭에서 탈퇴하는 방법을 안내한다', () => {
    renderPage();

    const inApp = section('앱에서 탈퇴하기');
    expect(within(inApp).getByText('꾸기 앱에 로그인한 뒤 마이 탭을 열어요.')).toBeTruthy();
    expect(within(inApp).getByText('마이 탭에서 탈퇴를 선택해요.')).toBeTruthy();
  });

  // T3
  it('탈퇴하면 지워지는 데이터를 REQ-NF-09대로 보여 준다', () => {
    renderPage();

    expect(listItems('지워지는 데이터')).toEqual([
      '프로필(닉네임, 건강 목표, 성별, 생년월일, 키, 몸무게, 활동량)',
      '로그인에 쓴 소셜 계정 연결 정보(카카오, 구글)',
      '체중 기록',
      '운동 기록',
      '코칭 기록(목표 칼로리와 목표 달성 기록)',
      '꾸기 성장 기록',
      '사진 없이 남긴 식사 기록',
      '알림을 받을 기기 정보(기기 식별자, 알림 토큰)',
    ]);
  });

  // T4
  it('비식별화해 남기는 데이터와 그 이유·기간을 보여 준다', () => {
    renderPage();

    expect(listItems('남는 데이터')).toEqual([
      '식사 사진(기록에서 지웠거나 저장하지 않은 사진도 포함해요)',
      '사진에서 음식을 알아본 AI 인식 결과',
      '회원이 고친 값과 그 식사의 기록(음식 이름과 양, 먹은 시각, 끼니 구분)',
    ]);
    const kept = section('남는 데이터');
    expect(
      within(kept).getByText(/회원과의 연결을 끊어 누구의 기록인지 알 수 없게 한 뒤\(비식별화\)/),
    ).toBeTruthy();
    expect(
      within(kept).getByText('음식 인식 모델 개선과 관리자 검수에 써요.', { exact: false }),
    ).toBeTruthy();
    expect(
      within(kept).getByText('꾸기 서비스를 종료할 때까지 보관해요.', { exact: false }),
    ).toBeTruthy();
    expect(
      within(kept).getByText(/사진 자체에 얼굴처럼 누구인지 알아볼 수 있는 모습/),
    ).toBeTruthy();
  });

  // T5
  it('탈퇴는 되돌릴 수 없고 다시 로그인하면 새 회원이 된다고 안내한다', () => {
    renderPage();

    const before = section('탈퇴하기 전에 알아 두세요');
    expect(within(before).getByText(/탈퇴는 되돌릴 수 없어요/)).toBeTruthy();
    expect(
      within(before).getByText(
        '탈퇴한 뒤 같은 소셜 계정으로 다시 로그인하면 이전 기록이 없는 새 회원으로 가입돼요.',
      ),
    ).toBeTruthy();
  });

  // T6
  it('요청 메일 주소를 mailto 링크로 보여 준다', () => {
    renderPage();

    const href = screen.getByRole('link', { name: 'ssafykkugi@gmail.com' }).getAttribute('href');
    expect(href).toBe(
      `mailto:ssafykkugi@gmail.com?subject=${encodeURIComponent('꾸기 계정 삭제 요청')}`,
    );
  });

  // T7
  it('본인 확인에 필요한 정보를 안내하고 비밀번호나 토큰은 받지 않는다', () => {
    renderPage();

    expect(listItems('본인인지 확인할 수 있게 메일에 아래 정보를 적어 주세요.')).toEqual([
      '가입할 때 쓴 소셜 로그인 서비스(카카오 또는 구글)',
      '그 소셜 계정의 이메일 주소',
      '꾸기에서 쓰던 닉네임(알고 있다면)',
    ]);
    expect(
      within(section('메일로 삭제 요청하기')).getByText(
        /비밀번호, 인증 코드, 로그인 토큰은 보내지 마세요/,
      ),
    ).toBeTruthy();
  });

  // 플랜 S15P31E101-278 T8
  it('탈퇴 후 최대 2일과 메일 요청 10일 기한을 안내하고 개인정보처리방침으로 이어 준다', () => {
    renderPage();

    expect(within(section('지워지는 데이터')).getByText(/탈퇴 후 최대 2일 안에/)).toBeTruthy();
    expect(
      within(section('메일로 삭제 요청하기')).getByText(/요청을 받은 날부터 10일 이내에/),
    ).toBeTruthy();
    expect(screen.getByRole('link', { name: '개인정보처리방침' }).getAttribute('href')).toBe(
      '/privacy',
    );
  });
});
