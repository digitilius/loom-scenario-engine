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

package online.digitilius.loom.engine.docs;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * Ensures relative markdown links in documentation point at existing files.
 * External URLs and same-page anchors are skipped.
 */
class DocsMarkdownLinkCheckTest {

    private static final Pattern LINK = Pattern.compile("!?\\[[^\\]]*]\\(([^)]+)\\)");

    @Test
    void relativeMarkdownLinksResolveToFiles() throws IOException {
        Path repoRoot = repositoryRoot();
        List<String> roots = List.of("docs", "README.md", "examples");
        List<String> broken = new ArrayList<>();

        for (String root : roots) {
            Path base = repoRoot.resolve(root);
            if (Files.isDirectory(base)) {
                try (Stream<Path> walk = Files.walk(base)) {
                    walk.filter(path -> path.toString().endsWith(".md")).forEach(path -> collectBroken(path, broken));
                }
            } else if (Files.isRegularFile(base)) {
                collectBroken(base, broken);
            }
        }

        if (!broken.isEmpty()) {
            fail("Broken relative markdown links:\n" + String.join("\n", broken));
        }
    }

    private static void collectBroken(Path markdownFile, List<String> broken) {
        String content;
        try {
            content = Files.readString(markdownFile);
        } catch (IOException ex) {
            broken.add(markdownFile + ": cannot read file");
            return;
        }
        Matcher matcher = LINK.matcher(content);
        while (matcher.find()) {
            String target = matcher.group(1).trim();
            if (target.isEmpty() || isExternalOrAnchor(target) || !isMarkdownLinkTarget(target)) {
                continue;
            }
            String pathPart = target;
            int hash = target.indexOf('#');
            if (hash >= 0) {
                pathPart = target.substring(0, hash);
            }
            if (pathPart.isEmpty()) {
                continue;
            }
            Path resolved = markdownFile.getParent().resolve(pathPart).normalize();
            if (!Files.isRegularFile(resolved)) {
                broken.add(markdownFile + " -> " + target + " (resolved " + resolved + ")");
            }
        }
    }

    private static boolean isExternalOrAnchor(String target) {
        String lower = target.toLowerCase();
        return lower.startsWith("http://")
                || lower.startsWith("https://")
                || lower.startsWith("mailto:")
                || lower.startsWith("ftp://")
                || target.startsWith("#");
    }

    /** Cross-document links only; skip markup examples like {@code [label](url)} and asset placeholders. */
    private static boolean isMarkdownLinkTarget(String target) {
        String pathPart = target;
        int hash = target.indexOf('#');
        if (hash >= 0) {
            pathPart = target.substring(0, hash);
        }
        return pathPart.toLowerCase().endsWith(".md");
    }

    private static Path repositoryRoot() {
        Path dir = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        while (dir != null) {
            if (Files.isRegularFile(dir.resolve("settings.gradle"))) {
                return dir;
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("Could not find repository root (settings.gradle)");
    }
}