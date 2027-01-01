/*
 * Copyright 2026 Stanislav Makarov
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package online.digitilius.loom.mcp;

import java.time.Duration;
import java.util.Objects;

/**
 * Runtime ceilings. The server supplies defaults; a host may only narrow them.
 *
 * @param maxTextLength maximum {@code loom_submit} text length
 * @param maxOptions maximum choice options returned on one screen
 * @param maxHistoryLimit maximum {@code loom_get_history} {@code limit}
 * @param maxSessions maximum live MCP sessions
 * @param idleTimeout idle timeout after which a handle is forgotten
 */
public record LoomMcpLimits(
        int maxTextLength,
        int maxOptions,
        int maxHistoryLimit,
        int maxSessions,
        Duration idleTimeout
) {

    /** Default text ceiling. */
    public static final int DEFAULT_MAX_TEXT_LENGTH = 4096;
    /** Default option ceiling. */
    public static final int DEFAULT_MAX_OPTIONS = 100;
    /** Default history ceiling; the plan caps {@code history.limit} at 50. */
    public static final int DEFAULT_MAX_HISTORY_LIMIT = 50;
    /** Default live-session ceiling. */
    public static final int DEFAULT_MAX_SESSIONS = 64;
    /** Default idle timeout. */
    public static final Duration DEFAULT_IDLE_TIMEOUT = Duration.ofMinutes(30);

    public LoomMcpLimits {
        if (maxTextLength < 1) {
            throw new IllegalArgumentException("maxTextLength must be positive");
        }
        if (maxOptions < 1) {
            throw new IllegalArgumentException("maxOptions must be positive");
        }
        if (maxHistoryLimit < 1 || maxHistoryLimit > DEFAULT_MAX_HISTORY_LIMIT) {
            throw new IllegalArgumentException("maxHistoryLimit must be between 1 and 50");
        }
        if (maxSessions < 1) {
            throw new IllegalArgumentException("maxSessions must be positive");
        }
        Objects.requireNonNull(idleTimeout, "idleTimeout");
        if (idleTimeout.isZero() || idleTimeout.isNegative()) {
            throw new IllegalArgumentException("idleTimeout must be positive");
        }
    }

    /**
     * Server defaults.
     *
     * @return default limits
     */
    public static LoomMcpLimits defaults() {
        return new LoomMcpLimits(
                DEFAULT_MAX_TEXT_LENGTH,
                DEFAULT_MAX_OPTIONS,
                DEFAULT_MAX_HISTORY_LIMIT,
                DEFAULT_MAX_SESSIONS,
                DEFAULT_IDLE_TIMEOUT);
    }

    /**
     * Returns a copy that is no wider than {@code this} and no wider than {@code requested}.
     *
     * @param requested host override, or {@code null} to keep these limits
     * @return narrowed limits
     */
    public LoomMcpLimits narrow(LoomMcpLimits requested) {
        if (requested == null) {
            return this;
        }
        Duration idle = requested.idleTimeout.compareTo(idleTimeout) < 0
                ? requested.idleTimeout
                : idleTimeout;
        return new LoomMcpLimits(
                Math.min(maxTextLength, requested.maxTextLength),
                Math.min(maxOptions, requested.maxOptions),
                Math.min(maxHistoryLimit, requested.maxHistoryLimit),
                Math.min(maxSessions, requested.maxSessions),
                idle);
    }
}
