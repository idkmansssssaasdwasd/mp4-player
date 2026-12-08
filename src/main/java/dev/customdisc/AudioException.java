package dev.customdisc;

/** An error whose message is safe and useful to show to players. */
final class AudioException extends Exception {
    AudioException(String message) { super(message); }

    AudioException(String message, Throwable cause) { super(message, cause); }
}
