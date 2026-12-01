package com.agency.crm.lead.service;

import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.DuplicateException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.lead.dto.LeadDtos.LeadSourceRequest;
import com.agency.crm.lead.dto.LeadDtos.LeadSourceResponse;
import com.agency.crm.lead.dto.LeadDtos.LeadStatusRequest;
import com.agency.crm.lead.dto.LeadDtos.LeadStatusResponse;
import com.agency.crm.lead.dto.LeadDtos.SaveTagRequest;
import com.agency.crm.lead.dto.LeadDtos.TagResponse;
import com.agency.crm.lead.entity.LeadSource;
import com.agency.crm.lead.entity.LeadStatus;
import com.agency.crm.lead.entity.LeadTag;
import com.agency.crm.lead.repository.LeadRepository;
import com.agency.crm.lead.repository.LeadSourceRepository;
import com.agency.crm.lead.repository.LeadStatusRepository;
import com.agency.crm.lead.repository.LeadTagMapRepository;
import com.agency.crm.lead.repository.LeadTagRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Lead statuses, sources and tags (blueprint screens LD-16 to LD-18). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LeadSettingsService {

    private final LeadSourceRepository sourceRepository;
    private final LeadStatusRepository statusRepository;
    private final LeadTagRepository tagRepository;
    private final LeadTagMapRepository tagMapRepository;
    private final LeadRepository leadRepository;

    // ------------------------------------------------------------- sources

    public List<LeadSourceResponse> listSources(boolean activeOnly) {
        List<LeadSource> sources = activeOnly
                ? sourceRepository.findByActiveTrueAndDeletedAtIsNullOrderBySortOrderAsc()
                : sourceRepository.findByDeletedAtIsNullOrderBySortOrderAscNameAsc();
        return sources.stream()
                .map(source -> new LeadSourceResponse(source.getId(), source.getName(), source.getCode(),
                        source.getChannel().name(), source.getSortOrder(), source.isActive(), 0L))
                .toList();
    }

    @Transactional
    public LeadSourceResponse createSource(LeadSourceRequest request) {
        String code = request.code().trim().toUpperCase();
        if (sourceRepository.existsByCodeAndDeletedAtIsNull(code)) {
            throw new DuplicateException("A source with code " + code + " already exists");
        }
        LeadSource source = new LeadSource();
        source.setCode(code);
        applySource(source, request);
        return toSourceResponse(sourceRepository.save(source));
    }

    @Transactional
    public LeadSourceResponse updateSource(Long id, LeadSourceRequest request) {
        LeadSource source = sourceRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Lead source", id));
        applySource(source, request);
        return toSourceResponse(sourceRepository.save(source));
    }

    @Transactional
    public void deleteSource(Long id) {
        LeadSource source = sourceRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Lead source", id));
        source.softDelete();
        source.setActive(false);
        sourceRepository.save(source);
    }

    private void applySource(LeadSource source, LeadSourceRequest request) {
        source.setName(request.name().trim());
        source.setChannel(parseChannel(request.channel()));
        source.setSortOrder(request.sortOrder() <= 0 ? 100 : request.sortOrder());
        source.setActive(request.active());
    }

    private LeadSourceResponse toSourceResponse(LeadSource source) {
        return new LeadSourceResponse(source.getId(), source.getName(), source.getCode(),
                source.getChannel().name(), source.getSortOrder(), source.isActive(), 0L);
    }

    // ------------------------------------------------------------ statuses

    public List<LeadStatusResponse> listStatuses(boolean activeOnly) {
        List<LeadStatus> statuses = activeOnly
                ? statusRepository.findByActiveTrueAndDeletedAtIsNullOrderBySortOrderAsc()
                : statusRepository.findByDeletedAtIsNullOrderBySortOrderAsc();
        return statuses.stream().map(this::toStatusResponse).toList();
    }

    @Transactional
    public LeadStatusResponse createStatus(LeadStatusRequest request) {
        String code = request.code().trim().toUpperCase();
        if (statusRepository.existsByCodeAndDeletedAtIsNull(code)) {
            throw new DuplicateException("A status with code " + code + " already exists");
        }
        LeadStatus status = new LeadStatus();
        status.setCode(code);
        applyStatus(status, request);
        LeadStatus saved = statusRepository.save(status);
        if (request.defaultStatus()) {
            clearOtherDefaults(saved.getId());
        }
        return toStatusResponse(saved);
    }

    @Transactional
    public LeadStatusResponse updateStatus(Long id, LeadStatusRequest request) {
        LeadStatus status = statusRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Lead status", id));
        applyStatus(status, request);
        LeadStatus saved = statusRepository.save(status);
        if (request.defaultStatus()) {
            clearOtherDefaults(id);
        }
        return toStatusResponse(saved);
    }

    @Transactional
    public void deleteStatus(Long id) {
        LeadStatus status = statusRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Lead status", id));
        if (status.isDefaultStatus()) {
            throw new BusinessRuleException("DEFAULT_STATUS",
                    "Set another status as default before deleting this one");
        }
        status.softDelete();
        status.setActive(false);
        statusRepository.save(status);
    }

    /** Drag-to-reorder support on the settings screen. */
    @Transactional
    public void reorderStatuses(List<Long> orderedIds) {
        int order = 10;
        for (Long id : orderedIds) {
            LeadStatus status = statusRepository.findByIdAndDeletedAtIsNull(id)
                    .orElseThrow(() -> new NotFoundException("Lead status", id));
            status.setSortOrder(order);
            statusRepository.save(status);
            order += 10;
        }
    }

    private void applyStatus(LeadStatus status, LeadStatusRequest request) {
        status.setName(request.name().trim());
        status.setColor(request.color());
        status.setSortOrder(request.sortOrder() <= 0 ? 100 : request.sortOrder());
        status.setStageType(parseStageType(request.stageType()));
        status.setDefaultStatus(request.defaultStatus());
        status.setClosed(request.closed());
        status.setRequiresReason(request.requiresReason());
        status.setActive(request.active());
    }

    private void clearOtherDefaults(Long keepId) {
        statusRepository.findByDeletedAtIsNullOrderBySortOrderAsc().stream()
                .filter(status -> status.isDefaultStatus() && !status.getId().equals(keepId))
                .forEach(status -> {
                    status.setDefaultStatus(false);
                    statusRepository.save(status);
                });
    }

    private LeadStatusResponse toStatusResponse(LeadStatus status) {
        return new LeadStatusResponse(status.getId(), status.getName(), status.getCode(),
                status.getColor(), status.getSortOrder(), status.getStageType().name(),
                status.isDefaultStatus(), status.isClosed(), status.isRequiresReason(),
                status.isActive(), 0L);
    }

    // ---------------------------------------------------------------- tags

    public List<TagResponse> listTags() {
        return tagRepository.findByDeletedAtIsNullOrderByNameAsc().stream()
                .map(tag -> new TagResponse(tag.getId(), tag.getName(), tag.getColor()))
                .toList();
    }

    @Transactional
    public TagResponse createTag(SaveTagRequest request) {
        tagRepository.findByNameIgnoreCaseAndDeletedAtIsNull(request.name().trim())
                .ifPresent(existing -> {
                    throw new DuplicateException("A tag named " + request.name() + " already exists");
                });
        LeadTag tag = new LeadTag();
        tag.setName(request.name().trim());
        tag.setColor(request.color());
        LeadTag saved = tagRepository.save(tag);
        return new TagResponse(saved.getId(), saved.getName(), saved.getColor());
    }

    @Transactional
    public TagResponse updateTag(Long id, SaveTagRequest request) {
        LeadTag tag = tagRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Tag", id));
        tag.setName(request.name().trim());
        tag.setColor(request.color());
        LeadTag saved = tagRepository.save(tag);
        return new TagResponse(saved.getId(), saved.getName(), saved.getColor());
    }

    @Transactional
    public void deleteTag(Long id) {
        LeadTag tag = tagRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Tag", id));
        long inUse = tagMapRepository.countByTagIdAndDeletedAtIsNull(id);
        if (inUse > 0) {
            throw new BusinessRuleException("TAG_IN_USE",
                    inUse + " lead(s) use this tag. Remove it from them first.");
        }
        tag.softDelete();
        tagRepository.save(tag);
    }

    private LeadSource.Channel parseChannel(String raw) {
        try {
            return LeadSource.Channel.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessRuleException("INVALID_CHANNEL", "Unsupported lead source channel: " + raw);
        }
    }

    private LeadStatus.StageType parseStageType(String raw) {
        try {
            return LeadStatus.StageType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessRuleException("INVALID_STAGE_TYPE",
                    "Stage type must be OPEN, IN_PROGRESS, WON or LOST");
        }
    }
}
