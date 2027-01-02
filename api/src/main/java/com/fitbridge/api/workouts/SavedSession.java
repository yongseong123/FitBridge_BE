package com.fitbridge.api.workouts;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import com.fitbridge.parser.WorkoutSession;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 저장한 운동 기록. 하루 중 한 번의 운동이다. 읽을 때만 쓰고, 쓰기는 {@link SessionWriter}가 한다. */
@Entity
@Immutable
@Table(name = "workout_sessions")
public class SavedSession {

    @Id
    private Long id;

    private long userId;

    private LocalDate workoutDate;

    @Column(name = "sequence_no")
    @JdbcTypeCode(SqlTypes.SMALLINT)
    private int sequence;

    private int version;

    @OneToMany(mappedBy = "session")
    @OrderBy("position")
    private List<SavedExercise> exercises = new ArrayList<>();

    protected SavedSession() {
    }

    public long id() {
        return id;
    }

    public LocalDate date() {
        return workoutDate;
    }

    public int sequence() {
        return sequence;
    }

    public int version() {
        return version;
    }

    public WorkoutSession toWorkoutSession() {
        return content().toWorkoutSession(workoutDate, sequence);
    }

    public SessionContent content() {
        return new SessionContent(exercises.stream().map(SavedExercise::content).toList());
    }
}
