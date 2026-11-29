import { describe, expect, it } from "vitest";
import { buildRequest, EMPTY_FORM, splitList } from "./subscriptionForm";
import type { AlertType } from "./types";

const disasters: AlertType = {
  key: "NATURAL_DISASTER", displayName: "Natural disasters",
  capabilities: { location: true, severity: true, keywords: true, userUrl: false },
};
const news: AlertType = {
  key: "NEWS", displayName: "News",
  capabilities: { location: false, severity: false, keywords: true, userUrl: false },
};
const custom: AlertType = {
  key: "CUSTOM_RSS", displayName: "Custom RSS",
  capabilities: { location: false, severity: false, keywords: true, userUrl: true },
};

const base = { ...EMPTY_FORM, name: " Mine ", channelIds: [1] };

describe("splitList", () => {
  it("splits on commas and new lines and drops empty items", () => {
    expect(splitList(" a, b ,,\nc\n")).toEqual(["a", "b", "c"]);
    expect(splitList("")).toEqual([]);
  });
});

describe("buildRequest", () => {
  it("builds a radius request from lat, lon and km", () => {
    const request = buildRequest({
      ...base, alertType: disasters.key, minSeverity: "HIGH", keywords: "flood, quake",
      locationMode: "RADIUS", latitude: "47.5", longitude: "19.0", radiusKm: "100",
    }, disasters);
    expect(request).toEqual({
      name: "Mine", alertType: "NATURAL_DISASTER", keywords: ["flood", "quake"], channelIds: [1],
      minSeverity: "HIGH", locationMode: "RADIUS", latitude: 47.5, longitude: 19, radiusKm: 100,
    });
  });
  it("builds an area request with upper-case country codes", () => {
    const request = buildRequest({ ...base, locationMode: "AREA", countryCodes: "hu, at" }, disasters);
    expect(request.countryCodes).toEqual(["HU", "AT"]);
    expect(request.latitude).toBeUndefined();
  });
  it("ignores filters that the type does not support", () => {
    const request = buildRequest({
      ...base, minSeverity: "HIGH", locationMode: "RADIUS", latitude: "1", longitude: "2", radiusKm: "3",
    }, news);
    expect(request.minSeverity).toBeUndefined();
    expect(request.locationMode).toBeUndefined();
    expect(request.latitude).toBeUndefined();
  });
  it("needs the feed URL for custom RSS only", () => {
    expect(() => buildRequest(base, custom)).toThrow("feed URL");
    expect(buildRequest({ ...base, feedUrl: " https://e.org/feed " }, custom).feedUrl).toBe("https://e.org/feed");
    expect(buildRequest({ ...base, feedUrl: "https://e.org" }, news).feedUrl).toBeUndefined();
  });
  it("rejects a missing name or channel", () => {
    expect(() => buildRequest({ ...base, name: " " }, news)).toThrow("name");
    expect(() => buildRequest({ ...base, channelIds: [] }, news)).toThrow("channel");
  });
  it("rejects bad radius values", () => {
    const radius = { ...base, locationMode: "RADIUS" as const };
    expect(() => buildRequest({ ...radius, latitude: "x", longitude: "1", radiusKm: "1" }, disasters)).toThrow("latitude");
    expect(() => buildRequest({ ...radius, latitude: "91", longitude: "1", radiusKm: "1" }, disasters)).toThrow("-90");
    expect(() => buildRequest({ ...radius, latitude: "1", longitude: "181", radiusKm: "1" }, disasters)).toThrow("-180");
    expect(() => buildRequest({ ...radius, latitude: "1", longitude: "1", radiusKm: "0" }, disasters)).toThrow("radius");
    expect(() => buildRequest({ ...radius, latitude: "1", longitude: "1", radiusKm: "" }, disasters)).toThrow("radius");
  });
  it("rejects an area without codes", () => {
    expect(() => buildRequest({ ...base, locationMode: "AREA" }, disasters)).toThrow("code");
  });
});
