import { FormEvent, useState } from "react";
import { api } from "../api";

/** Login and registration. Registration logs the user in at once. */
export function AuthPage({ onLogin }: { onLogin: () => void }) {
  const [mode, setMode] = useState<"login" | "register">("login");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | undefined>();

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    try {
      // The CSRF cookie can be missing, for example after a logout. A GET call sets it again.
      if (!document.cookie.includes("XSRF-TOKEN=")) await api.me().catch(() => undefined);
      if (mode === "register") await api.register(email, password);
      await api.login(email, password);
      onLogin();
    } catch (e) {
      const status = (e as { status?: number }).status;
      setError(status === 401 ? "The email or the password is not correct." : (e as Error).message);
    }
  };

  return (
    <main className="narrow">
      <section>
        <h2>{mode === "login" ? "Log in" : "Register"}</h2>
        <form onSubmit={submit}>
          <label><span>Email</span>
            <input type="email" value={email} required onChange={(e) => setEmail(e.target.value)} />
          </label>
          <label><span>Password{mode === "register" ? " (at least 8 characters)" : ""}</span>
            <input type="password" value={password} required minLength={mode === "register" ? 8 : undefined}
                   onChange={(e) => setPassword(e.target.value)} />
          </label>
          {error && <p className="error">{error}</p>}
          <button type="submit">{mode === "login" ? "Log in" : "Register"}</button>
        </form>
        <p>
          <button type="button" onClick={() => { setMode(mode === "login" ? "register" : "login"); setError(undefined); }}>
            {mode === "login" ? "Make a new account" : "I have an account"}
          </button>
        </p>
      </section>
    </main>
  );
}
