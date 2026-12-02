package com.agency.crm.telecaller.service;

import com.agency.crm.common.config.CrmProperties;
import com.agency.crm.system.service.FileService;
import com.agency.crm.system.service.SettingsService;
import com.agency.crm.telecaller.repository.CallRecordingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Service
@RequiredArgsConstructor
public class RecordingArchiveService {
    private final CallRecordingRepository recordings;
    private final FileService files;
    private final SettingsService settings;
    private final CrmProperties properties;

    @Transactional
    public int archiveDue() {
        int retention = Math.max(1, settings.getInt("recording.retention_days", properties.getRetention().getRecordingDays()));
        Instant now = Instant.now();
        int archived = 0;
        for (var recording : recordings.findArchivable(now.minus(retention, ChronoUnit.DAYS))) {
            if (files.archiveRecording(recording.getFileId(), now)) {
                recording.setArchivedAt(now);
                archived++;
            }
        }
        return archived;
    }
}
