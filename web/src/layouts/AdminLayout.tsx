/*
 * 관리자 레이아웃(`/admin/*`). 역할 가드(routes/RequireRole) 안에서만 렌더된다.
 * 관리자 화면은 3개를 넘기지 않는다(ADR-10). 로그아웃하면 세션을 지우고 로그인 화면으로 간다(S15P31E101-266).
 * 배치는 iCloud 웹 구조다. 상단바에 브랜드와 로그아웃, 왼쪽 옆 메뉴, 오른쪽 본문(S15P31E101-293).
 */
import { useState } from 'react';
import { NavLink, Outlet, useNavigate } from 'react-router';
import { logout } from '../api/auth';
import { path } from '../routes/paths';
import styles from './Layout.module.css';

export default function AdminLayout() {
  const navigate = useNavigate();
  const [loggingOut, setLoggingOut] = useState(false);

  async function handleLogout() {
    setLoggingOut(true);
    await logout();
    navigate(path.login(), { replace: true });
  }

  return (
    <div className={styles.shell}>
      <header className={styles.header}>
        <span className={styles.brand}>
          <span className={styles.brandMark} aria-hidden="true" />
          냠냠코치 관리자
        </span>
        <div className={styles.headerActions}>
          <button
            className={styles.ghostButton}
            type="button"
            onClick={handleLogout}
            disabled={loggingOut}
          >
            로그아웃
          </button>
        </div>
      </header>
      <aside className={styles.sidebar}>
        <nav aria-label="관리자 메뉴">
          <ul className={styles.nav}>
            <li>
              <NavLink className={styles.navLink} to={path.adminHome()}>
                <ListIcon />
                검수 목록
              </NavLink>
            </li>
            <li>
              <NavLink className={styles.navLink} to={path.home()}>
                <GridIcon />
                대시보드로
              </NavLink>
            </li>
          </ul>
        </nav>
      </aside>
      <div className={styles.content}>
        <Outlet />
      </div>
    </div>
  );
}

function ListIcon() {
  return (
    <svg className={styles.navIcon} viewBox="0 0 20 20" fill="none" aria-hidden="true">
      <path
        d="M7 5h10M7 10h10M7 15h10M3 5h.01M3 10h.01M3 15h.01"
        stroke="currentColor"
        strokeWidth="1.8"
        strokeLinecap="round"
      />
    </svg>
  );
}

function GridIcon() {
  return (
    <svg className={styles.navIcon} viewBox="0 0 20 20" fill="none" aria-hidden="true">
      <rect x="3" y="3" width="6" height="6" rx="1.5" stroke="currentColor" strokeWidth="1.6" />
      <rect x="11" y="3" width="6" height="6" rx="1.5" stroke="currentColor" strokeWidth="1.6" />
      <rect x="3" y="11" width="6" height="6" rx="1.5" stroke="currentColor" strokeWidth="1.6" />
      <rect x="11" y="11" width="6" height="6" rx="1.5" stroke="currentColor" strokeWidth="1.6" />
    </svg>
  );
}
