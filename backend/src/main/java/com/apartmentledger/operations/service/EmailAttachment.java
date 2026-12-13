package com.apartmentledger.operations.service;

/** A file sent with an email, such as a PDF receipt. */
public record EmailAttachment(String filename, String contentType, byte[] data) {
}
