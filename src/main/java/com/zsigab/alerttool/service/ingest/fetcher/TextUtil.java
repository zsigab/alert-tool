package com.zsigab.alerttool.service.ingest.fetcher;

import com.rometools.rome.feed.synd.SyndFeed;
import com.rometools.rome.io.FeedException;
import com.rometools.rome.io.SyndFeedInput;
import com.rometools.rome.io.XmlReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;

/** Small text helpers for the parsers. */
final class TextUtil {

    private static final int MAX_SUMMARY = 1000;

    private TextUtil() {
    }

    /** Reads a feed from text. */
    static SyndFeed readFeed(String body, String label) {
        try {
            return new SyndFeedInput().build(new StringReader(stripBom(body)));
        } catch (FeedException e) {
            throw new IllegalArgumentException(label + " is not valid: " + e.getMessage(), e);
        }
    }

    /**
     * Reads a feed from the raw bytes of the answer. The XmlReader uses the HTTP charset and the
     * XML declaration. It falls back to the text body if the answer has no raw bytes.
     */
    static SyndFeed readFeed(FeedResponse response, String label) {
        if (response.rawBody() == null) {
            return readFeed(response.body(), label);
        }
        try (XmlReader reader = new XmlReader(new ByteArrayInputStream(response.rawBody()),
            response.contentType(), true)) {
            return new SyndFeedInput().build(reader);
        } catch (FeedException | IOException e) {
            throw new IllegalArgumentException(label + " is not valid: " + e.getMessage(), e);
        }
    }

    /** Removes a leading byte order mark. */
    static String stripBom(String body) {
        return body != null && body.startsWith("﻿") ? body.substring(1) : body;
    }

    /** Removes HTML tags, replaces line breaks with spaces, and cuts the text to a safe length. */
    static String plainText(String text) {
        if (text == null) {
            return null;
        }
        String plain = text.replaceAll("<[^>]*>", " ").replaceAll("\\s+", " ").trim();
        if (plain.length() > MAX_SUMMARY) {
            plain = plain.substring(0, MAX_SUMMARY - 1) + "…";
        }
        return plain.isEmpty() ? null : plain;
    }

    static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
