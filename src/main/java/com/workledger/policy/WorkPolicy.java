package com.workledger.policy;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;

/**
 * Configurable working-hours policy. Overtime rules here are demonstration
 * rules only; WorkLedger does not perform statutory payroll calculations.
 */
@Entity
@Table(name = "work_policies")
public class WorkPolicy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String name;

    /** IANA timezone identifier, e.g. "Asia/Kolkata". */
    @Column(nullable = false, length = 64)
    private String timezone;

    @Column(name = "standard_daily_minutes", nullable = false)
    private int standardDailyMinutes;

    /** Net minutes per work date after which additional time counts as overtime. */
    @Column(name = "overtime_threshold_minutes", nullable = false)
    private int overtimeThresholdMinutes;

    @Column(name = "standard_weekly_days", nullable = false)
    private int standardWeeklyDays;

    @Column(name = "default_unpaid_break_minutes", nullable = false)
    private int defaultUnpaidBreakMinutes;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getTimezone() {
        return timezone;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
    }

    public int getStandardDailyMinutes() {
        return standardDailyMinutes;
    }

    public void setStandardDailyMinutes(int standardDailyMinutes) {
        this.standardDailyMinutes = standardDailyMinutes;
    }

    public int getOvertimeThresholdMinutes() {
        return overtimeThresholdMinutes;
    }

    public void setOvertimeThresholdMinutes(int overtimeThresholdMinutes) {
        this.overtimeThresholdMinutes = overtimeThresholdMinutes;
    }

    public int getStandardWeeklyDays() {
        return standardWeeklyDays;
    }

    public void setStandardWeeklyDays(int standardWeeklyDays) {
        this.standardWeeklyDays = standardWeeklyDays;
    }

    public int getDefaultUnpaidBreakMinutes() {
        return defaultUnpaidBreakMinutes;
    }

    public void setDefaultUnpaidBreakMinutes(int defaultUnpaidBreakMinutes) {
        this.defaultUnpaidBreakMinutes = defaultUnpaidBreakMinutes;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
