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
 * Phase 2 模块持久化边界回归测试。
 */
class Phase2PersistenceBoundaryTest {

    private static final Path MODULE_ROOT = Path.of("src/main/java/com/pip/studio/module");
    private static final Pattern CROSS_MODULE_PERSISTENCE_IMPORT = Pattern.compile(
            "import\\s+com\\.pip\\.studio\\.module\\.([^.]+)\\.(mapper|entity)\\."
    );
    private static final Pattern ENTITY_REFERENCE = Pattern.compile("\\bTb[A-Z][A-Za-z0-9_<>]*\\b");

    @Test
    void businessModulesDoNotImportOtherModuleMappersOrEntities() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path sourceFile : javaSources(MODULE_ROOT)) {
            String ownerModule = ownerModule(sourceFile);
            if (ownerModule == null) {
                continue;
            }
            String source = Files.readString(sourceFile);
            Matcher matcher = CROSS_MODULE_PERSISTENCE_IMPORT.matcher(source);
            while (matcher.find()) {
                String importedModule = matcher.group(1);
                if (!ownerModule.equals(importedModule)) {
                    violations.add(sourceFile + " imports " + importedModule + "." + matcher.group(2));
                }
            }
        }

        assertThat(violations).isEmpty();
    }

    @Test
    void moduleDtosAndVosDoNotExposeEntities() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path sourceFile : javaSources(MODULE_ROOT)) {
            String normalized = sourceFile.toString().replace('\\', '/');
            if (!normalized.contains("/model/dto/") && !normalized.contains("/model/vo/")) {
                continue;
            }
            String source = Files.readString(sourceFile);
            if (source.contains(".entity.") || ENTITY_REFERENCE.matcher(source).find()) {
                violations.add(normalized);
            }
        }

        assertThat(violations).isEmpty();
    }

    private List<Path> javaSources(Path root) throws IOException {
        try (Stream<Path> stream = Files.walk(root)) {
            return stream
                    .filter(path -> Files.isRegularFile(path) && path.toString().endsWith(".java"))
                    .toList();
        }
    }

    private String ownerModule(Path sourceFile) {
        Path relative = MODULE_ROOT.relativize(sourceFile);
        return relative.getNameCount() == 0 ? null : relative.getName(0).toString();
    }
}
