import { createContext, useContext, useMemo } from 'react';

// S1: geçici kullanıcı. S2'de Keycloak (OIDC) girişi ve gerçek roller ile değiştirilecek.
const AuthContext = createContext(null);

const DEV_USER = {
  username: 'gelistirici',
  fullName: 'Geliştirici Kullanıcı',
  roles: ['YONETICI', 'MUHASEBE', 'SATIS', 'DEPO'],
};

export function AuthProvider({ children }) {
  const value = useMemo(
    () => ({
      user: DEV_USER,
      hasRole: (role) => DEV_USER.roles.includes(role),
      logout: () => {},
    }),
    [],
  );
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth, AuthProvider içinde kullanılmalı');
  return ctx;
}
