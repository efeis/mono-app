import { Navigate, useLocation } from "react-router-dom";
import { getToken, getUsername } from "../api";

export default function RequireAuth({ children }) {
  const username = getUsername();
  const token = getToken();
  const location = useLocation();

  // logged in = username + session token (old sessions without a token have to log in again)
  if (!username || !token) {
    // Redirect unauthenticated users to /auth
    return <Navigate to="/auth" state={{ from: location }} replace />;
  }
  return children;
}
