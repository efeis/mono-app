// API HELPER
// one place that talks to the backend: adds the session token and handles expired sessions.

const BACKEND_URL = import.meta.env.VITE_BACKEND_URL;

export const getUsername = () => localStorage.getItem("username");
export const getToken = () => localStorage.getItem("token");

// called after a successful login/register
export function saveSession(username, token) {
  localStorage.setItem("username", username);
  localStorage.setItem("token", token);
}

export function clearSession() {
  localStorage.removeItem("username");
  localStorage.removeItem("token");
}

// fetch wrapper: sends "Authorization: Bearer <token>" when logged in.
// on 401 (missing/expired token) the session is cleared and the user goes back to /auth.
export async function apiFetch(path, options = {}) {
  const token = getToken();
  const headers = { ...(options.headers || {}) };
  if (token) headers.Authorization = `Bearer ${token}`;

  const res = await fetch(`${BACKEND_URL}${path}`, { ...options, headers });

  if (res.status === 401) {
    clearSession();
    window.location.hash = "#/auth"; // HashRouter route
  }
  return res;
}
