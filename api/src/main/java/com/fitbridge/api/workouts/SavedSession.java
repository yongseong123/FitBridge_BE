package com.fitbridge.api.workouts;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import com.fitbridge.parser.Exercise;
import com.fitbridge.parser.Weight;
import com.fitbridge.parser.WorkoutSession;
import com.fitbridge.parser.WorkoutSet;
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

    /** 미리보기와 같은 규칙으로 합계를 내도록 {@code parser}의 형태로 바꾼다. 합계에 쓰지 않는 줄 번호와 근거는 비워 둔다. */
    public WorkoutSession toWorkoutSession() {
        return new WorkoutSession(null, workoutDate, sequence, content().exercises().stream()
                .map(exercise -> new Exercise(null, exercise.name(), exercise.standardName(), null,
                        exercise.sets().stream().map(SavedSession::toWorkoutSet).toList()))
                .toList());
    }

    private static WorkoutSet toWorkoutSet(SetContent set) {
        Weight weight = set.weight() == null ? null : new Weight(set.weight(), set.unit());
        return new WorkoutSet(0, set.outcome(), set.reps(), set.durationSeconds(), set.distanceMeters(), weight, set.warmup(), null);
    }

    public SessionContent content() {
        return new SessionContent(exercises.stream().map(SavedExercise::content).toList());
    }
}
