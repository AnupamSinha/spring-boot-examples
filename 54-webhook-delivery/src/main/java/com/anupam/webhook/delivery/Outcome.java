package com.anupam.webhook.delivery;

/** What to do with a delivery after an attempt. */
public enum Outcome {
    DELIVERED, RETRY, DEAD_LETTER
}
