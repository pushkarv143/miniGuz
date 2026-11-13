package com.miniGaj.com.property.service;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.files.FileService;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.property.PropertyEnums.PlotStatus;
import com.miniGaj.com.property.api.PropertyApi;
import com.miniGaj.com.property.domain.Plot;
import com.miniGaj.com.property.domain.PlotMediaRepository;
import com.miniGaj.com.property.domain.PlotRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class PropertyApiImpl implements PropertyApi {

	private final PlotRepository plotRepository;
	private final PlotMediaRepository mediaRepository;
	private final PlotAccess access;
	private final PlotService plotService;
	private final FileService fileService;

	@Override
	@Transactional(readOnly = true)
	public PlotSnapshot requirePublishable(UUID plotId) {
		Plot plot = access.load(plotId);
		access.requireReviewer(plot);
		return snapshot(plot);
	}

	@Override
	@Transactional(readOnly = true)
	public PlotSnapshot get(Long plotId) {
		return snapshot(load(plotId));
	}

	@Override
	@Transactional(readOnly = true)
	public PlotSnapshot getByUuid(UUID plotId) {
		return snapshot(access.load(plotId));
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void markListed(Long plotId, Long by) {
		move(plotId, PlotStatus.VERIFIED, PlotStatus.LISTED, by, null);
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void markUnlisted(Long plotId, Long by, String reason) {
		move(plotId, PlotStatus.LISTED, PlotStatus.VERIFIED, by, reason);
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void markSold(Long plotId, Long by) {
		move(plotId, PlotStatus.LISTED, PlotStatus.SOLD, by, null);
	}

	@Override
	public FileService.OpenedFile openMedia(Long plotId, Long mediaId) {
		return fileService.open(mediaRepository.findByIdAndPlotId(mediaId, plotId)
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Media not found")).getFileId());
	}

	private void move(Long plotId, PlotStatus from, PlotStatus to, Long by, String reason) {
		Plot plot = load(plotId);
		if (plot.getStatus() != from) {
			throw new ApiException(ErrorCode.CONFLICT, "Plot " + plot.getPlotCode() + " is " + plot.getStatus()
					+ ", expected " + from);
		}
		plot.setStatus(to);
		plotService.recordStatus(plot, from, to, by, reason);
	}

	private Plot load(Long plotId) {
		return plotRepository.findById(plotId).orElseThrow(PlotAccess::notFound);
	}

	private PlotSnapshot snapshot(Plot p) {
		return new PlotSnapshot(p.getId(), p.getUuid(), p.getPlotCode(), p.getStatus(), p.getOwnerUserId(),
				p.getRegisteredByUserId(), p.getTeamId(), p.getBranchId(), p.getPlotType(), p.getAreaSqM(), p.getTitle(),
				p.getDescription(), p.getVillage(), p.getDistrict(), p.getState(), p.getLatitude(), p.getLongitude(),
				p.getMarketValue(),
				mediaRepository.findByPlotIdOrderByCoverDescSortOrderAscIdAsc(p.getId()).stream()
						.map(m -> new MediaRef(m.getId(), m.getKind().name(), m.isCover())).toList());
	}
}
