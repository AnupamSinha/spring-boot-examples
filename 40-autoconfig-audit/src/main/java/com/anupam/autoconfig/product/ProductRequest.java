package com.anupam.autoconfig.product;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/**
 * Request body for creating a product.
 *
 * @param name       product name, must not be blank
 * @param priceCents price in cents, must not be negative
 * @author Anupam
 */
public record ProductRequest(@NotBlank String name, @Min(0) long priceCents) {
}
