package com.fitbridge.api.imports;

import java.util.List;

/** 최근 가져오기. 최신순이다. */
record ImportsResponse(List<ImportHistory.ImportItem> imports) {
}
