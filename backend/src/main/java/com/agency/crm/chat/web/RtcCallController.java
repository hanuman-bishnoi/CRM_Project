package com.agency.crm.chat.web;

import com.agency.crm.chat.service.RtcCallService;
import com.agency.crm.chat.service.RtcCallService.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/rtc")
@RequiredArgsConstructor
public class RtcCallController {
    private final RtcCallService calls;

    @GetMapping("/ice")
    @PreAuthorize("hasAnyAuthority('RTC_CALL_START', 'RTC_CALL_HISTORY')")
    public ResponseEntity<IceConfiguration> ice() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(calls.ice());
    }

    @PostMapping("/calls")
    @PreAuthorize("hasAuthority('RTC_CALL_START')")
    @ResponseStatus(HttpStatus.CREATED)
    public Call start(@Valid @RequestBody StartRequest request) {
        return calls.start(request);
    }

    @GetMapping("/calls")
    @PreAuthorize("hasAuthority('RTC_CALL_HISTORY')")
    public List<Call> history(@RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit) {
        return calls.history(limit);
    }

    @GetMapping("/calls/{id}")
    @PreAuthorize("hasAuthority('RTC_CALL_HISTORY')")
    public Call get(@PathVariable Long id) {
        return calls.get(id);
    }

    @PatchMapping("/calls/{id}/status")
    @PreAuthorize("hasAuthority('RTC_CALL_HISTORY')")
    public Call action(@PathVariable Long id, @Valid @RequestBody CallAction command) {
        return calls.act(id, command.action());
    }

    @PostMapping("/calls/{id}/signal")
    @PreAuthorize("hasAuthority('RTC_CALL_HISTORY')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void signal(@PathVariable Long id, @Valid @RequestBody SignalRequest request) {
        calls.signal(id, request);
    }

    public record CallAction(@NotNull Action action) {}
}
