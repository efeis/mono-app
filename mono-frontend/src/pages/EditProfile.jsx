import { useState, useEffect, useRef } from "react";
import { useNavigate } from "react-router-dom";
import { apiFetch, getUsername } from "../api";

export default function EditProfile() {
  const navigate = useNavigate();
  const username = getUsername();
  const [fullName, setFullName] = useState("");
  const [email, setEmail]       = useState("");
  const [bio, setBio]           = useState("");
  // fields the user already typed in: the profile that loads afterwards must not overwrite them
  const edited = useRef(new Set());
  const change = (field, setter) => (e) => {
    edited.current.add(field);
    setter(e.target.value);
  };

  useEffect(() => {
    if (!username) return;
    let cancelled = false;
    apiFetch(`/api/users/profile?username=${encodeURIComponent(username)}`)
      .then(res => res.json())
      .then(data => {
        if (cancelled) return;
        if (!edited.current.has("fullName")) setFullName(data.fullName || "");
        if (!edited.current.has("email"))    setEmail(data.email || "");
        if (!edited.current.has("bio"))      setBio(data.bio || "");
      })
      .catch(err => console.error("failed to load profile", err));
    return () => { cancelled = true; };
  }, [username]);

  const handleSubmit = async (e) => {
    e.preventDefault();
    const body = { fullName, email, bio }; // the backend takes the user from the token

    try {
      const res = await apiFetch(`/api/users/profile`, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body),
      });
      if (res.status === 401) return; // apiFetch already sent us to /auth
      if (res.status === 409) {
        alert("📧 that e-mail is already used by another account.");
        return;
      }
      if (!res.ok) throw new Error(`status ${res.status}`);
      navigate(`/profile/${username}`);
    } catch (err) {
      alert("❌ Failed to update profile.");
    }
  };

  return (
    <div style={{
      maxWidth: "600px",
      margin: "2rem auto",
      padding: "2rem",
      background: "#F8FAFC",
      borderRadius: "2rem",
      boxShadow: "0 0 50px rgba(32,64,167,0.05)",
      fontFamily: "BerlinType",
    }}>
      <h2 style={{ color: "#2040A7", marginBottom: "2rem" }}>edit your profile</h2>

      <form onSubmit={handleSubmit}>
        <input
          type="text"
          value={fullName}
          onChange={change("fullName", setFullName)}
          placeholder="full name"
          style={inputStyle}
        />
        <input
          type="email"
          value={email}
          onChange={change("email", setEmail)}
          placeholder="email address"
          style={inputStyle}
        />
        <textarea
          value={bio}
          onChange={change("bio", setBio)}
          placeholder="short bio"
          rows={4}
          style={{ ...inputStyle, resize: "vertical" }}
        />
        <button type="submit" style={buttonStyle}>save changes</button>
      </form>
    </div>
  );
}

const inputStyle = {
  width: "100%",
  padding: "0.8rem",
  marginBottom: "1rem",
  borderRadius: "1rem",
  border: "1px solid #CBD5E1",
  backgroundColor: "#F8FAFC", 
  color: "#1E293B",            
  fontFamily: "NotoSansMono",
  fontSize: "1rem",
};


const buttonStyle = {
  backgroundColor: "#2040A7",
  color: "#F8FAFC",
  fontWeight: "bold",
  padding: "0.8rem 1.6rem",
  borderRadius: "2rem",
  border: "none",
  cursor: "pointer",
  fontSize: "1.1rem",
  fontFamily: "BerlinType",
  textTransform: "lowercase"
};
