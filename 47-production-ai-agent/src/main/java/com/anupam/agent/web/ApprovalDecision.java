package com.anupam.agent.web;

import jakarta.validation.constraints.NotNull;

/**
 * Body of an approval request.
 *
 * @param approved true to run the proposed tool call, false to decline it
 */
public record ApprovalDecision(@NotNull Boolean approved) {
}
