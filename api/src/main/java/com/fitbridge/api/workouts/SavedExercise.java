package com.fitbridge.api.workouts;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "exercise_entries")
class SavedExercise {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id")
    private SavedSession session;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    private int position;

    private String originalName;

    private String standardName;

    @OneToMany(mappedBy = "exercise", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    private List<SavedSet> sets = new ArrayList<>();

    protected SavedExercise() {
    }

    SavedExercise(SavedSession session, int position, ExerciseContent content) {
        this.session = session;
        this.position = position;
        this.originalName = content.name();
        this.standardName = content.standardName();
        for (SetContent set : content.sets()) {
            sets.add(new SavedSet(this, sets.size() + 1, set));
        }
    }

    ExerciseContent content() {
        return new ExerciseContent(originalName, standardName, sets.stream().map(SavedSet::content).toList());
    }
}
