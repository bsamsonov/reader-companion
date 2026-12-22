package com.bvs.readercompanion;

import java.io.IOException;

abstract class DictException extends IOException {
    private DictException(String message, Throwable cause) {
        super(message, cause);
    }

    static final class Network extends DictException {
        final boolean retryable;

        Network(IOException cause) {
            super("Dictionary network error: " + cause.getMessage(), cause);
            retryable = true;
        }

        Network(String message) {
            super(message, null);
            retryable = false;
        }
    }

    static final class Corrupt extends DictException {
        Corrupt(String message) {
            this(message, null);
        }

        Corrupt(String message, Throwable cause) {
            super(message, cause);
        }
    }

    static final class NoSpace extends DictException {
        NoSpace() {
            super("Not enough space to install dictionary", null);
        }
    }

    static final class Cancelled extends DictException {
        Cancelled() {
            super("Dictionary download cancelled", null);
        }
    }
}
