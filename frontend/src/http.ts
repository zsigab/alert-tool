/** Error from the API. `status` is the HTTP status. `message` comes from the body `{"error": "..."}`. */
export class ApiError extends Error {
  constructor(public status: number, message: string) {
    super(message);
  }
}

/** Reads one cookie value from a cookie string. Returns undefined if the cookie is not there. */
export function readCookie(cookies: string, name: string): string | undefined {
  for (const part of cookies.split(";")) {
    const index = part.indexOf("=");
    if (index < 0) continue;
    if (part.slice(0, index).trim() === name) {
      return decodeURIComponent(part.slice(index + 1).trim());
    }
  }
  return undefined;
}

const MUTATING = new Set(["POST", "PATCH", "PUT", "DELETE"]);

/** Makes the init object for fetch. Adds the CSRF header for each request that changes data. */
export function buildInit(
  method: string,
  cookies: string,
  body?: unknown,
  form?: Record<string, string>,
): RequestInit {
  const headers: Record<string, string> = { Accept: "application/json" };
  const token = readCookie(cookies, "XSRF-TOKEN");
  if (MUTATING.has(method) && token) {
    headers["X-XSRF-TOKEN"] = token;
  }
  const init: RequestInit = { method, headers, credentials: "same-origin" };
  if (form) {
    headers["Content-Type"] = "application/x-www-form-urlencoded";
    init.body = new URLSearchParams(form).toString();
  } else if (body !== undefined) {
    headers["Content-Type"] = "application/json";
    init.body = JSON.stringify(body);
  }
  return init;
}

/** Turns a response into data. A bad status gives an ApiError with the text of the server. */
export async function parseResponse<T>(response: Response): Promise<T> {
  if (!response.ok) {
    let message = `Request failed (${response.status}).`;
    try {
      const data = await response.json();
      if (data && typeof data.error === "string") message = data.error;
    } catch {
      // The body is empty or not JSON. Keep the default text.
    }
    throw new ApiError(response.status, message);
  }
  const text = await response.text();
  return (text ? JSON.parse(text) : undefined) as T;
}
