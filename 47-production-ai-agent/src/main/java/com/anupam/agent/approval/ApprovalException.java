package com.anupam.agent.approval;

/** Raised when a pending action cannot be resolved. */
public class ApprovalException extends RuntimeException {

    /** Why resolution failed. */
    public enum Reason {
        /** No such action for this user. */
        NOT_FOUND,
        /** The action was already resolved or has expired. */
        CONFLICT
    }

    private final Reason reason;

    /** Creates the exception. */
    public ApprovalException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    /** The failure reason. */
    public Reason reason() {
        return reason;
    }
}
