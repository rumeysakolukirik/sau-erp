package com.sau.erp.common.workflow;

import java.time.Instant;

/** Sürecin bir adımı. {@code completedAt} boşsa belge şu an bu adımda bekliyor; {@code role} kimi beklediğini söyler. */
public record ProcessStepDto(String nodeId, String name, String role, Instant enteredAt, Instant completedAt,
                             String completedByName, String result) {
}
