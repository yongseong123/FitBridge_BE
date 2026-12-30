package com.fitbridge.api.workouts;

import java.math.BigDecimal;

import com.fitbridge.parser.SetOutcome;
import com.fitbridge.parser.Weight;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "workout_sets")
class SavedSet {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exercise_entry_id")
    private SavedExercise exercise;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    private int position;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private SetOutcome outcome;

    private Integer reps;

    private Integer durationSeconds;

    @Column(precision = 7, scale = 3)
    private BigDecimal weightValue;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private Weight.Unit weightUnit;

    private boolean warmup;

    protected SavedSet() {
    }

    SavedSet(SavedExercise exercise, int position, SetContent content) {
        this.exercise = exercise;
        this.position = position;
        this.outcome = content.outcome();
        this.reps = content.reps();
        this.durationSeconds = content.durationSeconds();
        this.weightValue = content.weight();
        this.weightUnit = content.unit();
        this.warmup = content.warmup();
    }

    SetContent content() {
        return new SetContent(outcome, reps, durationSeconds, weightValue, weightUnit, warmup);
    }
}
