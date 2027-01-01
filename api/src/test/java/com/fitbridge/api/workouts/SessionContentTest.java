package com.fitbridge.api.workouts;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.fitbridge.api.workouts.SessionDifference.Type;
import com.fitbridge.parser.SetOutcome;
import com.fitbridge.parser.Weight;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** 저장된 기록과 메모의 비교와 합치기. */
class SessionContentTest {

    @Test
    @DisplayName("60과 60.000은 같은 중량이다")
    void ignoresTrailingZeros() {
        assertThat(set("60.000", 10)).isEqualTo(set("60", 10));
        assertThat(set("100.000", 10).weight().toPlainString()).isEqualTo("100");
    }

    @Test
    @DisplayName("거리를 저장하기 전에 보관한 내용도 읽는다")
    void readsContentWithoutDistance() {
        String old = """
                {"exercises":[{"name":"벤치","standardName":"벤치프레스","sets":[
                  {"outcome":"SUCCESS","reps":10,"durationSeconds":null,"weight":60,"unit":"KG","warmup":false}]}]}""";

        assertThat(JsonMapper.builder().build().readValue(old, SessionContent.class).exercises().getFirst().sets())
                .containsExactly(set("60", 10));
    }

    @Test
    @DisplayName("종목의 추가, 삭제, 순서와 세트의 추가, 삭제, 변경을 구분한다")
    void findsEveryDifference() {
        SessionContent saved = session(
                exercise("벤치", set("60", 10), set("60", 8)), exercise("스쿼트", set("80", 5)), exercise("풀업", set("5", 5)));
        SessionContent memo = session(
                exercise("스쿼트", set("80", 5), set("80", 4)), exercise("벤치", set("62.5", 10)), exercise("딥스", set("5", 5)));

        assertThat(saved.differencesFrom(memo)).extracting(SessionDifference::type).containsExactly(
                Type.SET_ADDED, Type.EXERCISE_MOVED, Type.SET_CHANGED, Type.SET_REMOVED,
                Type.EXERCISE_ADDED, Type.EXERCISE_MISSING);
        assertThat(saved.differencesFrom(saved)).isEmpty();
    }

    @Test
    @DisplayName("어떤 기록이든 메모로 고친 뒤에는 메모에 없는 종목만 차이로 남고, 저장된 종목을 잃지 않는다")
    void keepsOnlyMissingAfterUpdate() {
        Random random = new Random(20261230);
        for (int i = 0; i < 2000; i++) {
            SessionContent saved = randomSession(random);
            SessionContent memo = randomSession(random);
            SessionContent updated = saved.updatedBy(memo);

            assertThat(updated.differencesFrom(memo)).extracting(SessionDifference::type)
                    .allMatch(type -> type == Type.EXERCISE_MISSING);
            assertThat(updated.updatedBy(memo)).isEqualTo(updated);
            assertThat(updated.exercises()).hasSizeGreaterThanOrEqualTo(saved.exercises().size());
            assertThat(updated.exercises()).containsAll(saved.exercises().stream()
                    .filter(exercise -> memo.exercises().stream().noneMatch(exercise::isSameExercise)).toList());
            assertThat(updated.exercises().subList(0, memo.exercises().size())).isEqualTo(memo.exercises());
        }
    }

    @Test
    @DisplayName("같은 종목을 두 번 적었던 기록에서 앞의 것을 메모에서 지워도 저장된 세트를 잃거나 두 번 세지 않는다")
    void matchesSameContentFirst() {
        ExerciseContent heavy = exercise("벤치", set("60", 10));
        ExerciseContent squat = exercise("스쿼트", set("80", 5));
        ExerciseContent light = exercise("벤치", set("40", 15));
        SessionContent saved = session(heavy, squat, light);
        SessionContent memo = session(squat, light);

        assertThat(saved.updatedBy(memo)).isEqualTo(session(squat, light, heavy));
        assertThat(saved.differencesFrom(memo)).extracting(SessionDifference::type).containsExactly(Type.EXERCISE_MISSING);
    }

    private static SessionContent randomSession(Random random) {
        List<ExerciseContent> exercises = new ArrayList<>();
        for (int i = random.nextInt(1, 5); i > 0; i--) {
            SetContent[] sets = new SetContent[random.nextInt(1, 4)];
            for (int j = 0; j < sets.length; j++) {
                sets[j] = set(String.valueOf(random.nextInt(1, 3) * 10), random.nextInt(1, 3));
            }
            exercises.add(exercise(List.of("가", "나", "다").get(random.nextInt(3)), sets));
        }
        return new SessionContent(exercises);
    }

    private static SessionContent session(ExerciseContent... exercises) {
        return new SessionContent(List.of(exercises));
    }

    private static ExerciseContent exercise(String name, SetContent... sets) {
        return new ExerciseContent(name, null, List.of(sets));
    }

    private static SetContent set(String weight, int reps) {
        return new SetContent(SetOutcome.SUCCESS, reps, null, null, new BigDecimal(weight), Weight.Unit.KG, false);
    }
}
