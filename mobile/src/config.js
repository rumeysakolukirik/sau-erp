import Constants from 'expo-constants';

const extra = Constants.expoConfig?.extra ?? {};

/**
 * Sunucu adresleri. Öncelik: EXPO_PUBLIC_* ortam değişkenleri (.env), sonra app.json "extra".
 * Telefonda localhost telefonun kendisi olduğundan bilgisayarın ağ IP'si verilmelidir (bkz. .env.example).
 */
export const config = {
  apiUrl: process.env.EXPO_PUBLIC_API_URL ?? extra.apiUrl ?? 'http://localhost:8080',
  keycloakUrl: process.env.EXPO_PUBLIC_KEYCLOAK_URL ?? extra.keycloakUrl ?? 'http://localhost:8180',
  realm: extra.keycloakRealm ?? 'erp',
  clientId: extra.keycloakClientId ?? 'erp-mobile',
};

export const issuer = `${config.keycloakUrl}/realms/${config.realm}`;
