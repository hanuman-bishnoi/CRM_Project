package com.agency.crm.auth.repository;

import com.agency.crm.auth.entity.UserDevice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserDeviceRepository extends JpaRepository<UserDevice, Long> {

    Optional<UserDevice> findByUserIdAndDeviceHash(Long userId, String deviceHash);

    List<UserDevice> findByUserIdOrderByLastSeenAtDesc(Long userId);
}
