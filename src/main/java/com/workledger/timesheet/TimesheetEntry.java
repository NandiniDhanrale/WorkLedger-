package com.workledger.timesheet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.LocalDate;

/**
 * Immutable snapshot of one work date's attendance totals inside a timesheet.
 * Approved reports read these snapshots so later attendance corrections do not
 * rewrite history.
 */
@Entity
@Table(name = "timesheet_entries")
public class TimesheetEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "timesheet_id", nullable = false)
    private Timesheet timesheet;

    @Column(name = "work_date", nullable = false)
    private LocalDate workDate;

    @Column(name = "total_worked_minutes", nullable = false)
    private int totalWorkedMinutes;

    @Column(name = "regular_minutes", nullable = false)
    private int regularMinutes;

    @Column(name = "overtime_minutes", nullable = false)
    private int overtimeMinutes;

    public Long getId() {
        return id;
    }

    public Timesheet getTimesheet() {
        return timesheet;
    }

    public void setTimesheet(Timesheet timesheet) {
        this.timesheet = timesheet;
    }

    public LocalDate getWorkDate() {
        return workDate;
    }

    public void setWorkDate(LocalDate workDate) {
        this.workDate = workDate;
    }

    public int getTotalWorkedMinutes() {
        return totalWorkedMinutes;
    }

    public void setTotalWorkedMinutes(int totalWorkedMinutes) {
        this.totalWorkedMinutes = totalWorkedMinutes;
    }

    public int getRegularMinutes() {
        return regularMinutes;
    }

    public void setRegularMinutes(int regularMinutes) {
        this.regularMinutes = regularMinutes;
    }

    public int getOvertimeMinutes() {
        return overtimeMinutes;
    }

    public void setOvertimeMinutes(int overtimeMinutes) {
        this.overtimeMinutes = overtimeMinutes;
    }
}
