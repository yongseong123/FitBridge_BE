package com.fitbridge.api.imports;

import java.util.List;

/** 최근에 가져오거나 직접 고치고 지운 것. 최신순이다. */
record ImportsResponse(List<ImportHistory.ImportItem> imports) {
}
