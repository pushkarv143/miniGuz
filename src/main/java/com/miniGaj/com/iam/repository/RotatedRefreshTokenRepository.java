package com.miniGaj.com.iam.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.miniGaj.com.iam.entity.RotatedRefreshToken;

public interface RotatedRefreshTokenRepository extends JpaRepository<RotatedRefreshToken, String> {
}
