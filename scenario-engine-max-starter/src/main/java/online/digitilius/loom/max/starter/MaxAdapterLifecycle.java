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

package online.digitilius.loom.max.starter;

import online.digitilius.loom.max.MaxAdapter;
import org.springframework.context.SmartLifecycle;

/**
 * Starts and stops {@link MaxAdapter} polling with the Spring application context.
 */
public final class MaxAdapterLifecycle implements SmartLifecycle {

    private final MaxAdapter adapter;
    private volatile boolean running;

    public MaxAdapterLifecycle(MaxAdapter adapter) {
        this.adapter = adapter;
    }

    @Override
    public void start() {
        adapter.start();
        running = true;
    }

    @Override
    public void stop() {
        adapter.stop();
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return Integer.MAX_VALUE - 100;
    }
}
