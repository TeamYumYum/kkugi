import { useEffect, useRef, useState } from 'react';

const clamp = (n: number) => Math.min(1, Math.max(0, n));
export const segment = (p: number, start: number, end: number) => {
  const t = clamp((p - start) / (end - start));
  return t * t * (3 - 2 * t);
};
const mix = (a: number, b: number, t: number) => a + (b - a) * t;

// Original films stay mounted when they leave their story and join the wall.
export function storyFrame(p: number, width: number, height: number) {
  const mobile = width < 700 && height >= 500;
  const recall = segment(p, 0.44, 0.56);
  const gather = segment(p, 0.72, 0.84);
  const word = segment(p, 0.88, 0.98);
  const scenes = [
    1 - segment(p, 0.135, 0.165),
    segment(p, 0.135, 0.165) * (1 - segment(p, 0.285, 0.315)),
    segment(p, 0.285, 0.315) * (1 - recall),
  ];
  const orbit = [
    [0.06, 0.01],
    [0.43, 0.02],
    [0.73, 0.58],
    [0.02, 0.7],
    [0.56, 0.78],
    [0.36, 0.76],
    [0.82, 0.22],
    [-0.07, 0.33],
    [0.2, -0.1],
  ];
  // Unequal rectangles tile the wall without stretching the video image.
  // Order: salad, trail, deadlift, hummus, running, bench, rest, squat, gym.
  const tiles = mobile
    ? [
        [0, 0, 5, 6],
        [5, 0, 7, 4],
        [5, 4, 7, 6],
        [0, 6, 5, 4],
        [0, 10, 7, 4],
        [7, 10, 5, 4],
        [0, 14, 4, 6],
        [4, 14, 4, 6],
        [8, 14, 4, 6],
      ]
    : [
        [0, 0, 5, 7],
        [5, 0, 9, 4],
        [14, 0, 6, 7],
        [5, 4, 5, 4],
        [10, 4, 4, 4],
        [0, 7, 5, 5],
        [14, 7, 6, 5],
        [5, 8, 4, 4],
        [9, 8, 5, 4],
      ];
  const columns = mobile ? 12 : 20;
  const rows = mobile ? 20 : 12;
  const gap = mobile ? 6 : 12;
  const unitW = (width - gap) / columns;
  const unitH = (height - gap) / rows;
  const cards = orbit.map(([x, y], i) => {
    const appear = i < 3 ? recall : segment(p, 0.56 + (i - 3) * 0.014, 0.6 + (i - 3) * 0.014);
    const [col, row, colSpan, rowSpan] = tiles[i];
    const gridW = unitW * colSpan - gap;
    const gridH = unitH * rowSpan - gap;
    const floatW = gridW * (mobile ? 0.75 : 0.7);
    const floatH = gridH * (mobile ? 0.75 : 0.7);
    const drift = Math.sin(p * 16 + i * 1.7) * 18 * (1 - gather);
    const floatX = width * x + drift;
    const floatY = height * y + Math.cos(p * 13 + i) * 12 * (1 - gather);
    const normal = i < 3 ? scenes[i] : 0;
    const fromX = width * (mobile ? 0.06 : 0.045);
    const fromY = height * (mobile ? 0.08 : 0.12);
    const fromW = width * (mobile ? 0.88 : 0.54);
    const fromH = height * (mobile ? 0.52 : 0.76);
    const enter = i < 3 ? recall : 1;
    return {
      x: mix(mix(fromX, floatX, enter), gap + col * unitW, gather),
      y: mix(mix(fromY, floatY, enter), gap + row * unitH, gather),
      w: mix(mix(fromW, floatW, enter), gridW, gather),
      h: mix(mix(fromH, floatH, enter), gridH, gather),
      opacity: Math.max(normal, appear),
      rotation: (i % 2 ? 1 : -1) * (3 + (i % 3)) * appear * (1 - gather),
    };
  });
  return { cards, scenes, recall, gather, word };
}

/** Native scroll only; RAF batches events and React updates only for playable cards. */
export function useStoryScroll(staticScene: boolean) {
  const sceneRef = useRef<HTMLElement>(null);
  const stageRef = useRef<HTMLDivElement>(null);
  const [activeMask, setActiveMask] = useState(1 | (1 << 12));
  useEffect(() => {
    const scene = sceneRef.current;
    const stage = stageRef.current;
    if (!scene || !stage) return;
    let frame = 0;
    const update = () => {
      frame = 0;
      const distance = scene.offsetHeight - stage.offsetHeight;
      const p = staticScene
        ? 1
        : distance > 0
          ? clamp(-scene.getBoundingClientRect().top / distance)
          : 1;
      scene.style.setProperty('--progress', String(p));
      const state = storyFrame(p, stage.clientWidth, stage.clientHeight);
      for (const property of ['recall', 'gather', 'word'] as const) {
        scene.style.setProperty(`--${property}`, String(state[property]));
      }
      state.scenes.forEach((opacity, i) => scene.style.setProperty(`--copy-${i}`, String(opacity)));
      let mask = state.scenes.reduce(
        (bits, opacity, i) => (opacity > 0.01 ? bits | (1 << (12 + i)) : bits),
        0,
      );
      stage.querySelectorAll<HTMLElement>('[data-story-card]').forEach((card, i) => {
        const value = state.cards[i];
        if (!value) return;
        card.style.setProperty('--x', `${value.x}px`);
        card.style.setProperty('--y', `${value.y}px`);
        card.style.setProperty('--w', `${value.w}px`);
        card.style.setProperty('--h', `${value.h}px`);
        card.style.setProperty('--angle', `${value.rotation}deg`);
        card.style.setProperty('--opacity', String(value.opacity));
        if (value.opacity > 0.01) mask |= 1 << i;
      });
      setActiveMask((old) => (old === mask ? old : mask));
    };
    schedule();
    function schedule() {
      if (!frame) frame = requestAnimationFrame(update);
    }
    window.addEventListener('scroll', schedule, { passive: true });
    window.addEventListener('resize', schedule);
    const observer = typeof ResizeObserver === 'undefined' ? null : new ResizeObserver(schedule);
    observer?.observe(scene);
    observer?.observe(stage);
    return () => {
      cancelAnimationFrame(frame);
      observer?.disconnect();
      window.removeEventListener('scroll', schedule);
      window.removeEventListener('resize', schedule);
    };
  }, [staticScene]);
  return { sceneRef, stageRef, activeMask };
}
