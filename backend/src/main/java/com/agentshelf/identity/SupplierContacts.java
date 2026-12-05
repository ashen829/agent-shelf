package com.agentshelf.identity;

import java.util.List;

/** A supplier's name and the sign-in email of each of its users. */
public record SupplierContacts(String supplierName, List<String> emails) {}
