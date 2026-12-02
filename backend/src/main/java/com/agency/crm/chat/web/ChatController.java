package com.agency.crm.chat.web;

import com.agency.crm.chat.service.ChatService;
import com.agency.crm.chat.service.ChatService.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/v1/chat")
@RequiredArgsConstructor
public class ChatController {
    private final ChatService chat;

    @GetMapping("/rooms")
    @PreAuthorize("hasAuthority('CHAT_VIEW')")
    public List<Room> rooms(@RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit) {
        return chat.rooms(limit);
    }

    @PostMapping("/rooms/direct/{userId}")
    @PreAuthorize("hasAuthority('CHAT_CREATE')")
    public Room direct(@PathVariable Long userId) {
        return chat.direct(userId);
    }

    @PostMapping("/rooms/groups")
    @PreAuthorize("hasAuthority('CHAT_CREATE')")
    @ResponseStatus(HttpStatus.CREATED)
    public Room group(@Valid @RequestBody GroupRequest request) {
        return chat.group(request);
    }

    @PostMapping("/rooms/team")
    @PreAuthorize("hasAuthority('CHAT_CREATE')")
    public Room team() {
        return chat.team();
    }

    @PostMapping("/rooms/context/{type}/{entityId}")
    @PreAuthorize("hasAuthority('CHAT_CREATE')")
    public Room context(@PathVariable ContextType type, @PathVariable Long entityId) {
        return chat.context(type, entityId);
    }

    @GetMapping("/rooms/{room}/members")
    @PreAuthorize("hasAuthority('CHAT_VIEW')")
    public List<Member> members(@PathVariable Long room) {
        return chat.members(room);
    }

    @PutMapping("/rooms/{room}/members/{user}")
    @PreAuthorize("hasAuthority('CHAT_CREATE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(@PathVariable Long room, @PathVariable Long user) {
        chat.changeMember(room, user, true);
    }

    @DeleteMapping("/rooms/{room}/members/{user}")
    @PreAuthorize("hasAuthority('CHAT_CREATE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable Long room, @PathVariable Long user) {
        chat.changeMember(room, user, false);
    }

    @GetMapping("/rooms/{room}/messages")
    @PreAuthorize("hasAuthority('CHAT_VIEW')")
    public List<Message> messages(@PathVariable Long room, @RequestParam(required = false) Long before,
            @RequestParam(required = false) @Size(max = 200) String search,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit) {
        return chat.messages(room, before, search, limit);
    }

    @PostMapping("/rooms/{room}/messages")
    @PreAuthorize("hasAuthority('CHAT_CREATE')")
    @ResponseStatus(HttpStatus.CREATED)
    public Message send(@PathVariable Long room, @Valid @RequestBody MessageRequest request) {
        return chat.send(room, request);
    }

    @PatchMapping("/rooms/{room}/messages/{id}")
    @PreAuthorize("hasAuthority('CHAT_CREATE')")
    public Message edit(@PathVariable Long room, @PathVariable Long id, @Valid @RequestBody EditRequest request) {
        return chat.edit(room, id, request.body());
    }

    @DeleteMapping("/rooms/{room}/messages/{id}")
    @PreAuthorize("hasAuthority('CHAT_CREATE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long room, @PathVariable Long id) {
        chat.delete(room, id);
    }

    @PostMapping("/rooms/{room}/messages/{id}/read")
    @PreAuthorize("hasAuthority('CHAT_VIEW')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(@PathVariable Long room, @PathVariable Long id) {
        chat.read(room, id);
    }

    @PostMapping(path = "/rooms/{room}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('CHAT_CREATE')")
    @ResponseStatus(HttpStatus.CREATED)
    public Upload upload(@PathVariable Long room, @RequestPart MultipartFile file) {
        return chat.upload(room, file);
    }

    @GetMapping("/rooms/{room}/messages/{id}/attachment")
    @PreAuthorize("hasAuthority('CHAT_VIEW')")
    public ResponseEntity<InputStreamResource> download(@PathVariable Long room, @PathVariable Long id) {
        var file = chat.download(room, id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(file.metadata().getSizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.metadata().getOriginalName(), StandardCharsets.UTF_8).build().toString())
                .body(new InputStreamResource(file.content()));
    }

    @PostMapping("/rooms/{room}/typing")
    @PreAuthorize("hasAuthority('CHAT_CREATE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void typing(@PathVariable Long room) {
        chat.typing(room);
    }

    @PostMapping("/presence")
    @PreAuthorize("hasAuthority('CHAT_VIEW')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void heartbeat() {
        chat.heartbeat();
    }

    @GetMapping("/rooms/{room}/presence")
    @PreAuthorize("hasAuthority('CHAT_VIEW')")
    public List<Long> presence(@PathVariable Long room) {
        return chat.online(room);
    }

    @GetMapping("/rooms/{room}/export")
    @PreAuthorize("hasAuthority('CHAT_EXPORT')")
    public ResponseEntity<byte[]> export(@PathVariable Long room) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=room-" + room + ".xlsx")
                .body(chat.export(room));
    }

    public record EditRequest(@NotBlank @Size(max = 10000) String body) {}
}
