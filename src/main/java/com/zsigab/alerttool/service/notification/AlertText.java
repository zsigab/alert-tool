package com.zsigab.alerttool.service.notification;

import com.zsigab.alerttool.model.Alert;

/** Makes the texts of a message from an alert. */
final class AlertText {

    private AlertText() {
    }

    /** One line. Line breaks become spaces, so the text is safe for a mail header. */
    static String oneLine(String text) {
        return text == null ? "" : text.replaceAll("[\\r\\n]+", " ").trim();
    }

    static String subject(Alert alert) {
        return "[Alert] " + oneLine(alert.getTitle());
    }

    /** The plain text lines of the alert. Lines for missing values are left out. */
    static String body(Alert alert) {
        StringBuilder text = new StringBuilder(alert.getTitle());
        if (alert.getSeverity() != null) {
            text.append("\nSeverity: ").append(alert.getSeverity());
        }
        if (alert.getSummary() != null && !alert.getSummary().isBlank()) {
            text.append("\n\n").append(alert.getSummary().trim());
        }
        if (alert.getLink() != null && !alert.getLink().isBlank()) {
            text.append("\n\n").append(alert.getLink().trim());
        }
        return text.toString();
    }
}
