import { createContext, useCallback, useContext, useEffect, useRef, useState } from "react";

/** Gives a function that the pages call when the server answers 401. The App then checks the session. */
export const SessionExpiredContext = createContext<() => void>(() => undefined);

function isUnauthorized(e: unknown): boolean {
  return (e as { status?: number } | undefined)?.status === 401;
}

/** The current hash route, for example `/channels`. Hash routes need no server rule for the UI paths. */
export function useRoute(): string {
  const read = () => window.location.hash.replace(/^#/, "") || "/";
  const [route, setRoute] = useState(read);
  useEffect(() => {
    const listener = () => setRoute(read());
    window.addEventListener("hashchange", listener);
    return () => window.removeEventListener("hashchange", listener);
  }, []);
  return route;
}

/** Loads data with a function. Gives the data, an error text, and a reload function. */
export function useLoad<T>(load: () => Promise<T>, deps: unknown[] = []) {
  const [data, setData] = useState<T | undefined>();
  const [error, setError] = useState<string | undefined>();
  const expired = useContext(SessionExpiredContext);
  const counter = useRef(0);
  const reload = useCallback(() => {
    // Drop the answer of an old request. Only the newest request may change the state.
    const id = ++counter.current;
    load()
      .then((d) => { if (id === counter.current) { setData(d); setError(undefined); } })
      .catch((e: Error) => {
        if (id !== counter.current) return;
        if (isUnauthorized(e)) expired();
        setError(e.message);
      });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, deps);
  useEffect(() => {
    reload();
    // A new request or an unmount makes the old answer old.
    return () => { counter.current++; };
  }, [reload]);
  return { data, error, reload };
}

/** Runs an action and shows its error. Use for the buttons. */
export function useAction(after: () => void) {
  const [error, setError] = useState<string | undefined>();
  const expired = useContext(SessionExpiredContext);
  const run = async (action: () => Promise<unknown>) => {
    try {
      await action();
      setError(undefined);
      after();
    } catch (e) {
      if (isUnauthorized(e)) expired();
      setError((e as Error).message);
    }
  };
  return { error, run };
}
