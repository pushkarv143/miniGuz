package com.miniGaj.com.party.service;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.common.geo.IndiaLocations;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.service.AuditService;
import com.miniGaj.com.party.PartyProperties;
import com.miniGaj.com.party.dto.PartyDtos.AddressRequest;
import com.miniGaj.com.party.dto.PartyDtos.AddressResponse;
import com.miniGaj.com.party.entity.Address;
import com.miniGaj.com.party.repository.AddressRepository;

import lombok.RequiredArgsConstructor;

/** A user's addresses. Exactly one is primary whenever there is at least one. */
@Service
@RequiredArgsConstructor
public class AddressService {

	private final AddressRepository addressRepository;
	private final AuditService auditService;
	private final PartyProperties properties;
	private final IndiaLocations locations;

	@Transactional(readOnly = true)
	public List<AddressResponse> list(Long userId) {
		return addressRepository.findByUserIdOrderByPrimaryDescCreatedAtAsc(userId).stream()
				.map(AddressService::toResponse).toList();
	}

	@Transactional
	public AddressResponse add(Long userId, AddressRequest request) {
		long existing = addressRepository.countByUserId(userId);
		if (existing >= properties.maxAddressesPerUser()) {
			throw new ApiException(ErrorCode.LIMIT_REACHED, "At most " + properties.maxAddressesPerUser() + " addresses");
		}
		Address address = new Address();
		address.setUserId(userId);
		apply(address, request);
		boolean primary = existing == 0 || Boolean.TRUE.equals(request.primary());
		if (primary) {
			clearPrimary(userId);
		}
		address.setPrimary(primary);
		address = addressRepository.saveAndFlush(address);
		auditService.record(userId, AuditAction.ADDRESS_ADDED, "ADDRESS", address.getId(), null,
				Map.of("type", address.getType(), "primary", primary));
		return toResponse(address);
	}

	@Transactional
	public AddressResponse update(Long userId, Long addressId, AddressRequest request) {
		Address address = load(userId, addressId);
		apply(address, request);
		if (Boolean.TRUE.equals(request.primary()) && !address.isPrimary()) {
			clearPrimary(userId);
			address.setPrimary(true);
		}
		address = addressRepository.saveAndFlush(address);
		auditService.record(userId, AuditAction.ADDRESS_UPDATED, "ADDRESS", addressId, null,
				Map.of("type", address.getType(), "primary", address.isPrimary()));
		return toResponse(address);
	}

	@Transactional
	public void delete(Long userId, Long addressId) {
		Address address = load(userId, addressId);
		addressRepository.delete(address);
		addressRepository.flush();
		if (address.isPrimary()) {
			// Keep the invariant: the oldest remaining address takes over.
			addressRepository.findByUserIdOrderByPrimaryDescCreatedAtAsc(userId).stream()
					.min(Comparator.comparing(Address::getCreatedAt))
					.ifPresent(next -> next.setPrimary(true));
		}
		auditService.record(userId, AuditAction.ADDRESS_DELETED, "ADDRESS", addressId, null, null);
	}

	private Address load(Long userId, Long addressId) {
		// Someone else's address looks exactly like a missing one.
		return addressRepository.findByIdAndUserId(addressId, userId)
				.orElseThrow(() -> new ApiException(ErrorCode.ADDRESS_NOT_FOUND));
	}

	/** At most one primary per user (uk_addresses_primary): clear it before setting a new one. */
	private void clearPrimary(Long userId) {
		addressRepository.findByUserIdOrderByPrimaryDescCreatedAtAsc(userId).stream()
				.filter(Address::isPrimary)
				.forEach(a -> a.setPrimary(false));
		addressRepository.flush();
	}

	private void apply(Address address, AddressRequest r) {
		String country = r.country() == null ? IndiaLocations.INDIA : r.country();
		// A real state, a PIN that exists and lies in it; names spelled as India Post does.
		IndiaLocations.Location location = locations.check(country, r.state(), r.district(), r.postalCode());
		if ((r.latitude() == null) != (r.longitude() == null)) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "Latitude and longitude go together",
					List.of(Map.of("field", "latitude", "message", "give both latitude and longitude, or neither")));
		}
		address.setType(r.type());
		address.setLine1(r.line1().trim());
		address.setLine2(trim(r.line2()));
		address.setVillage(trim(r.village()));
		address.setTehsil(trim(r.tehsil()));
		address.setCity(trim(r.city()));
		address.setDistrict(location.district());
		address.setState(location.state());
		address.setCountry(country);
		address.setPostalCode(location.postalCode());
		address.setLandmark(trim(r.landmark()));
		address.setLatitude(r.latitude());
		address.setLongitude(r.longitude());
	}

	static AddressResponse toResponse(Address a) {
		return new AddressResponse(a.getId(), a.getType(), a.getLine1(), a.getLine2(), a.getVillage(), a.getTehsil(),
				a.getCity(), a.getDistrict(), a.getState(), a.getCountry(), a.getPostalCode(), a.getLandmark(),
				a.getLatitude(), a.getLongitude(), a.isPrimary(), a.getUpdatedAt());
	}

	private static String trim(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}
}
