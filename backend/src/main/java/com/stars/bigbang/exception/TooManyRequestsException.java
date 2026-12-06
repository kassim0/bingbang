package com.stars.bigbang.exception;

public class TooManyRequestsException extends RuntimeException{

    private long retryAfyerSeconds;

    public TooManyRequestsException(long retryAfyerSeconds) {
        super("Too many requests for " + retryAfyerSeconds + " seconds");
        this.retryAfyerSeconds = retryAfyerSeconds;
    }

    public long getRetryAfyerSeconds() {
        return this.retryAfyerSeconds;
    }
}
