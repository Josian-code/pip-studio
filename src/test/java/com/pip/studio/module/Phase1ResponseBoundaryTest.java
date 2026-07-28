package com.pip.studio.module;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 1 响应契约边界回归测试。
 */
class Phase1ResponseBoundaryTest {

    private static final Path MAIN_ROOT = Path.of("src/main/java");
    private static final Path MODULE_ROOT = Path.of("src/main/java/com/pip/studio/module");
    private static final Pattern ACTION_STATUS_VO = Pattern.compile("\\b[A-Za-z0-9_]*ActionStatusVO\\b");
    private static final Pattern LEGACY_ACTION_STATUS_CONTRACT = Pattern.compile(String.join("|",
            "BaseResult\\.ActionStatus",
            "record\\s+ActionStatus\\b",
            "ActionStatus\\.builder\\("
    ));
    private static final Pattern BUSINESS_EXCEPTION_WITH_INTERNAL_PAYLOAD = Pattern.compile(String.join("|",
            "new\\s+BusinessException\\s*\\([^;]*result\\.payload\\s*\\(",
            "new\\s+BusinessException\\s*\\([^;]*payload\\s*,\\s*resolveStatus"
    ), Pattern.DOTALL);

    @Test
    void actionStatusVoContractDoesNotReturn() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path sourceFile : javaSources(MAIN_ROOT)) {
            String source = Files.readString(sourceFile);
            if (ACTION_STATUS_VO.matcher(source).find() || LEGACY_ACTION_STATUS_CONTRACT.matcher(source).find()) {
                violations.add(normalize(sourceFile));
            }
        }

        assertThat(violations).isEmpty();
    }

    @Test
    void controllersDoNotWrapInternalFailurePayloadAsBusinessExceptionData() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path sourceFile : controllerSources()) {
            String source = Files.readString(sourceFile);
            if (BUSINESS_EXCEPTION_WITH_INTERNAL_PAYLOAD.matcher(source).find()) {
                violations.add(normalize(sourceFile));
            }
        }

        assertThat(violations).isEmpty();
    }

    private List<Path> controllerSources() throws IOException {
        try (Stream<Path> stream = Files.walk(MODULE_ROOT)) {
            return stream
                    .filter(path -> Files.isRegularFile(path) && path.toString().endsWith("Controller.java"))
                    .toList();
        }
    }

    private List<Path> javaSources(Path root) throws IOException {
        try (Stream<Path> stream = Files.walk(root)) {
            return stream
                    .filter(path -> Files.isRegularFile(path) && path.toString().endsWith(".java"))
                    .toList();
        }
    }

    private String normalize(Path path) {
        return path.toString().replace('\\', '/');
    }
}
