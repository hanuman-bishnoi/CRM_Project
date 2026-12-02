package com.agency.crm.workplace.service;

import com.agency.crm.common.notification.NotificationService;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.common.tenant.TenantService;
import com.agency.crm.communication.entity.Notification;
import com.agency.crm.hr.entity.Employee;
import com.agency.crm.hr.repository.EmployeeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CelebrationService {
    private final EmployeeRepository employees;
    private final TenantService tenants;
    private final DataScopeResolver scopes;
    private final NotificationService notifications;

    public List<Celebration> today() {
        LocalDate date = LocalDate.now(ZoneId.of(tenants.getById(TenantContext.require()).getTimezone()));
        return forDate(date).stream().filter(event -> scopes.canAccessOwner(event.userId())).toList();
    }

    @Transactional
    public int notifyToday(LocalDate date) {
        int sent = 0;
        for (Celebration event : forDate(date)) {
            if (event.userId() == null) {
                continue;
            }
            boolean birthday = event.type() == Notification.Type.BIRTHDAY;
            if (notifications.notifyOncePerDay(event.userId(), event.type(),
                    birthday ? "Happy birthday" : "Happy work anniversary",
                    birthday ? "Wishing you a happy birthday." : "Thank you for your work this year.",
                    "EMPLOYEE", event.employeeId(), "/celebrations")) {
                sent++;
            }
        }
        return sent;
    }

    private List<Celebration> forDate(LocalDate date) {
        long tenant = TenantContext.require();
        int month = date.getMonthValue();
        int day = date.getDayOfMonth();
        List<Celebration> results = new ArrayList<>();
        employees.findBirthdaysOn(tenant, month, day).forEach(employee ->
                results.add(toCelebration(employee, date, Notification.Type.BIRTHDAY)));
        employees.findWorkAnniversariesOn(tenant, month, day, date).forEach(employee ->
                results.add(toCelebration(employee, date, Notification.Type.WORK_ANNIVERSARY)));
        return results;
    }

    private Celebration toCelebration(Employee employee, LocalDate date, Notification.Type type) {
        String name = employee.getFirstName() + (employee.getLastName() == null ? "" : " " + employee.getLastName());
        return new Celebration(employee.getId(), employee.getUserId(), name, type, date);
    }

    public record Celebration(Long employeeId, Long userId, String name, Notification.Type type, LocalDate date) {}
}
