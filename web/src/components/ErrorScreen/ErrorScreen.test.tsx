import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import ErrorScreen from './index';

describe('ErrorScreen', () => {
  it('오류 번호를 제목으로, 꾸기 그림과 넘긴 안내를 보여 준다', () => {
    render(
      <ErrorScreen code="404" image="kkugi/error-404.png">
        <p>
          <a href="/">홈</a>으로 가 보세요.
        </p>
      </ErrorScreen>,
    );

    expect(screen.getByRole('heading', { level: 1, name: 'Error 404' })).toBeTruthy();
    expect(screen.getByRole('img', { name: '꾸기' }).getAttribute('src')).toBe(
      '/kkugi/error-404.png',
    );
    expect(screen.getByRole('link', { name: '홈' })).toBeTruthy();
  });
});
