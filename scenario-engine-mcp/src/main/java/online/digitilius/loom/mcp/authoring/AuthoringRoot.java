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

package online.digitilius.loom.mcp.authoring;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Filesystem sandbox for authoring tools. Every path is resolved under {@code --root}.
 * {@code ..} segments and symlink escapes are rejected with {@code PATH_DENIED}.
 */
final class AuthoringRoot {

    private final Path root;
    private final Path rootReal;

    AuthoringRoot(Path root) throws IOException {
        Objects.requireNonNull(root, "root");
        Path absolute = root.toAbsolutePath().normalize();
        if (!Files.isDirectory(absolute)) {
            throw new IOException("--root is not a directory: " + absolute);
        }
        this.root = absolute;
        this.rootReal = absolute.toRealPath();
    }

    Path root() {
        return root;
    }

    /**
     * Resolves {@code userPath} under the root. Missing files stay inside the sandbox so
     * validation can report {@code YAML_SYNTAX}; existing paths are checked after
     * {@link Path#toRealPath()}.
     *
     * @param userPath relative or absolute path from a tool argument
     * @return normalized path that stays under the root
     */
    Path resolve(String userPath) {
        if (userPath == null || userPath.isBlank()) {
            throw AuthoringException.pathDenied("PATH_DENIED: path is blank");
        }
        Path raw = Path.of(userPath);
        Path candidate = (raw.isAbsolute() ? raw : root.resolve(raw)).normalize();
        if (!isInside(candidate, root) && !isInside(candidate, rootReal)) {
            throw AuthoringException.pathDenied("PATH_DENIED: path is outside --root: " + userPath);
        }
        rejectEscapingAncestors(candidate, userPath);
        if (Files.exists(candidate, LinkOption.NOFOLLOW_LINKS) || Files.exists(candidate)) {
            try {
                Path real = candidate.toRealPath();
                if (!isInside(real, rootReal)) {
                    throw AuthoringException.pathDenied(
                            "PATH_DENIED: path escapes --root through a symlink: " + userPath);
                }
                return real;
            } catch (IOException ex) {
                throw AuthoringException.pathDenied(
                        "PATH_DENIED: cannot resolve path " + userPath + ": " + ex.getMessage());
            }
        }
        return candidate;
    }

    private void rejectEscapingAncestors(Path candidate, String userPath) {
        Path current = candidate;
        while (current != null) {
            if (Files.exists(current, LinkOption.NOFOLLOW_LINKS)) {
                try {
                    Path real = current.toRealPath();
                    if (!isInside(real, rootReal) && !real.equals(rootReal)) {
                        throw AuthoringException.pathDenied(
                                "PATH_DENIED: path escapes --root through a symlink: " + userPath);
                    }
                } catch (IOException ex) {
                    throw AuthoringException.pathDenied(
                            "PATH_DENIED: cannot resolve path " + userPath + ": " + ex.getMessage());
                }
            }
            if (current.equals(root) || current.equals(rootReal)) {
                return;
            }
            current = current.getParent();
        }
    }

    private static boolean isInside(Path path, Path root) {
        return path.startsWith(root);
    }
}
