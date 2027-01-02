package com.fitbridge.api.workouts;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.fitbridge.api.common.ApiException;
import com.fitbridge.parser.Exercise;
import com.fitbridge.parser.WorkoutMemoParser;
import com.fitbridge.parser.WorkoutSession;
import org.springframework.http.HttpStatus;

/** 운동 기록 하나의 종목과 세트. 저장, 비교, 고치기 전 내용의 보관에 같은 형태를 쓴다. */
public record SessionContent(List<ExerciseContent> exercises) {

    public SessionContent {
        exercises = List.copyOf(exercises);
    }

    public static SessionContent of(WorkoutSession session) {
        return new SessionContent(session.exercises().stream().map(ExerciseContent::of).toList());
    }

    /** 이 저장된 기록과 메모의 차이. 종목, 순서, 세트가 모두 같으면 비어 있다. */
    public List<SessionDifference> differencesFrom(SessionContent memo) {
        return SessionDifference.between(this, memo);
    }

    public boolean sharesExercise(SessionContent memo) {
        return Arrays.stream(match(memo)).anyMatch(index -> index >= 0);
    }

    /** 메모에 있는 종목은 메모의 내용과 순서로 바꾸고, 메모에 없는 종목은 지우지 않고 뒤에 남긴다. */
    public SessionContent updatedBy(SessionContent memo) {
        List<ExerciseContent> merged = new ArrayList<>(memo.exercises);
        unmatched(match(memo)).forEach(index -> merged.add(exercises.get(index)));
        return new SessionContent(merged);
    }

    /**
     * 메모의 종목마다 짝이 되는 저장된 종목의 위치를 찾는다. 없으면 -1이다.
     *
     * <p>같은 종목을 하루에 두 번 적기도 하므로 세트까지 같은 것을 먼저 짝짓고, 남은 것을 앞에서부터 짝짓는다.
     */
    int[] match(SessionContent memo) {
        boolean[] used = new boolean[exercises.size()];
        int[] result = new int[memo.exercises.size()];
        Arrays.fill(result, -1);
        for (boolean sameSets : List.of(true, false)) {
            for (int i = 0; i < result.length; i++) {
                ExerciseContent target = memo.exercises.get(i);
                for (int j = 0; j < used.length && result[i] < 0; j++) {
                    ExerciseContent candidate = exercises.get(j);
                    if (!used[j] && (!sameSets || candidate.sets().equals(target.sets()))
                            && candidate.isSameExercise(target)) {
                        used[j] = true;
                        result[i] = j;
                    }
                }
            }
        }
        return result;
    }

    /** 메모에 없는 종목을 남기거나 세트를 더하므로 고칠 때마다 기록이 커질 수 있다. */
    public SessionContent requireWithinLimit() {
        if (exercises.stream().mapToInt(exercise -> exercise.sets().size()).sum() > WorkoutMemoParser.MAX_SETS) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "TOO_MANY_SETS",
                    "한 기록의 세트가 " + WorkoutMemoParser.MAX_SETS + "개를 넘습니다.");
        }
        return this;
    }

    /** 미리보기와 같은 규칙으로 합계를 내도록 {@code parser}의 형태로 바꾼다. 합계에 쓰지 않는 줄 번호와 근거는 비워 둔다. */
    public WorkoutSession toWorkoutSession(LocalDate date, int sequence) {
        return new WorkoutSession(null, date, sequence, exercises.stream()
                .map(exercise -> new Exercise(null, exercise.name(), exercise.standardName(), null,
                        exercise.sets().stream().map(SetContent::toWorkoutSet).toList()))
                .toList());
    }

    List<Integer> unmatched(int[] matches) {
        List<Integer> result = new ArrayList<>();
        for (int i = 0; i < exercises.size(); i++) {
            int index = i;
            if (Arrays.stream(matches).noneMatch(match -> match == index)) {
                result.add(i);
            }
        }
        return result;
    }
}
