package com.fitbridge.api.workouts;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** {@code id}만으로 찾는 메서드가 생기지 않도록 {@code JpaRepository}를 상속하지 않는다. */
interface SavedSessionRepository extends Repository<SavedSession, Long> {

    Optional<SavedSession> findByIdAndUserId(long id, long userId);

    @Query("""
            select s from SavedSession s left join fetch s.exercises
            where s.userId = :userId and s.workoutDate between :start and :end
            order by s.workoutDate, s.sequence""")
    List<SavedSession> findBetween(long userId, LocalDate start, LocalDate end);

    /**
     * 통계는 기록을 고치지 않고 합계만 내므로 엔티티를 만들지 않고 필요한 열만 한 번에 읽는다.
     * 여섯 달이면 세트가 수천 개라, 엔티티로 읽으면 서버 CPU의 많은 부분을 여기에 쓴다.
     */
    @Query("""
            select new com.fitbridge.api.workouts.SavedSetRow(s.id, s.workoutDate, s.sequence,
                e.id, e.originalName, e.standardName, t.outcome, t.reps, t.durationSeconds, t.distanceMeters,
                t.weightValue, t.weightUnit, t.warmup)
            from SavedSession s left join s.exercises e left join e.sets t
            where s.userId = :userId and s.workoutDate between :start and :end
            order by s.workoutDate, s.sequence, e.position, t.position""")
    List<SavedSetRow> findRowsBetween(long userId, LocalDate start, LocalDate end);

    @Query("""
            select s from SavedSession s left join fetch s.exercises
            where s.userId = :userId and s.workoutDate in :dates
            order by s.workoutDate, s.sequence""")
    List<SavedSession> findOnDates(long userId, Collection<LocalDate> dates);

    /** 앞에서 읽은 종목의 세트를 한 번에 채운다. 종목마다 쿼리를 보내지 않게 한다. */
    @Query("select e from SavedExercise e left join fetch e.sets where e.session in :sessions")
    List<SavedExercise> loadSets(Collection<SavedSession> sessions);
}
