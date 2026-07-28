package com.pip.studio.module;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 5 线程池和异步边界回归测试。
 */
class Phase5AsyncBoundaryTest {

    private static final Path MAIN_ROOT = Path.of("src/main/java/com/pip/studio");
    private static final Pattern LOCAL_THREAD_CREATION = Pattern.compile(String.join("|",
            "\\bExecutors\\.new[A-Za-z0-9_]*\\s*\\(",
            "\\bnew\\s+Thread\\s*\\(",
            "\\bnew\\s+Timer\\s*\\(",
            "\\bForkJoinPool\\."
    ));
    private static final Pattern ASYNC_ANNOTATION = Pattern.compile("@Async\\s*(?:\\(([^)]*)\\))?");
    private static final Pattern COMPLETABLE_FUTURE_ASYNC = Pattern.compile("CompletableFuture\\.(?:supplyAsync|runAsync)\\s*\\(");

    @Test
    void businessCodeDoesNotCreateLocalThreadPoolsOrThreads() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path sourceFile : businessSources()) {
            String source = Files.readString(sourceFile);
            if (LOCAL_THREAD_CREATION.matcher(source).find()) {
                violations.add(normalize(sourceFile));
            }
        }

        assertThat(violations).isEmpty();
    }

    @Test
    void asyncAnnotationsUseConfiguredExecutor() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path sourceFile : businessSources()) {
            String source = Files.readString(sourceFile);
            Matcher matcher = ASYNC_ANNOTATION.matcher(source);
            while (matcher.find()) {
                String executor = matcher.group(1);
                if (executor == null || !executor.contains("mgrAsyncExecutor")) {
                    violations.add(normalize(sourceFile) + " uses " + matcher.group());
                }
            }
        }

        assertThat(violations).isEmpty();
    }

    @Test
    void completableFutureAsyncUsesConfiguredExecutor() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path sourceFile : businessSources()) {
            String source = Files.readString(sourceFile);
            Matcher matcher = COMPLETABLE_FUTURE_ASYNC.matcher(source);
            while (matcher.find()) {
                int end = Math.min(source.length(), matcher.start() + 300);
                String snippet = source.substring(matcher.start(), end);
                if (!snippet.contains("mgrAsyncExecutor")) {
                    violations.add(normalize(sourceFile) + " uses CompletableFuture async without configured executor");
                }
            }
        }

        assertThat(violations).isEmpty();
    }

    private List<Path> businessSources() throws IOException {
        try (Stream<Path> stream = Files.walk(MAIN_ROOT)) {
            return stream
                    .filter(path -> Files.isRegularFile(path) && path.toString().endsWith(".java"))
                    .filter(path -> !normalize(path).contains("/config/threadpool/"))
                    .filter(path -> !normalize(path).contains("/test/"))
                    .toList();
        }
    }

    private String normalize(Path path) {
        return path.toString().replace('\\', '/');
    }
}
