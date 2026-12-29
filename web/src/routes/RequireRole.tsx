/*
 * 역할 가드(REQ-MEMBER-13, S15P31E101-266).
 *
 * 로그인 전이면 로그인 화면으로 보내고, 로그인한 뒤 돌아올 경로를 `next`에 담는다. 역할이 맞지 않으면 거부 화면을 보여 주고,
 * 거기서 로그아웃한 뒤 다른 계정으로 로그인할 수 있게 한다.
 * 세션이 만료되거나 로그아웃하면 다시 그려져 로그인 화면으로 간다.
 * 서버 인가를 대신하지 않는다. 관리자 API는 서버가 역할을 다시 검사하고, 결제 API는 서버가 주문한 회원을 다시 확인한다.
 */
import { useState, type ReactNode } from 'react';
import { Navigate, useLocation, useNavigate } from 'react-router';
import { logout } from '../api/auth';
import { useCurrentRole, type Role } from '../hooks/useCurrentRole';
import { path } from './paths';

const ROLE_LABEL: Record<Role, string> = { ADMIN: '관리자', USER: '회원' };

type RequireRoleProps = {
  requiredRole: Role;
  children: ReactNode;
};

export default function RequireRole({ requiredRole, children }: RequireRoleProps) {
  const currentRole = useCurrentRole();
  const location = useLocation();
  const navigate = useNavigate();
  const [switching, setSwitching] = useState(false);

  // 이메일을 잘못 넣은 관리자가 거부 화면에서 다른 계정으로 다시 로그인한다
  async function handleSwitchAccount() {
    setSwitching(true);
    await logout();
    navigate(path.login(location.pathname + location.search), { replace: true });
  }

  if (currentRole === null) {
    return <Navigate to={path.login(location.pathname + location.search)} replace />;
  }

  if (currentRole !== requiredRole) {
    return (
      <main>
        <h1>접근 권한이 없습니다</h1>
        <p>이 화면은 {ROLE_LABEL[requiredRole]}만 볼 수 있습니다.</p>
        <button type="button" onClick={handleSwitchAccount} disabled={switching}>
          다른 계정으로 로그인
        </button>
      </main>
    );
  }

  return children;
}
