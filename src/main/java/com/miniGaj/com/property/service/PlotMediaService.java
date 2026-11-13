package com.miniGaj.com.property.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.miniGaj.com.files.FileKind;
import com.miniGaj.com.files.FileService;
import com.miniGaj.com.files.StoredFile;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.service.AuditService;
import com.miniGaj.com.property.PropertyEnums.MediaKind;
import com.miniGaj.com.property.domain.Plot;
import com.miniGaj.com.property.domain.PlotMedia;
import com.miniGaj.com.property.domain.PlotMediaRepository;
import com.miniGaj.com.property.web.PlotDtos.MediaView;

import lombok.RequiredArgsConstructor;

/** Photos and videos of a plot (site visits, listing gallery). The first image becomes the cover. */
@Service
@RequiredArgsConstructor
public class PlotMediaService {

	static final Set<FileKind> MEDIA_KINDS = EnumSet.of(FileKind.JPEG, FileKind.PNG, FileKind.WEBP, FileKind.HEIC,
			FileKind.MP4, FileKind.MOV);
	static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;
	static final long MAX_VIDEO_BYTES = 100L * 1024 * 1024;
	static final int MAX_MEDIA = 40;

	private final PlotAccess access;
	private final PlotMediaRepository mediaRepository;
	private final FileService fileService;
	private final AuditService auditService;
	private final Clock clock;

	@Transactional
	public MediaView upload(UUID plotId, MultipartFile file, String category, String caption, Boolean cover,
			BigDecimal latitude, BigDecimal longitude) {
		Plot plot = access.loadForUpdate(plotId);
		access.require(PermissionCodes.PROPERTY_IMAGE_UPLOAD, plot);
		if (plot.getStatus().isClosed()) {
			throw new ApiException(ErrorCode.CONFLICT, "Media cannot be added to a " + plot.getStatus() + " plot");
		}
		if (mediaRepository.countByPlotId(plot.getId()) >= MAX_MEDIA) {
			throw new ApiException(ErrorCode.LIMIT_REACHED, "At most " + MAX_MEDIA + " photos / videos per plot");
		}
		if ((latitude == null) != (longitude == null)) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "Give both latitude and longitude, or neither");
		}
		Long caller = PlotAccess.callerId();
		// Videos may be large; the size check per kind happens after the type is known.
		StoredFile stored = fileService.store(file, "PLOT_MEDIA", caller, MEDIA_KINDS, MAX_VIDEO_BYTES);
		boolean image = stored.getContentType().startsWith("image/");
		if (image && stored.getSizeBytes() > MAX_IMAGE_BYTES) {
			throw new ApiException(ErrorCode.FILE_TOO_LARGE, "Images may be at most 10 MB");
		}
		boolean makeCover = image && (Boolean.TRUE.equals(cover)
				|| mediaRepository.findByPlotIdOrderByCoverDescSortOrderAscIdAsc(plot.getId()).stream().noneMatch(PlotMedia::isCover));
		if (makeCover) {
			clearCover(plot.getId());
		}
		PlotMedia media = new PlotMedia();
		media.setPlotId(plot.getId());
		media.setFileId(stored.getId());
		media.setKind(image ? MediaKind.IMAGE : MediaKind.VIDEO);
		media.setCategory(category == null || category.isBlank() ? null : category.trim().toUpperCase());
		media.setCaption(caption == null || caption.isBlank() ? null : caption.trim());
		media.setCover(makeCover);
		media.setSortOrder((int) mediaRepository.countByPlotId(plot.getId()));
		media.setLatitude(latitude);
		media.setLongitude(longitude);
		media.setUploadedBy(caller);
		media.setCreatedAt(clock.instant());
		media = mediaRepository.saveAndFlush(media);
		auditService.record(caller, AuditAction.MEDIA_UPLOADED, "PLOT", plot.getPlotCode(), null,
				Map.of("mediaId", media.getId(), "kind", media.getKind()));
		return view(media, stored);
	}

	@Transactional
	public void delete(UUID plotId, Long mediaId) {
		Plot plot = access.loadForUpdate(plotId);
		access.require(PermissionCodes.PROPERTY_IMAGE_UPLOAD, plot);
		PlotMedia media = load(plot, mediaId);
		mediaRepository.delete(media);
		mediaRepository.flush();
		fileService.delete(media.getFileId());
		if (media.isCover()) {
			mediaRepository.findByPlotIdOrderByCoverDescSortOrderAscIdAsc(plot.getId()).stream()
					.filter(m -> m.getKind() == MediaKind.IMAGE).findFirst().ifPresent(m -> m.setCover(true));
		}
		auditService.record(PlotAccess.callerId(), AuditAction.MEDIA_DELETED, "PLOT", plot.getPlotCode(), null,
				Map.of("mediaId", mediaId));
	}

	/** For the owner side and reviewers; public listing photos are served by the listing module. */
	@Transactional(readOnly = true)
	public FileService.OpenedFile download(UUID plotId, Long mediaId) {
		Plot plot = access.load(plotId);
		access.requireRead(plot);
		return fileService.open(load(plot, mediaId).getFileId());
	}

	private void clearCover(Long plotId) {
		mediaRepository.findByPlotIdOrderByCoverDescSortOrderAscIdAsc(plotId).stream().filter(PlotMedia::isCover)
				.forEach(m -> m.setCover(false));
		mediaRepository.flush();
	}

	private PlotMedia load(Plot plot, Long mediaId) {
		return mediaRepository.findByIdAndPlotId(mediaId, plot.getId())
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Media not found"));
	}

	private static MediaView view(PlotMedia m, StoredFile file) {
		return new MediaView(m.getId(), m.getKind(), file.getContentType(), m.getCategory(), m.getCaption(), m.isCover(),
				m.getSortOrder(), m.getLatitude(), m.getLongitude(), m.getCreatedAt());
	}
}
