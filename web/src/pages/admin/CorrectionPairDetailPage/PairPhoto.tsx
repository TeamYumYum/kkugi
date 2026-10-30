/*
 * 쌍의 사진(REQ-MEAL-12, S15P31E101-389). 상세 응답의 `photoUrl`(S3 GET presigned URL, 10분 유효)을 `<img src>`로 바로 쓴다.
 * 이 주소는 인증 헤더 없이 읽는다. 서명이 담긴 주소가 다른 곳으로 새지 않게 리퍼러를 보내지 않는다.
 * S3로 옮기기 전에 저장된 사진이면 주소가 null이다.
 *
 * 사진을 읽지 못하면(유효 시간이 지나 403 등) 상세를 한 번만 다시 불러 새 주소로 바꾼다.
 * 새 주소로도 읽지 못하거나 다시 부르기가 실패하면 안내를 보인다. 쌍이나 주소가 바뀌면 부모가 `key`로 상태를 새로 만든다.
 */
import { useState } from 'react';
import styles from './CorrectionPairDetailPage.module.css';

type PhotoState =
  | { status: 'shown'; url: string; retried: boolean }
  | { status: 'refreshing' }
  | { status: 'none' }
  | { status: 'error' };

export default function PairPhoto({
  photoUrl,
  onRefresh,
}: {
  photoUrl: string | null;
  /** 상세를 다시 불러 새 사진 주소를 돌려준다 */
  onRefresh: () => Promise<string | null>;
}) {
  const [state, setState] = useState<PhotoState>(
    photoUrl === null ? { status: 'none' } : { status: 'shown', url: photoUrl, retried: false },
  );

  function handleError() {
    if (state.status !== 'shown' || state.retried) {
      setState({ status: 'error' });
      return;
    }
    setState({ status: 'refreshing' });
    onRefresh().then(
      (url) =>
        setState(url === null ? { status: 'none' } : { status: 'shown', url, retried: true }),
      () => setState({ status: 'error' }),
    );
  }

  if (state.status === 'none') {
    return <p className={styles.status}>사진 없음</p>;
  }
  if (state.status === 'refreshing') {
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
  return (
    <img
      className={styles.photo}
      src={state.url}
      alt="검수 대상 식사 사진"
      referrerPolicy="no-referrer"
      onError={handleError}
    />
  );
}
