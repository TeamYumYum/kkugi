/*
 * 로그인 화면(`/login`, S15P31E101-266). 개발용 이메일 로그인으로 토큰을 받고 `next` 경로로 돌아간다.
 *
 * 레이아웃 없이 단독으로 보인다. 관리자·대시보드 화면 수 상한(ADR-10)에 넣지 않는다.
 * 재발급이 실패해 이 화면에 왔으면 만료 안내를 보여 준다(REQ-MEMBER-04).
 */
import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useNavigate, useSearchParams } from 'react-router';
import { loginWithDevEmail } from '../../../api/auth';
import { ApiError } from '../../../api/client';
import { consumeExpiredNotice } from '../../../api/session';
import { safeNextPath } from '../../../routes/paths';
import styles from './LoginPage.module.css';

function errorMessage(error: unknown): string {
  if (error instanceof ApiError && error.status === 404) {
    return '개발용 로그인이 꺼져 있거나 서버에 닿지 못했어요. 서버 설정과 주소를 확인해 주세요.';
  }
  if (error instanceof ApiError && error.status === 400) {
    return '이메일 형식이 올바르지 않아요.';
  }
  return '로그인하지 못했어요. 잠시 뒤 다시 시도해 주세요.';
}

export default function LoginPage() {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const [expired] = useState(consumeExpiredNotice);
  const [email, setEmail] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const noticeRef = useRef<HTMLParagraphElement>(null);

  // 처음부터 그려진 안내는 스크린 리더가 읽지 않을 수 있어 초점을 옮긴다
  useEffect(() => {
    if (expired) {
      noticeRef.current?.focus();
    }
  }, [expired]);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSubmitting(true);
    setError(null);
    try {
      await loginWithDevEmail(email.trim());
      navigate(safeNextPath(searchParams.get('next')), { replace: true });
    } catch (e) {
      setError(errorMessage(e));
      setSubmitting(false);
    }
  }

  return (
    <main className={styles.page}>
      <div className={styles.card}>
        <span className={styles.mark} aria-hidden="true" />
        <h1 className={styles.title}>로그인</h1>
        {expired && (
          <p className={styles.notice} role="status" tabIndex={-1} ref={noticeRef}>
            로그인이 만료됐어요. 다시 로그인해 주세요.
          </p>
        )}
        <form className={styles.form} onSubmit={handleSubmit} noValidate>
          <label className={styles.label} htmlFor="login-email">
            이메일
          </label>
          <input
            id="login-email"
            className={styles.input}
            type="email"
            autoComplete="username"
            required
            value={email}
            onChange={(event) => setEmail(event.target.value)}
            aria-describedby="login-help"
          />
          <p id="login-help" className={styles.help}>
            개발용 이메일 로그인이에요. 관리자로 지정된 계정만 관리자 화면에 들어갈 수 있어요.
          </p>
          {error && (
            <p className={styles.error} role="alert">
              {error}
            </p>
          )}
          <button className={styles.button} type="submit" disabled={submitting || !email.trim()}>
            {submitting ? '로그인하는 중' : '로그인'}
          </button>
        </form>
      </div>
    </main>
  );
}
