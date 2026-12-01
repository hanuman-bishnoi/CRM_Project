package com.agency.crm.common.security;

import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.AccessDeniedDataScopeException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Turns a role's {@link DataScope} into the set of user ids a caller may see,
 * and enforces per-record ownership (blueprint 7.2: IDOR protection).
 *
 * <p>Every service that lists or fetches owned records runs through here, so the
 * rule lives in one place instead of being re-implemented per module.
 */
@Component
@RequiredArgsConstructor
public class DataScopeResolver {

    private final UserRepository userRepository;

    /**
     * User ids visible to the caller, or empty when the caller sees everything
     * (ALL scope) and the query should not be filtered at all.
     */
    public Optional<List<Long>> visibleUserIds() {
        UserPrincipal principal = SecurityUtils.requireUser();
        return visibleUserIds(principal);
    }

    public Optional<List<Long>> visibleUserIds(UserPrincipal principal) {
        return switch (principal.getDataScope()) {
            case ALL -> Optional.empty();
            case BRANCH -> {
                if (principal.getBranchId() == null) {
                    yield Optional.of(List.of(principal.getId()));
                }
                List<Long> ids = new ArrayList<>(userRepository.findIdsByBranch(principal.getBranchId()));
                if (!ids.contains(principal.getId())) {
                    ids.add(principal.getId());
                }
                yield Optional.of(ids);
            }
            case TEAM -> {
                if (principal.getTeamId() == null) {
                    yield Optional.of(List.of(principal.getId()));
                }
                List<Long> ids = new ArrayList<>(userRepository.findIdsByTeam(principal.getTeamId()));
                if (!ids.contains(principal.getId())) {
                    ids.add(principal.getId());
                }
                yield Optional.of(ids);
            }
            case OWN -> Optional.of(List.of(principal.getId()));
        };
    }

    /** True when the caller may act on a record owned by {@code ownerUserId}. */
    public boolean canAccessOwner(Long ownerUserId) {
        UserPrincipal principal = SecurityUtils.requireUser();
        if (principal.getDataScope() == DataScope.ALL) {
            return true;
        }
        if (ownerUserId == null) {
            // Unassigned records are visible to anyone above OWN scope.
            return principal.getDataScope() != DataScope.OWN;
        }
        if (Objects.equals(ownerUserId, principal.getId())) {
            return true;
        }
        return visibleUserIds(principal)
                .map(ids -> ids.contains(ownerUserId))
                .orElse(true);
    }

    /** Throws 403 when the record is outside the caller's data scope. */
    public void assertCanAccessOwner(Long ownerUserId) {
        if (!canAccessOwner(ownerUserId)) {
            throw new AccessDeniedDataScopeException();
        }
    }

    /** Branch a caller is restricted to, or null when unrestricted. */
    public Long restrictedBranchId() {
        UserPrincipal principal = SecurityUtils.requireUser();
        return principal.getDataScope() == DataScope.BRANCH ? principal.getBranchId() : null;
    }
}
