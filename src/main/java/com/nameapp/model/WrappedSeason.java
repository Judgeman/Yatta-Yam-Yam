package com.nameapp.model;

import jakarta.persistence.*;

import java.time.LocalDate;

/**
 * When the year-end review of one year deviates from the usual 15 December to
 * 31 January (table `wrapped_season`, one row per year, set on /wrapped/setup).
 * From startDate on, the review of that year is offered, from endDate on the hint on
 * every page goes away again. Years without a row follow the default, see
 * WrappedSeasons.
 */
@Entity
@Table(name = "wrapped_season")
public class WrappedSeason {

    // "year" is a keyword in H2
    @Id
    @Column(name = "review_year")
    private Integer reviewYear;

    @Column(nullable = false)
    private LocalDate startDate;

    @Column(nullable = false)
    private LocalDate endDate;

    public WrappedSeason() {
    }

    public WrappedSeason(int reviewYear, LocalDate startDate, LocalDate endDate) {
        this.reviewYear = reviewYear;
        this.startDate = startDate;
        this.endDate = endDate;
    }

    public Integer getReviewYear() {
        return reviewYear;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public void setStartDate(LocalDate startDate) {
        this.startDate = startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public void setEndDate(LocalDate endDate) {
        this.endDate = endDate;
    }
}
