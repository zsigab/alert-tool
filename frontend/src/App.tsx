import { useEffect, useState } from "react";
import { api } from "./api";
import { SessionExpiredContext, useRoute } from "./hooks";
import type { Account } from "./types";
import { AuthPage } from "./pages/AuthPage";
import { ChannelsPage } from "./pages/ChannelsPage";
import { SubscriptionsPage } from "./pages/SubscriptionsPage";
import { AdminPage } from "./pages/AdminPage";

export function App() {
  const route = useRoute();
  const [account, setAccount] = useState<Account | null | undefined>(undefined);

  const refresh = () =>
    // A 401 answer means that nobody is logged in. This call also sets the CSRF cookie.
    api.me().then(setAccount).catch(() => setAccount(null));

  useEffect(() => { refresh(); }, []);

  if (account === undefined) return <main>Loading...</main>;
  if (account === null) return <AuthPage onLogin={refresh} />;

  const isAdmin = account.role === "ADMIN";
  const link = (path: string, text: string) => (
    <a href={`#${path}`} className={route === path ? "active" : ""}>{text}</a>
  );
  const logout = async () => {
    await api.logout().catch(() => undefined);
    window.location.hash = "/";
    setAccount(null);
    // The logout removes the CSRF cookie. A GET call to /api/me (401) sets a new cookie.
    await refresh();
  };

  let page;
  if (route === "/channels") page = <ChannelsPage />;
  else if (route === "/admin" && isAdmin) page = <AdminPage />;
  else page = <SubscriptionsPage />;

  return (
    <SessionExpiredContext.Provider value={refresh}>
      <header>
        <strong>alert-tool</strong>
        {link("/", "My subscriptions")}
        {link("/channels", "My channels")}
        {isAdmin && link("/admin", "Admin")}
        <span className="spacer" />
        <span>{account.email}</span>
        <button onClick={logout}>Log out</button>
      </header>
      <main>{page}</main>
    </SessionExpiredContext.Provider>
  );
}
