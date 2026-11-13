package com.miniGaj.com.iam.dto;

/** What the activation page may show before the user sets a password. */
public record InvitationDetailsResponse(String email, String firstName, String lastName) {
}
