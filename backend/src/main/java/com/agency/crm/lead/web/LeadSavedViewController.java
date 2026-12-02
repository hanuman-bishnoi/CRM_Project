package com.agency.crm.lead.web;

import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.common.web.PageResponse;
import com.agency.crm.lead.dto.LeadDtos.LeadListItem;
import com.agency.crm.lead.service.LeadService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1/leads/saved-views")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('LEAD_VIEW')")
public class LeadSavedViewController {
    private static final String SELECT = """
            select id, name, filters::text as filters from lead_saved_views
            where tenant_id = :tenant and owner_id = :user and deleted_at is null
            """;
    private final JdbcClient jdbc;
    private final ObjectMapper json;
    private final LeadService leads;

    @GetMapping
    public List<View> list() {
        return owned(SELECT + " order by name, id").query(this::view).list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public View create(@Valid @RequestBody ViewRequest request) {
        return owned("""
                insert into lead_saved_views (tenant_id, owner_id, name, filters)
                values (:tenant, :user, :name, cast(:filters as jsonb)) returning id, name, filters::text as filters
                """).param("name", request.name().strip()).param("filters", encode(request.filters()))
                .query(this::view).single();
    }

    @PutMapping("/{id}")
    public View update(@PathVariable Long id, @Valid @RequestBody ViewRequest request) {
        return owned("""
                update lead_saved_views set name = :name, filters = cast(:filters as jsonb), updated_at = now()
                where tenant_id = :tenant and owner_id = :user and id = :id and deleted_at is null
                returning id, name, filters::text as filters
                """).param("id", id).param("name", request.name().strip()).param("filters", encode(request.filters()))
                .query(this::view).optional().orElseThrow(() -> new NotFoundException("Lead saved view", id));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        int changed = owned("""
                update lead_saved_views set deleted_at = now(), updated_at = now()
                where tenant_id = :tenant and owner_id = :user and id = :id and deleted_at is null
                """).param("id", id).update();
        if (changed == 0) {
            throw new NotFoundException("Lead saved view", id);
        }
    }

    @GetMapping("/{id}/leads")
    public PageResponse<LeadListItem> run(@PathVariable Long id,
            @PageableDefault(size = 25, sort = "createdAt", direction = Sort.Direction.DESC) Pageable page) {
        Filters filters = owned(SELECT + " and id = :id").param("id", id).query(this::view)
                .optional().orElseThrow(() -> new NotFoundException("Lead saved view", id)).filters();
        return PageResponse.of(leads.search(filters.query(), filters.statusIds(), filters.sourceIds(),
                filters.assignedTo(), filters.teamId(), filters.branchId(), filters.city(), filters.tagIds(),
                filters.createdFrom(), filters.createdTo(), filters.followUpOverdue(), page));
    }

    private View view(java.sql.ResultSet row, int index) throws java.sql.SQLException {
        try {
            return new View(row.getLong("id"), row.getString("name"),
                    json.readValue(row.getString("filters"), Filters.class));
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException("Saved lead filters are invalid", ex);
        }
    }

    private String encode(Filters filters) {
        JsonNode data = filters == null ? json.createObjectNode() : json.valueToTree(filters);
        return data.toString();
    }

    private JdbcClient.StatementSpec owned(String sql) {
        return jdbc.sql(sql).param("tenant", TenantContext.require()).param("user", SecurityUtils.requireUserId());
    }

    public record ViewRequest(@NotBlank @Size(max = 150) String name, @Valid Filters filters) {}
    public record View(Long id, String name, Filters filters) {}
    public record Filters(@Size(max = 200) String query,
            @Size(max = 100) List<@Positive Long> statusIds, @Size(max = 100) List<@Positive Long> sourceIds,
            @Positive Long assignedTo, @Positive Long teamId, @Positive Long branchId,
            @Size(max = 80) String city, @Size(max = 100) List<@Positive Long> tagIds,
            Instant createdFrom, Instant createdTo, Boolean followUpOverdue) {}
}
