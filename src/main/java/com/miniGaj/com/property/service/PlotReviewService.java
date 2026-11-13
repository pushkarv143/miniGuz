package com.miniGaj.com.property.service;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.service.AuditService;
import com.miniGaj.com.notification.NotificationService;
import com.miniGaj.com.property.PropertyEnums.CheckResult;
import com.miniGaj.com.property.PropertyEnums.DocumentStatus;
import com.miniGaj.com.property.PropertyEnums.DocumentType;
import com.miniGaj.com.property.PropertyEnums.PlotStatus;
import com.miniGaj.com.property.VerificationCheck;
import com.miniGaj.com.property.domain.Plot;
import com.miniGaj.com.property.domain.PlotCheck;
import com.miniGaj.com.property.domain.PlotCheckRepository;
import com.miniGaj.com.property.domain.PlotDocument;
import com.miniGaj.com.property.domain.PlotDocumentRepository;
import com.miniGaj.com.property.web.PlotDtos.PlotDetail;

import lombok.RequiredArgsConstructor;

/**
 * Verification of submitted plots (maker-checker: never by the owner or the agent who
 * registered the plot). A plot becomes VERIFIED only when the required documents are
 * accepted and every mandatory land check passed.
 */
@Service
@RequiredArgsConstructor
public class PlotReviewService {

	private final PlotAccess access;
	private final PlotService plotService;
	private final PlotCheckRepository checkRepository;
	private final PlotDocumentRepository documentRepository;
	private final AuditService auditService;
	private final NotificationService notifications;
	private final Clock clock;

	@Transactional
	public PlotDetail recordCheck(UUID plotId, VerificationCheck check, CheckResult result, String note) {
		Plot plot = access.loadForUpdate(plotId);
		access.requireReviewer(plot);
		if (plot.getStatus() != PlotStatus.KYC_SUBMITTED) {
			throw new ApiException(ErrorCode.CONFLICT, "Checks are recorded while the plot is KYC_SUBMITTED");
		}
		if (result == CheckResult.NOT_APPLICABLE && !check.canBeNotApplicable()) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, check + " always applies");
		}
		if (result == CheckResult.FAIL && (note == null || note.isBlank())) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "Say what failed (note)");
		}
		PlotCheck record = checkRepository.findByPlotIdAndCheck(plot.getId(), check).orElseGet(PlotCheck::new);
		record.setPlotId(plot.getId());
		record.setCheck(check);
		record.setResult(result);
		record.setNote(note == null || note.isBlank() ? null : note.trim());
		record.setCheckedBy(PlotAccess.callerId());
		record.setCheckedAt(clock.instant());
		checkRepository.save(record);
		auditService.record(PlotAccess.callerId(), AuditAction.VERIFICATION_CHECK_RECORDED, "PLOT", plot.getPlotCode(),
				null, Map.of("check", check, "result", result));
		return plotService.detail(plot);
	}

	@Transactional
	public PlotDetail approve(UUID plotId) {
		Plot plot = access.loadForUpdate(plotId);
		access.requireReviewer(plot);
		if (plot.getStatus() != PlotStatus.KYC_SUBMITTED) {
			throw new ApiException(ErrorCode.CONFLICT, "Only KYC_SUBMITTED plots can be approved");
		}
		List<String> problems = new java.util.ArrayList<>();
		List<PlotDocument> documents = documentRepository.findByPlotIdOrderByIdAsc(plot.getId());
		for (DocumentType required : DocumentType.REQUIRED_FOR_SUBMISSION) {
			boolean accepted = documents.stream().anyMatch(d -> d.getType() == required && d.getStatus() == DocumentStatus.ACCEPTED);
			if (!accepted) {
				problems.add("Document not accepted: " + required);
			}
		}
		if (documents.stream().anyMatch(d -> d.getStatus() == DocumentStatus.PENDING)) {
			problems.add("Some documents are not reviewed yet");
		}
		Map<VerificationCheck, PlotCheck> checks = new EnumMap<>(VerificationCheck.class);
		checkRepository.findByPlotId(plot.getId()).forEach(c -> checks.put(c.getCheck(), c));
		for (VerificationCheck check : VerificationCheck.mandatoryChecks()) {
			PlotCheck c = checks.get(check);
			if (c == null || c.getResult() == CheckResult.FAIL) {
				problems.add("Check not passed: " + check);
			}
		}
		checks.values().stream().filter(c -> c.getResult() == CheckResult.FAIL)
				.forEach(c -> problems.add("Check failed: " + c.getCheck()));
		if (!problems.isEmpty()) {
			throw new ApiException(ErrorCode.CONFLICT, "The plot cannot be verified yet",
					problems.stream().distinct().toList());
		}
		Instant now = clock.instant();
		plot.setStatus(PlotStatus.VERIFIED);
		plot.setVerifiedAt(now);
		plot.setVerifiedBy(PlotAccess.callerId());
		plotService.recordStatus(plot, PlotStatus.KYC_SUBMITTED, PlotStatus.VERIFIED, PlotAccess.callerId(), null);
		notifications.notifyUser(plot.getOwnerUserId(), "Plot " + plot.getPlotCode() + " is verified",
				"Good news: plot " + plot.getPlotCode() + " passed verification and can now be listed for sale.",
				"MiniGaj: plot " + plot.getPlotCode() + " is verified.", "PLOT", plot.getPlotCode());
		return plotService.detail(plot);
	}

	@Transactional
	public PlotDetail reject(UUID plotId, String reason) {
		Plot plot = access.loadForUpdate(plotId);
		access.requireReviewer(plot);
		if (plot.getStatus() != PlotStatus.KYC_SUBMITTED) {
			throw new ApiException(ErrorCode.CONFLICT, "Only KYC_SUBMITTED plots can be rejected");
		}
		plot.setStatus(PlotStatus.REJECTED);
		plot.setRejectionReason(reason.trim());
		plotService.recordStatus(plot, PlotStatus.KYC_SUBMITTED, PlotStatus.REJECTED, PlotAccess.callerId(), reason.trim());
		notifications.notifyUser(plot.getOwnerUserId(), "Plot " + plot.getPlotCode() + " needs changes",
				"Plot " + plot.getPlotCode() + " could not be verified: " + reason.trim()
						+ "\nPlease fix this and submit it again.",
				"MiniGaj: plot " + plot.getPlotCode() + " needs changes. Check the app.", "PLOT", plot.getPlotCode());
		return plotService.detail(plot);
	}
}
