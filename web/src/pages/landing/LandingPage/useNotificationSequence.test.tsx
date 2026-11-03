import { act, cleanup, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { useNotificationSequence } from './useNotificationSequence';

let top = 100;
let sceneHeight = 1800;
const disconnect = vi.fn();
function Stack({ staticScene = false }: { staticScene?: boolean }) {
  const { sceneRef, stageRef, stackRef } = useNotificationSequence(staticScene);
  return (
    <section ref={sceneRef}>
      <div ref={stageRef}>
        <div ref={stackRef} role="group" aria-label="알림 예시" />
      </div>
    </section>
  );
}
function scrollTo(value: number, event = 'scroll') {
  top = value;
  act(() => {
    window.dispatchEvent(new Event(event));
    vi.advanceTimersByTime(20);
  });
}
const count = () => screen.getByRole('group', { name: '알림 예시' }).dataset.count;
beforeEach(() => {
  top = 100;
  sceneHeight = 1800;
  vi.useFakeTimers();
  vi.spyOn(HTMLElement.prototype, 'offsetHeight', 'get').mockImplementation(function (
    this: HTMLElement,
  ) {
    return this.tagName === 'SECTION' ? sceneHeight : 800;
  });
  vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockImplementation(
    () => ({ top }) as DOMRect,
  );
  vi.stubGlobal(
    'ResizeObserver',
    class {
      observe() {}
      disconnect = disconnect;
    },
  );
});
afterEach(() => {
  cleanup();
  vi.useRealTimers();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
  vi.clearAllMocks();
});
describe('스크롤 알림 누적', () => {
  it('스크롤 위치에 따라 세 알림을 쌓고 역스크롤하면 되돌린다', () => {
    render(<Stack />);
    expect(count()).toBe('0');
    scrollTo(-100);
    expect(count()).toBe('1');
    act(() => vi.advanceTimersByTime(10000));
    expect(count()).toBe('1');
    scrollTo(-400);
    expect(count()).toBe('2');
    scrollTo(-700);
    expect(count()).toBe('3');
    scrollTo(-3000);
    expect(count()).toBe('3');
    scrollTo(-400);
    expect(count()).toBe('2');
    scrollTo(300);
    expect(count()).toBe('0');
  });
  it('정지·모션 감소에서는 모두 표시하고 재개하면 현재 위치를 복원한다', () => {
    const { rerender } = render(<Stack />);
    scrollTo(-100);
    rerender(<Stack staticScene />);
    expect(count()).toBe('3');
    scrollTo(400);
    expect(count()).toBe('3');
    rerender(<Stack />);
    expect(count()).toBe('0');
  });
  it('크기 변경과 고정이 없는 낮은 화면에서도 순서대로 표시한다', () => {
    render(<Stack />);
    scrollTo(-400);
    expect(count()).toBe('2');
    sceneHeight = 2800;
    scrollTo(-400, 'resize');
    expect(count()).toBe('1');
    sceneHeight = 800;
    scrollTo(window.innerHeight * 0.7);
    expect(count()).toBe('0');
    scrollTo(window.innerHeight * 0.7 - 80);
    expect(count()).toBe('1');
    scrollTo(window.innerHeight * 0.7 - 250);
    expect(count()).toBe('2');
    scrollTo(window.innerHeight * 0.7 - 450);
    expect(count()).toBe('3');
  });
  it('해제 시 예약 프레임과 관찰자, 스크롤 리스너를 정리한다', () => {
    const remove = vi.spyOn(window, 'removeEventListener');
    const { unmount } = render(<Stack />);
    act(() => window.dispatchEvent(new Event('scroll')));
    unmount();
    expect(vi.getTimerCount()).toBe(0);
    expect(disconnect).toHaveBeenCalled();
    expect(remove).toHaveBeenCalledWith('scroll', expect.any(Function));
    expect(remove).toHaveBeenCalledWith('resize', expect.any(Function));
  });
});
