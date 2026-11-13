package com.miniGaj.com.iam.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Single-use code that the frontend exchanges for tokens after a Google sign-in. */
@Entity
@Table(name = "oauth_login_codes")
public class OAuthLoginCode extends OneTimeToken {
}
