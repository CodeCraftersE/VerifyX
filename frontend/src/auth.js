const STORAGE_KEY = 'ai_attendance_auth';
const DEVICE_KEY = 'ai_attendance_device_id';

export function getAuth() {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
}

export function setAuth(authData) {
  localStorage.setItem(STORAGE_KEY, JSON.stringify(authData));
}

export function clearAuth() {
  localStorage.removeItem(STORAGE_KEY);
}

/**
 * Returns a persistent browser/device identifier stored separately from the JWT
 * so logging out does NOT clear device binding.
 */
export function getDeviceId() {
  let id = localStorage.getItem(DEVICE_KEY);
  if (!id) {
    if (typeof crypto !== 'undefined' && crypto.randomUUID) {
      id = `dev-${crypto.randomUUID()}`;
    } else {
      id = `dev-${Date.now()}-${Math.random().toString(36).slice(2, 12)}`;
    }
    localStorage.setItem(DEVICE_KEY, id);
  }
  return id;
}
