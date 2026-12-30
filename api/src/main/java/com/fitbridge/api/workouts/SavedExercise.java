package com.fitbridge.api.workouts;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Immutable
@Table(name = "exercise_entries")
class SavedExercise {

    @Id
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id")
    private SavedSession session;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    private int position;

    private String originalName;

    private String standardName;

    @OneToMany(mappedBy = "exercise")
    @OrderBy("position")
    private List<SavedSet> sets = new ArrayList<>();

    protected SavedExercise() {
    }

    ExerciseContent content() {
        return new ExerciseContent(originalName, standardName, sets.stream().map(SavedSet::content).toList());
    }
}
