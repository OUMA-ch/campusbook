package com.campusbook.error;

/**
 * The request data breaks a business rule (HTTP 400).
 */
public class InvalidRequestException extends RuntimeException {

    public InvalidRequestException(String message) {
        super(message);
    }
}
