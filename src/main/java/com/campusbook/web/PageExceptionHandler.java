package com.campusbook.web;

import java.io.IOException;

import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;

import com.campusbook.error.InvalidRequestException;
import com.campusbook.error.NotFoundException;

import jakarta.servlet.http.HttpServletResponse;

/**
 * Errors that a page has not explained itself: sendError leads to ErrorPageController, so every
 * error page has the same look. A refused right is already handled by Spring Security (403).
 */
@ControllerAdvice(basePackageClasses = PageExceptionHandler.class)
public class PageExceptionHandler {

    @ExceptionHandler(NotFoundException.class)
    public void handleNotFound(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_NOT_FOUND);
    }

    @ExceptionHandler(InvalidRequestException.class)
    public void handleInvalidRequest(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_BAD_REQUEST);
    }
}
