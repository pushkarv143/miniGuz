package com.miniGaj.com.party.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.miniGaj.com.party.entity.CustomerProfile;

public interface CustomerProfileRepository extends JpaRepository<CustomerProfile, Long> {
}
