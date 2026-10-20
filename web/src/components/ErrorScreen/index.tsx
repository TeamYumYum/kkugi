/*
 * 오류 화면의 공통 모양. 왼쪽에 꾸기 그림, 오른쪽에 오류 번호와 안내 문장을 둔다.
 * 안내 문장 안의 링크와 버튼은 화면(pages/)이 만들어 넘긴다. 공용 컴포넌트는 routes/를 import할 수 없기 때문이다.
 */
import type { ReactNode } from 'react';
import styles from './ErrorScreen.module.css';

type ErrorScreenProps = {
  /** "404", "500"처럼 제목에 굵게 보일 번호 */
  code: string;
  /** web/public 기준 그림 경로. 예: `kkugi/error-404.png` */
  image: string;
  children: ReactNode;
};

export default function ErrorScreen({ code, image, children }: ErrorScreenProps) {
  return (
    <main className={styles.screen}>
      <div className={styles.figure}>
        <img className={styles.image} src={`${import.meta.env.BASE_URL}${image}`} alt="꾸기" />
      </div>
      <div className={styles.body}>
        <h1 className={styles.title}>
          Error <strong className={styles.code}>{code}</strong>
        </h1>
        <div className={styles.message}>{children}</div>
        <p className={styles.wordmark} aria-hidden="true">
          꾸기
        </p>
      </div>
    </main>
  );
}
