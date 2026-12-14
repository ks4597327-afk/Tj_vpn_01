import { initializeApp, getApps, FirebaseApp } from 'firebase/app';
import {
  getAuth,
  GoogleAuthProvider,
  signInWithEmailAndPassword,
  signInWithPopup,
  signOut,
  Auth,
  User,
} from 'firebase/auth';

export interface FirebaseWebConfig {
  apiKey: string;
  authDomain: string;
  projectId: string;
}

export function getFirebaseWebConfig(): FirebaseWebConfig | null {
  const apiKey = import.meta.env.VITE_FIREBASE_API_KEY?.trim() ?? '';
  const authDomain = import.meta.env.VITE_FIREBASE_AUTH_DOMAIN?.trim() ?? '';
  const projectId = import.meta.env.VITE_FIREBASE_PROJECT_ID?.trim() ?? '';
  if (!apiKey || !projectId) {
    return null;
  }
  return {
    apiKey,
    authDomain: authDomain || `${projectId}.firebaseapp.com`,
    projectId,
  };
}

let cachedApp: FirebaseApp | null = null;
let cachedAuth: Auth | null = null;

export function getAdminAuth(): Auth | null {
  if (cachedAuth) return cachedAuth;
  const config = getFirebaseWebConfig();
  if (!config) return null;
  cachedApp = getApps()[0] ?? initializeApp(config);
  cachedAuth = getAuth(cachedApp);
  return cachedAuth;
}

export async function signInAdminWithGoogle(): Promise<User> {
  const auth = getAdminAuth();
  if (!auth) {
    throw new Error('Firebase Web configuration missing (set VITE_FIREBASE_API_KEY in .env).');
  }
  const provider = new GoogleAuthProvider();
  provider.setCustomParameters({ prompt: 'select_account' });
  const result = await signInWithPopup(auth, provider);
  return result.user;
}

export async function signInAdminWithEmail(email: string, password: string): Promise<User> {
  const auth = getAdminAuth();
  if (!auth) {
    throw new Error('Firebase Web configuration missing (set VITE_FIREBASE_API_KEY in .env).');
  }
  const result = await signInWithEmailAndPassword(auth, email.trim(), password);
  return result.user;
}

export async function signOutAdmin(): Promise<void> {
  const auth = getAdminAuth();
  if (auth) {
    await signOut(auth);
  }
}
