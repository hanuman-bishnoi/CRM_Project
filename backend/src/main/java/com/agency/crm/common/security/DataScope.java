package com.agency.crm.common.security;

/**
 * Row-level visibility attached to a role (blueprint 7.2).
 *
 * <ul>
 *   <li>{@code OWN}    - only records assigned to or created by the user (telecaller, sales executive)</li>
 *   <li>{@code TEAM}   - the user's team members too (team leader)</li>
 *   <li>{@code BRANCH} - everyone in the branch (manager)</li>
 *   <li>{@code ALL}    - the whole tenant (admin, HR, pharmacist)</li>
 * </ul>
 */
public enum DataScope {
    OWN,
    TEAM,
    BRANCH,
    ALL;

    public boolean isAtLeast(DataScope other) {
        return this.ordinal() >= other.ordinal();
    }

    public boolean coversEverything() {
        return this == ALL;
    }
}
