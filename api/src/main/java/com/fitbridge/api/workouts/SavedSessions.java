package com.fitbridge.api.workouts;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.fitbridge.api.common.DateRange;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 저장한 운동 기록을 사용자별로 읽는다. 트랜잭션은 부르는 쪽에서 시작한다. */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class SavedSessions {

    private final SavedSessionRepository repository;

    SavedSessions(SavedSessionRepository repository) {
        this.repository = repository;
    }

    /** 날짜와 회차 순서로 돌려준다. */
    public List<SavedSession> between(long userId, DateRange range) {
        return withSets(repository.findBetween(userId, range.start(), range.end()));
    }

    /** 날짜와 회차 순서로 돌려준다. */
    public List<SavedSession> onDates(long userId, Collection<LocalDate> dates) {
        return dates.isEmpty() ? List.of() : withSets(repository.findOnDates(userId, dates));
    }

    private List<SavedSession> withSets(List<SavedSession> sessions) {
        if (!sessions.isEmpty()) {
            repository.loadSets(sessions);
        }
        return sessions;
    }

    public Optional<SavedSession> find(long userId, long sessionId) {
        return repository.findByIdAndUserId(sessionId, userId).map(session -> withSets(List.of(session)).getFirst());
    }
}
