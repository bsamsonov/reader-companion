package com.bvs.readercompanion;

import java.io.IOException;

abstract class DictException extends IOException {
    private DictException(String message, Throwable cause) {
        super(message, cause);
    }

    static final class Network extends DictException {
        final boolean retryable;
        /**
         * Android gives the app no sockets at all. Android 10 does so after an update from a version without the network
         * permission, until the phone restarts.
         */
        final boolean forbidden;

        Network(IOException cause) {
            super("Dictionary network error: " + cause.getMessage(), cause);
            forbidden = String.valueOf(cause.getMessage()).contains("EPERM");
            retryable = !forbidden;
        }

        Network(String message) {
            super(message, null);
            retryable = forbidden = false;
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
