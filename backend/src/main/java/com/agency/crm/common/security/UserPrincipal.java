package com.agency.crm.common.security;

import lombok.Builder;
import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/** The authenticated caller, built from the access token on every request. */
@Getter
@Builder
public class UserPrincipal implements UserDetails {

    private final Long id;
    private final Long tenantId;
    private final String name;
    private final String email;
    private final Long roleId;
    private final String roleCode;
    private final DataScope dataScope;
    private final Long teamId;
    private final Long branchId;
    private final Set<String> permissions;
    /** Access token id, so logout can blacklist exactly this token. */
    private final String tokenId;
    private final boolean mustChangePassword;

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        if (permissions == null) {
            return List.of();
        }
        return permissions.stream()
                .map(SimpleGrantedAuthority::new)
                .map(GrantedAuthority.class::cast)
                .toList();
    }

    public boolean hasPermission(String code) {
        return permissions != null && permissions.contains(code);
    }

    public boolean isAdmin() {
        return "ADMIN".equals(roleCode);
    }

    @Override
    public String getPassword() {
        return null;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }
}
