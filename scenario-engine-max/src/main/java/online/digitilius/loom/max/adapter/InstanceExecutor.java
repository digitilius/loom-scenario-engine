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

package online.digitilius.loom.max.adapter;

import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;

/**
 * Serializes update handling per {@code instanceId} while allowing parallel work across instances.
 */
public final class InstanceExecutor implements AutoCloseable {

    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
    private final ConcurrentHashMap<String, InstanceQueue> queues = new ConcurrentHashMap<>();
    private volatile boolean closed;

    /**
     * Queues work for the given instance id.
     *
     * @param instanceId runtime instance id
     * @param task       work to run sequentially for that instance
     */
    public void submit(String instanceId, Runnable task) {
        Objects.requireNonNull(instanceId, "instanceId");
        Objects.requireNonNull(task, "task");
        if (closed) {
            return;
        }
        InstanceQueue queue = queues.compute(instanceId, (id, existing) -> {
            InstanceQueue target = existing == null ? new InstanceQueue(id) : existing;
            target.offer(task);
            return target;
        });
        if (closed) {
            return;
        }
        try {
            queue.ensureDraining(this);
        } catch (RejectedExecutionException ex) {
            if (!closed) {
                throw ex;
            }
        }
    }

    @Override
    public void close() {
        closed = true;
        workers.shutdownNow();
        queues.clear();
    }

    private void removeQueueIfIdle(String instanceId, InstanceQueue queue) {
        queues.compute(instanceId, (id, current) -> {
            if (current != queue) {
                return current;
            }
            return current.isEmptyAndIdle() ? null : current;
        });
    }

    private final class InstanceQueue {
        private final String instanceId;
        private final LinkedBlockingQueue<Runnable> items = new LinkedBlockingQueue<>();
        private final Object drainMonitor = new Object();
        private boolean workerRunning;

        private InstanceQueue(String instanceId) {
            this.instanceId = instanceId;
        }

        private void offer(Runnable task) {
            items.add(task);
        }

        private void ensureDraining(InstanceExecutor executor) {
            synchronized (drainMonitor) {
                if (workerRunning || closed) {
                    return;
                }
                workerRunning = true;
                executor.workers.submit(this::drainLoop);
            }
        }

        private boolean isEmptyAndIdle() {
            synchronized (drainMonitor) {
                return items.isEmpty() && !workerRunning;
            }
        }

        private void drainLoop() {
            while (true) {
                Runnable task = items.poll();
                if (task == null) {
                    synchronized (drainMonitor) {
                        task = items.poll();
                        if (task == null) {
                            workerRunning = false;
                            if (!items.isEmpty()) {
                                workerRunning = true;
                                continue;
                            }
                            removeQueueIfIdle(instanceId, this);
                            return;
                        }
                    }
                }
                if (closed) {
                    continue;
                }
                try {
                    task.run();
                } catch (Throwable ex) {
                    // Keep FIFO drain alive for later tasks on this instance.
                }
            }
        }
    }
}
