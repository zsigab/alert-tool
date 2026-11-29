package com.zsigab.alerttool.service;

/** The object does not exist, or it belongs to another user. The REST layer answers 404. */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
