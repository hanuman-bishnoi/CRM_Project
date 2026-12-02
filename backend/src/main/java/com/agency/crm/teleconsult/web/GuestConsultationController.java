package com.agency.crm.teleconsult.web;

import com.agency.crm.chat.service.RtcCallService.IceConfiguration;
import com.agency.crm.teleconsult.service.ConsultationSignalService;
import com.agency.crm.teleconsult.service.TeleconsultService;
import com.agency.crm.teleconsult.service.TeleconsultService.GuestJoin;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/public/teleconsultation")
@RequiredArgsConstructor
public class GuestConsultationController {
    private final TeleconsultService consultations;
    private final ConsultationSignalService signals;

    @PostMapping("/join")
    public ResponseEntity<GuestJoin> join(@Valid @RequestBody JoinRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(consultations.redeem(request.token()));
    }

    @PostMapping("/signals")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void signal(@RequestHeader(HttpHeaders.AUTHORIZATION) String token,
                       @Valid @RequestBody ConsultationSignalService.Input request) {
        signals.guestSend(token, request);
    }

    @PostMapping("/signals/poll")
    public ResponseEntity<List<ConsultationSignalService.Signal>> poll(@RequestHeader(HttpHeaders.AUTHORIZATION) String token) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(signals.guestPoll(token));
    }

    @GetMapping("/ice")
    public ResponseEntity<IceConfiguration> ice(@RequestHeader(HttpHeaders.AUTHORIZATION) String token) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(signals.guestIce(token));
    }

    public record JoinRequest(@NotBlank @Pattern(regexp = "[a-zA-Z0-9_-]{43}") String token) {}
}
