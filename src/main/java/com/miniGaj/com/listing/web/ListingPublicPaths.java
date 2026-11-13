package com.miniGaj.com.listing.web;

import java.util.List;

import org.springframework.stereotype.Component;

import com.miniGaj.com.iam.security.PublicReadPaths;

/** Listing search and pages are open to anonymous visitors (GET only). */
@Component
public class ListingPublicPaths implements PublicReadPaths {

	@Override
	public List<String> paths() {
		return ListingController.PUBLIC_GET_PATHS;
	}
}
