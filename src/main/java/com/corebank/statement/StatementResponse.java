package com.corebank.statement;

import java.util.List;

public record StatementResponse(
	long accountNumber,
	List<StatementItem> items,
	Long nextCursor,
	boolean hasMore
) {
}
