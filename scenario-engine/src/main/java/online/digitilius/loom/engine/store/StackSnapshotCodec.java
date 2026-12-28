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

package online.digitilius.loom.engine.store;

import online.digitilius.loom.engine.context.ContextCodec;
import online.digitilius.loom.engine.engine.ScenarioRuntimeException;
import online.digitilius.loom.engine.model.ScenarioInstance;
import online.digitilius.loom.engine.model.StackSnapshot;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Typed JSON for one {@link StackSnapshot}: {@code formatVersion} 2 with
 * {@link ContextCodec} maps for {@code step}, {@code scenario}, and {@code session}.
 *
 * <p>Hosts with a custom {@code ScenarioStore} should persist {@link #write(StackSnapshot)}
 * and restore with {@link #read(String)}. This bean uses the same {@link ContextCodec}
 * instance {@code ScenarioBootstrap} configures with the json allowlist.</p>
 */
@Component
public class StackSnapshotCodec {

    private final ContextCodec codec;
    private final ObjectMapper objectMapper = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .build();

    public StackSnapshotCodec(ContextCodec codec) {
        this.codec = codec == null ? new ContextCodec() : codec;
    }

    public String write(StackSnapshot snapshot) {
        try {
            return objectMapper.writeValueAsString(toDto(snapshot));
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to encode stack snapshot", ex);
        }
    }

    public StackSnapshot read(String json) {
        if (json == null) {
            throw new IllegalStateException("Stack snapshot JSON must not be null");
        }
        String trimmed = json.trim();
        if (trimmed.isEmpty() || "null".equals(trimmed)) {
            throw new IllegalStateException("Stack snapshot JSON must not be blank or JSON null");
        }
        try {
            StackDto dto = objectMapper.readValue(trimmed, StackDto.class);
            return toSnapshot(dto);
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("Failed to decode stack snapshot", ex);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to decode stack snapshot", ex);
        }
    }

    private StackDto toDto(StackSnapshot snapshot) {
        List<FrameDto> frames = snapshot.frames().stream()
                .map(instance -> new FrameDto(
                        instance.scenarioId(),
                        instance.stepId(),
                        null,
                        codec.encodeMap(instance.stepContext()),
                        codec.encodeMap(instance.scenarioContext()),
                        instance.callStepId(),
                        instance.enterExecutedForStepId(),
                        instance.headerInherit()
                ))
                .toList();
        return new StackDto(
                ContextCodec.FORMAT_VERSION,
                codec.encodeMap(snapshot.globalContext()),
                null,
                frames);
    }

    private StackSnapshot toSnapshot(StackDto dto) {
        if (dto == null) {
            throw new IllegalStateException("Stack snapshot JSON must not be JSON null");
        }
        Integer version = dto.formatVersion();
        if (version != null && version <= 0) {
            throw new ScenarioRuntimeException(
                    "Unsupported scenario store formatVersion " + version
                            + "; this engine reads up to " + ContextCodec.FORMAT_VERSION);
        }
        if (version != null && version > ContextCodec.FORMAT_VERSION) {
            throw new ScenarioRuntimeException(
                    "Unsupported scenario store formatVersion " + version
                            + "; this engine reads up to " + ContextCodec.FORMAT_VERSION);
        }
        boolean typed = version != null && version >= ContextCodec.FORMAT_VERSION;
        List<ScenarioInstance> instances;
        if (dto.frames() == null || dto.frames().isEmpty()) {
            instances = List.of();
        } else {
            List<ScenarioInstance> built = new ArrayList<>(dto.frames().size());
            for (FrameDto frame : dto.frames()) {
                if (frame == null) {
                    throw new IllegalStateException("Stack snapshot frame must not be null");
                }
                Map<String, Object> scenario = typed
                        ? codec.decodeMap(frame.scenario())
                        : new LinkedHashMap<>(frame.context() == null ? Map.of() : frame.context());
                Map<String, Object> step = typed
                        ? codec.decodeMap(frame.step())
                        : new LinkedHashMap<>();
                ScenarioInstance instance = new ScenarioInstance(
                        frame.scenarioId(),
                        frame.stepId(),
                        scenario,
                        step,
                        frame.callStepId(),
                        frame.headerInherit()
                );
                instance.restoreEnterGuard(frame.enterExecutedForStepId());
                built.add(instance);
            }
            instances = List.copyOf(built);
        }
        Map<String, Object> session = typed
                ? codec.decodeMap(dto.session())
                : new LinkedHashMap<>(dto.globalContext() == null ? Map.of() : dto.globalContext());
        if (!typed) {
            migrateV1Pages(session, instances);
        }
        return new StackSnapshot(session, instances);
    }

    private static void migrateV1Pages(Map<String, Object> session, List<ScenarioInstance> frames) {
        if (session.isEmpty() || frames.isEmpty()) {
            return;
        }
        ScenarioInstance top = frames.get(0);
        List<String> drop = new ArrayList<>();
        for (Map.Entry<String, Object> entry : session.entrySet()) {
            String key = entry.getKey();
            if (key.endsWith(".page.current") || key.endsWith(".page.total")) {
                drop.add(key);
            } else if (key.endsWith(".page")) {
                top.putStep(key, entry.getValue());
                drop.add(key);
            }
        }
        drop.forEach(session::remove);
    }

    record StackDto(
            Integer formatVersion,
            Map<String, Object> session,
            Map<String, Object> globalContext,
            List<FrameDto> frames
    ) {
    }

    /**
     * State written for one frame. {@code headerInherit} is absent in files written before 0.1.2
     * and then reads back as {@code false}, which matches how those sessions behaved.
     * Format 1 used {@code context}; format 2 uses typed {@code step} and {@code scenario}.
     */
    record FrameDto(
            String scenarioId,
            String stepId,
            Map<String, Object> context,
            Map<String, Object> step,
            Map<String, Object> scenario,
            String callStepId,
            String enterExecutedForStepId,
            boolean headerInherit
    ) {
    }
}
