import { describe, expect, it } from "vitest";
import { ApiError, buildInit, parseResponse, readCookie } from "./http";

describe("readCookie", () => {
  it("finds a cookie among others", () => {
    expect(readCookie("a=1; XSRF-TOKEN=abc%3D; b=2", "XSRF-TOKEN")).toBe("abc=");
  });
  it("returns undefined for a missing cookie", () => {
    expect(readCookie("a=1", "XSRF-TOKEN")).toBeUndefined();
    expect(readCookie("", "XSRF-TOKEN")).toBeUndefined();
  });
});

describe("buildInit", () => {
  it("adds the CSRF header to POST, PATCH and DELETE", () => {
    for (const method of ["POST", "PATCH", "DELETE"]) {
      const init = buildInit(method, "XSRF-TOKEN=t1");
      expect((init.headers as Record<string, string>)["X-XSRF-TOKEN"]).toBe("t1");
    }
  });
  it("does not add the CSRF header to GET", () => {
    const init = buildInit("GET", "XSRF-TOKEN=t1");
    expect((init.headers as Record<string, string>)["X-XSRF-TOKEN"]).toBeUndefined();
  });
  it("sends JSON bodies", () => {
    const init = buildInit("POST", "", { a: 1 });
    expect(init.body).toBe('{"a":1}');
    expect((init.headers as Record<string, string>)["Content-Type"]).toBe("application/json");
  });
  it("sends the login as a form", () => {
    const init = buildInit("POST", "XSRF-TOKEN=t", undefined, { email: "a@b.c", password: "p w" });
    expect(init.body).toBe("email=a%40b.c&password=p+w");
    expect((init.headers as Record<string, string>)["Content-Type"]).toBe("application/x-www-form-urlencoded");
  });
});

async function failure(response: Response): Promise<ApiError> {
  try {
    await parseResponse<void>(response);
  } catch (e) {
    return e as ApiError;
  }
  throw new Error("The call did not fail.");
}

describe("parseResponse", () => {
  it("reads JSON", async () => {
    const data = await parseResponse<{ x: number }>(new Response('{"x":1}', { status: 200 }));
    expect(data.x).toBe(1);
  });
  it("accepts an empty body", async () => {
    expect(await parseResponse<void>(new Response(null, { status: 204 }))).toBeUndefined();
  });
  it("uses the error text of the server", async () => {
    const error = await failure(new Response('{"error":"Used."}', { status: 409 }));
    expect(error).toBeInstanceOf(ApiError);
    expect(error.status).toBe(409);
    expect(error.message).toBe("Used.");
  });
  it("uses a default text if the body is not JSON", async () => {
    const error = await failure(new Response("", { status: 401 }));
    expect(error.status).toBe(401);
    expect(error.message).toContain("401");
  });
});
