package com.miniGaj.com.iam.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.miniGaj.com.iam.entity.OAuthAccount;
import com.miniGaj.com.iam.enums.AuthProvider;

public interface OAuthAccountRepository extends JpaRepository<OAuthAccount, Long> {

	Optional<OAuthAccount> findByProviderAndProviderUserId(AuthProvider provider, String providerUserId);
}
