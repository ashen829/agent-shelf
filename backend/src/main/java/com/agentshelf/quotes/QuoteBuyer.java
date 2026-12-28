package com.agentshelf.quotes;

/**
 * The buyer behind a marketplace quote, as their account said when they asked. Written by the
 * buyer, with an email address they confirmed: untrusted text, to be shown as data only.
 */
public record QuoteBuyer(String companyName, String contactName, String country, String email) {}
