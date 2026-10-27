/*
 * 관리자 레이아웃(`/admin/*`). 역할 가드(routes/RequireRole) 안에서만 렌더된다.
 * 관리자 화면은 3개를 넘기지 않는다(ADR-10). 로그아웃하면 세션을 지우고 로그인 화면으로 간다(S15P31E101-266).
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
        <span className={styles.brand}>냠냠코치 관리자</span>
        <nav aria-label="관리자 메뉴">
          <ul className={styles.nav}>
            <li>
              <NavLink to={path.adminHome()} end>
                관리자 홈
              </NavLink>
            </li>
            <li>
              <NavLink to={path.home()}>대시보드로</NavLink>
            </li>
            <li>
              <button type="button" onClick={handleLogout} disabled={loggingOut}>
                로그아웃
              </button>
            </li>
          </ul>
        </nav>
      </header>
      <Outlet />
    </div>
  );
}
