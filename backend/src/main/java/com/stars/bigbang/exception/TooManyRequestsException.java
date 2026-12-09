package com.stars.bigbang.exception;

import lombok.Getter;

@Getter
public class TooManyRequestsException extends RuntimeException {

    private final long retryAfter;

    public TooManyRequestsException(long retryAfter) {
        super("Too many requests, retry after " + retryAfter + " seconds");
        this.retryAfter = retryAfter;
    }

}
