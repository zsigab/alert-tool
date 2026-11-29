package com.zsigab.alerttool.service;

/** The request conflicts with the current state, for example a duplicate email. The REST layer answers 409. */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
