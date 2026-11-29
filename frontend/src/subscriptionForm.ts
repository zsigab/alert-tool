import type { AlertType, LocationMode, Severity, SubscriptionRequest } from "./types";

/** The raw values of the subscription form. All fields are text, as in the input elements. */
export interface FormValues {
  name: string;
  alertType: string;
  feedUrl: string;
  keywords: string;
  minSeverity: "" | Severity;
  locationMode: LocationMode;
  countryCodes: string;
  regionCodes: string;
  latitude: string;
  longitude: string;
  radiusKm: string;
  channelIds: number[];
}

export const EMPTY_FORM: FormValues = {
  name: "", alertType: "", feedUrl: "", keywords: "", minSeverity: "", locationMode: "NONE",
  countryCodes: "", regionCodes: "", latitude: "", longitude: "", radiusKm: "", channelIds: [],
};

/** Splits a comma or line separated text into trimmed, non-empty items. */
export function splitList(text: string): string[] {
  return text.split(/[,\n]/).map((s) => s.trim()).filter((s) => s.length > 0);
}

function number(text: string, label: string): number {
  const value = Number(text);
  if (text.trim() === "" || !Number.isFinite(value)) {
    throw new Error(`${label} must be a number.`);
  }
  return value;
}

/**
 * Makes the API request from the form values. Only the filters that the alert type supports go
 * into the request. Throws an Error with a text for the user if a value is not valid.
 */
export function buildRequest(values: FormValues, type: AlertType): SubscriptionRequest {
  const caps = type.capabilities;
  if (values.name.trim() === "") throw new Error("The name is needed.");
  if (values.channelIds.length === 0) throw new Error("Select at least one channel.");
  const request: SubscriptionRequest = {
    name: values.name.trim(),
    alertType: type.key,
    keywords: caps.keywords ? splitList(values.keywords) : [],
    channelIds: values.channelIds,
  };
  if (caps.userUrl) {
    if (values.feedUrl.trim() === "") throw new Error("The feed URL is needed.");
    request.feedUrl = values.feedUrl.trim();
  }
  if (caps.severity && values.minSeverity !== "") {
    request.minSeverity = values.minSeverity;
  }
  if (caps.location && values.locationMode !== "NONE") {
    request.locationMode = values.locationMode;
    if (values.locationMode === "AREA") {
      request.countryCodes = splitList(values.countryCodes).map((c) => c.toUpperCase());
      request.regionCodes = splitList(values.regionCodes);
      if (request.countryCodes.length === 0 && request.regionCodes.length === 0) {
        throw new Error("Give at least one country or region code.");
      }
    } else {
      request.latitude = number(values.latitude, "The latitude");
      request.longitude = number(values.longitude, "The longitude");
      request.radiusKm = number(values.radiusKm, "The radius");
      if (request.latitude < -90 || request.latitude > 90) throw new Error("The latitude must be -90 to 90.");
      if (request.longitude < -180 || request.longitude > 180) throw new Error("The longitude must be -180 to 180.");
      if (request.radiusKm <= 0) throw new Error("The radius must be more than 0.");
    }
  }
  return request;
}
