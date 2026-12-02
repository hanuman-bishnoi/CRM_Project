package com.agency.crm.teleconsult.web;

import com.agency.crm.teleconsult.service.ConsultationSignalService;
import com.agency.crm.teleconsult.service.TeleconsultService;
import com.agency.crm.teleconsult.service.TeleconsultService.*;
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

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/teleconsultations")
@RequiredArgsConstructor
public class TeleconsultController {
    private final TeleconsultService consultations;
    private final ConsultationSignalService signals;

    @GetMapping("/doctors/{doctor}/availability")
    @PreAuthorize("hasAuthority('APPOINTMENT_VIEW')")
    public List<Slot> availability(@PathVariable Long doctor, @RequestParam LocalDate date) {
        return consultations.availability(doctor, date);
    }

    @PostMapping("/doctors/{doctor}/availability")
    @PreAuthorize("hasAuthority('APPOINTMENT_EDIT')")
    @ResponseStatus(HttpStatus.CREATED)
    public Slot addAvailability(@PathVariable Long doctor, @Valid @RequestBody AvailabilityRequest request) {
        return consultations.addAvailability(doctor, request);
    }

    @DeleteMapping("/doctors/{doctor}/availability/{id}")
    @PreAuthorize("hasAuthority('APPOINTMENT_EDIT')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAvailability(@PathVariable Long doctor, @PathVariable Long id) {
        consultations.removeAvailability(doctor, id);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('APPOINTMENT_VIEW')")
    public List<Appointment> list(@RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit) {
        return consultations.list(limit);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('APPOINTMENT_VIEW')")
    public Appointment get(@PathVariable Long id) {
        return consultations.get(id);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('APPOINTMENT_CREATE')")
    @ResponseStatus(HttpStatus.CREATED)
    public Appointment book(@Valid @RequestBody BookRequest request) {
        return consultations.book(request);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyAuthority('APPOINTMENT_EDIT', 'APPOINTMENT_CREATE')")
    public Appointment update(@PathVariable Long id, @Valid @RequestBody StatusRequest request) {
        return consultations.transition(id, request.action());
    }

    @PostMapping("/{id}/join-link")
    @PreAuthorize("hasAnyAuthority('APPOINTMENT_EDIT', 'APPOINTMENT_CREATE')")
    public ResponseEntity<JoinLink> link(@PathVariable Long id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(consultations.issueLink(id));
    }

    @PatchMapping("/{id}/payment")
    @PreAuthorize("hasAuthority('PAYMENT_CREATE')")
    public Appointment payment(@PathVariable Long id, @Valid @RequestBody PaymentChange request) {
        return consultations.payment(id, request);
    }

    @GetMapping("/{id}/notes")
    @PreAuthorize("hasAuthority('CONSULTATION_VIEW')")
    public Notes notes(@PathVariable Long id) {
        return consultations.notes(id);
    }

    @PutMapping("/{id}/notes")
    @PreAuthorize("hasAuthority('CONSULTATION_EDIT')")
    public Notes notes(@PathVariable Long id, @Valid @RequestBody NoteRequest request) {
        return consultations.saveNotes(id, request);
    }

    @PostMapping("/{id}/signals")
    @PreAuthorize("hasAuthority('CONSULTATION_EDIT')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void send(@PathVariable Long id, @Valid @RequestBody ConsultationSignalService.Input request) {
        signals.doctorSend(id, request);
    }

    @PostMapping("/{id}/signals/poll")
    @PreAuthorize("hasAuthority('CONSULTATION_EDIT')")
    public ResponseEntity<List<ConsultationSignalService.Signal>> poll(@PathVariable Long id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(signals.doctorPoll(id));
    }

    public record StatusRequest(@NotNull Action action) {}
}
