package com.anupam.ollama.structured;

/**
 * Fields extracted from invoice text.
 *
 * @param vendor        vendor name
 * @param invoiceNumber invoice number as written in the text
 * @param totalCents    total amount in minor units
 * @param currency      ISO 4217 code, three upper-case letters
 */
public record InvoiceData(String vendor, String invoiceNumber, long totalCents, String currency) {
}
