package com.fitbridge.api.workouts;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import com.fitbridge.parser.Exercise;
import com.fitbridge.parser.Weight;
import com.fitbridge.parser.WorkoutSession;
import com.fitbridge.parser.WorkoutSet;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 저장한 운동 기록. 하루 중 한 번의 운동이다. */
@Entity
@Table(name = "workout_sessions")
public class SavedSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(updatable = false)
    private long userId;

    @Column(updatable = false)
    private LocalDate workoutDate;

    @Column(name = "sequence_no", updatable = false)
    @JdbcTypeCode(SqlTypes.SMALLINT)
    private int sequence;

    @Version
    private int version;

    private Instant updatedAt;

    @OneToMany(mappedBy = "session", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    private List<SavedExercise> exercises = new ArrayList<>();

    protected SavedSession() {
    }

    SavedSession(long userId, LocalDate workoutDate, int sequence, SessionContent content) {
        this.userId = userId;
        this.workoutDate = workoutDate;
        this.sequence = sequence;
        fill(content);
    }

    /** 종목과 세트를 채운다. 하위 테이블만 바뀌면 버전이 오르지 않으므로 수정 시각을 함께 바꾼다. */
    final void fill(SessionContent content) {
        for (ExerciseContent exercise : content.exercises()) {
            exercises.add(new SavedExercise(this, exercises.size() + 1, exercise));
        }
        updatedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    void clear() {
        exercises.clear();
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
                .map(exercise -> new Exercise(null, exercise.name(), exercise.standardName(),
                        exercise.sets().stream().map(SavedSession::toWorkoutSet).toList()))
                .toList());
    }

    private static WorkoutSet toWorkoutSet(SetContent set) {
        Weight weight = set.weight() == null ? null : new Weight(set.weight(), set.unit());
        return new WorkoutSet(0, set.outcome(), set.reps(), set.durationSeconds(), weight, set.warmup(), null);
    }

    public SessionContent content() {
        return new SessionContent(exercises.stream().map(SavedExercise::content).toList());
    }
}
