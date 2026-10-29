/*
 * 쌍의 사진. 서버가 위치 정보(GPS)를 지운 바이트를 받아 객체 URL로 보인다(S15P31E101-205 D4).
 * `<img src>`는 Bearer 헤더를 보낼 수 없기 때문이다. 화면을 떠나거나 쌍이 바뀌면 객체 URL을 해제한다.
 */
import { useEffect, useState } from 'react';
import { getCorrectionPairPhoto } from '../../../api/admin';
import styles from './CorrectionPairDetailPage.module.css';

type PhotoState = { status: 'loading' } | { status: 'loaded'; url: string } | { status: 'error' };

/** 받은 결과와 그 사진의 쌍. 쌍이 바뀌면 아직 불러오는 중이다 */
type Loaded = { id: number } & ({ status: 'loaded'; url: string } | { status: 'error' });

export default function PairPhoto({ photoRecognitionId }: { photoRecognitionId: number }) {
  const [loaded, setLoaded] = useState<Loaded | null>(null);
  const state: PhotoState = loaded?.id === photoRecognitionId ? loaded : { status: 'loading' };

  useEffect(() => {
    let cancelled = false;
    let url: string | null = null;
    getCorrectionPairPhoto(photoRecognitionId).then(
      (blob) => {
        if (cancelled) {
          return;
        }
        url = URL.createObjectURL(blob);
        setLoaded({ id: photoRecognitionId, status: 'loaded', url });
      },
      () => !cancelled && setLoaded({ id: photoRecognitionId, status: 'error' }),
    );
    return () => {
      cancelled = true;
      if (url) {
        URL.revokeObjectURL(url);
      }
    };
  }, [photoRecognitionId]);

  if (state.status === 'loading') {
    return (
      <p className={styles.status} role="status">
        사진을 불러오는 중이에요.
      </p>
    );
  }
  if (state.status === 'error') {
    return (
      <p className={styles.status} role="alert">
        사진을 불러오지 못했어요.
      </p>
    );
  }
  return <img className={styles.photo} src={state.url} alt="검수 대상 식사 사진" />;
}
