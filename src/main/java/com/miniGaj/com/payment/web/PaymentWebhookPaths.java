package com.miniGaj.com.payment.web;

import java.util.List;

import org.springframework.stereotype.Component;

import com.miniGaj.com.iam.security.PublicWritePaths;

/** Payment-provider webhooks carry no user token; they are verified by signature. */
@Component
public class PaymentWebhookPaths implements PublicWritePaths {

	@Override
	public List<String> paths() {
		return PaymentController.WEBHOOK_PATHS;
	}
}
