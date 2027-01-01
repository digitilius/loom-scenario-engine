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

package online.digitilius.loom.validate;

/**
 * Entry point for the {@code loom-validate} command-line tool (implementation arrives in a later change).
 */
public final class ValidateCli {

    private static final int USAGE_EXIT_CODE = 2;

    private ValidateCli() {
    }

    public static void main(String[] args) {
        System.exit(run(args));
    }

    static int run(String[] args) {
        System.err.println("""
                Usage: loom-validate --scenarios PATH [--scenarios PATH ...]
                                    [--fragments PATH]
                                    [--level document|set|bindings]
                                    [--format json|text]
                """);
        return USAGE_EXIT_CODE;
    }
}