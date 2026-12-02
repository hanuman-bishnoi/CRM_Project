package com.agency.crm.workplace.service;

import com.agency.crm.common.notification.NotificationService;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.common.tenant.TenantService;
import com.agency.crm.communication.entity.Notification;
import com.agency.crm.hr.entity.Employee;
import com.agency.crm.hr.repository.EmployeeRepository;
import com.agency.crm.system.service.SettingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.MonthDay;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CelebrationService {
    private static final String AUTO_ANNOUNCEMENT = "celebration.auto_announcement";

    private final EmployeeRepository employees;
    private final TenantService tenants;
    private final DataScopeResolver scopes;
    private final NotificationService notifications;
    private final SettingsService settings;
    private final AnnouncementService announcements;

    public boolean autoAnnouncement() {
        return settings.getBoolean(AUTO_ANNOUNCEMENT, true);
    }

    @Transactional
    public boolean setAutoAnnouncement(boolean enabled) {
        settings.update(AUTO_ANNOUNCEMENT, Boolean.toString(enabled));
        return enabled;
    }

    public List<Celebration> today() {
        return forDate(tenantToday()).stream().filter(event -> visible(event.userId())).toList();
    }

    public List<MonthlyCelebration> monthly(Integer month) {
        LocalDate currentDate = tenantToday();
        YearMonth period = YearMonth.of(currentDate.getYear(), month == null ? currentDate.getMonthValue() : month);
        long tenant = TenantContext.require();
        List<MonthlyCelebration> results = new ArrayList<>();
        employees.findBirthdaysInMonth(tenant, period.getMonthValue()).forEach(employee ->
                addMonthly(results, employee, employee.getDateOfBirth(), period, Notification.Type.BIRTHDAY));
        employees.findWorkAnniversariesInMonth(tenant, period.getMonthValue(), currentDate.withDayOfYear(1))
                .forEach(employee -> addMonthly(results, employee, employee.getJoinedOn(), period,
                        Notification.Type.WORK_ANNIVERSARY));
        results.sort(Comparator.comparing(MonthlyCelebration::day).thenComparing(MonthlyCelebration::name));
        return results;
    }

    private void addMonthly(List<MonthlyCelebration> results, Employee employee, LocalDate source,
                            YearMonth period, Notification.Type type) {
        if (period.isValidDay(source.getDayOfMonth()) && visible(employee.getUserId())) {
            results.add(new MonthlyCelebration(employee.getId(), employee.getUserId(), nameOf(employee),
                    type, MonthDay.from(source)));
        }
    }

    private LocalDate tenantToday() {
        return LocalDate.now(tenantZone());
    }

    private ZoneId tenantZone() {
        return ZoneId.of(tenants.getById(TenantContext.require()).getTimezone());
    }

    private boolean visible(Long userId) {
        return userId == null ? scopes.visibleUserIds().isEmpty() : scopes.canAccessOwner(userId);
    }

    @Transactional
    public int notifyToday(LocalDate date) {
        int sent = 0;
        boolean post = autoAnnouncement();
        var expiry = date.plusDays(1).atStartOfDay(tenantZone()).toOffsetDateTime();
        for (Celebration event : forDate(date)) {
            boolean birthday = event.type() == Notification.Type.BIRTHDAY;
            if (post && announcements.publishCelebration(event.employeeId(), event.type(), date, expiry,
                    (birthday ? "Happy birthday, " : "Happy work anniversary, ") + event.name() + "!")) {
                sent++;
            }
            if (event.userId() == null) {
                continue;
            }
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
        return new Celebration(employee.getId(), employee.getUserId(), nameOf(employee), type, date);
    }

    private String nameOf(Employee employee) {
        return employee.getFirstName() + (employee.getLastName() == null ? "" : " " + employee.getLastName());
    }

    public record Celebration(Long employeeId, Long userId, String name, Notification.Type type, LocalDate date) {}
    public record MonthlyCelebration(Long employeeId, Long userId, String name, Notification.Type type, MonthDay day) {}
}
