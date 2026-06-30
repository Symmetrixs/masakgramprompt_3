package edu.utem.ftmk.masakgramprompt.pipeline.exception;

/**
 * TranscriberException
 *
 * Thrown by any stage of the transcription pipeline when
 * a recoverable or non-recoverable error occurs.
 *
 * Package : edu.utem.ftmk.masakgramprompt.pipeline.exception
 * Based on Week 4 TranscriberException — package renamed only.
 */
public class TranscriberException extends Exception {

    private static final long serialVersionUID = 1L;

    public TranscriberException(String message) {
        super(message);
    }

    public TranscriberException(String message, Throwable cause) {
        super(message, cause);
    }
}