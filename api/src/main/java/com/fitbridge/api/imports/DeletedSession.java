package com.fitbridge.api.imports;

import com.fitbridge.api.workouts.SessionContent;

/** 지운 기록을 되돌리는 데 필요한 값. 이력에 JSON으로 남긴다. 번호와 날짜는 이력의 다른 열에 있다. */
record DeletedSession(int sequence, int version, SessionContent content) {
}
