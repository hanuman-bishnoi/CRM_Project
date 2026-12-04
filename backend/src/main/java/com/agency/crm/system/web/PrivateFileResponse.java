package com.agency.crm.system.web;

import com.agency.crm.system.service.FileService;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;

public final class PrivateFileResponse {
    private PrivateFileResponse() {}

    public static ResponseEntity<InputStreamResource> download(FileService.FileContent file) {
        var metadata = file.metadata();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(metadata.getOriginalName(), StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(metadata.getSizeBytes())
                .body(new InputStreamResource(file.content()));
    }
}
