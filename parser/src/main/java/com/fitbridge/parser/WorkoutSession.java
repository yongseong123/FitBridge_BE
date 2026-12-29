package com.fitbridge.parser;

import java.time.LocalDate;
import java.util.List;

/** 하루 중 한 번의 운동. */
public record WorkoutSession(LocalDate date, List<Exercise> exercises) {

    public WorkoutSession {
        exercises = List.copyOf(exercises);
    }
}
