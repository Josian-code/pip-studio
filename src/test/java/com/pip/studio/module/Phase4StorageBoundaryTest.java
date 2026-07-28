package com.pip.studio.module;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 4 文件和对象存储边界回归测试。
 */
class Phase4StorageBoundaryTest {

    private static final Path SOURCE_ROOT = Path.of("src/main/java/com/pip/studio");
    private static final Path MODULE_ROOT = Path.of("src/main/java/com/pip/studio/module");
    private static final Path MINIO_ROOT = SOURCE_ROOT.resolve("config/minio");
    private static final Set<String> STORAGE_BOUNDARY_FILES = Set.of(
            "module/material/service/MediaStorageService.java",
            "module/material/service/ObjectStorageService.java",
            "module/material/service/FileService.java",
            "module/material/service/MediaReferenceService.java",
            "module/material/service/TemplateAssetResourceService.java",
            "module/external/publish/wechat/client/WeChatOfficialAccountClient.java"
    );
    private static final Pattern LOCAL_STORAGE_PATH_LITERAL = Pattern.compile(String.join("|",
            "src/main/resources/static",
            "template_assets",
            "templates/themes",
            "\\./data",
            "data/(assets|images|covers|stickers)"
    ));
    private static final Pattern LOCAL_FILE_IO = Pattern.compile(String.join("|",
            "\\bFiles\\.(write|writeString|createDirectories|createFile|createTempFile|copy|deleteIfExists|walk|list|getLastModifiedTime|readString|readAllBytes)\\b",
            "\\bPath\\.of\\b",
            "\\bPaths\\.get\\b",
            "\\bnew\\s+File\\b",
            "\\bFileOutputStream\\b"
    ));

    @Test
    void localStoragePathLiteralsStayInsideStorageBoundary() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path sourceFile : javaSources(MODULE_ROOT)) {
            String normalized = normalize(sourceFile);
            if (isStorageBoundary(normalized)) {
                continue;
            }
            String source = Files.readString(sourceFile);
            if (LOCAL_STORAGE_PATH_LITERAL.matcher(source).find()) {
                violations.add(normalized);
            }
        }

        assertThat(violations).isEmpty();
    }

    @Test
    void directLocalFileIoStaysInsideStorageBoundary() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path sourceFile : javaSources(MODULE_ROOT)) {
            String normalized = normalize(sourceFile);
            if (isStorageBoundary(normalized) || normalized.contains("/module/external/")) {
                continue;
            }
            String source = Files.readString(sourceFile);
            if (LOCAL_FILE_IO.matcher(source).find() && writesBusinessStoragePayload(source)) {
                violations.add(normalized);
            }
        }

        assertThat(violations).isEmpty();
    }

    @Test
    void jobArtifactStorageKeyRejectsLocalPathAndUrlSemantics() throws IOException {
        Path jobService = MODULE_ROOT.resolve("execution/service/JobService.java");
        String source = Files.readString(jobService);

        assertThat(source).contains("ALLOWED_ARTIFACT_STORAGE_KINDS");
        assertThat(source).contains("storageKey.startsWith(\"/\")");
        assertThat(source).contains("storageKey.matches(\"^[A-Za-z]:.*\")");
        assertThat(source).contains("storageKey.contains(\"..\")");
        assertThat(source).contains("storageKey.contains(\"\\\\\")");
        assertThat(source).contains("storageKey.contains(\"//\")");
        assertThat(source).contains("Code.JOB_ARTIFACT_INVALID");
    }

    @Test
    void minioSdkAndConfigurationStayInsideConfigMinio() throws IOException {
        List<String> violations = new ArrayList<>();
        Pattern providerDetail = Pattern.compile(String.join("|",
                "import\\s+io\\.minio\\.",
                "\\bMinioConfig\\b",
                "\\bPearMinioClient\\b"
        ));
        for (Path sourceFile : javaSources(SOURCE_ROOT)) {
            String normalized = normalize(sourceFile);
            if (normalized.contains("/config/minio/")) {
                continue;
            }
            if (providerDetail.matcher(Files.readString(sourceFile)).find()) {
                violations.add(normalized);
            }
        }

        assertThat(violations).isEmpty();
        assertThat(MINIO_ROOT.resolve("MinioConfig.java")).isRegularFile();
        assertThat(MINIO_ROOT.resolve("PearMinioClient.java")).isRegularFile();
        assertThat(MINIO_ROOT.resolve("MinioPearVO.java")).isRegularFile();
        assertThat(MINIO_ROOT.resolve("MinioUtils.java")).isRegularFile();
        assertThat(MODULE_ROOT.resolve("external/storage")).doesNotExist();
    }

    private List<Path> javaSources(Path root) throws IOException {
        try (Stream<Path> stream = Files.walk(root)) {
            return stream
                    .filter(path -> Files.isRegularFile(path) && path.toString().endsWith(".java"))
                    .toList();
        }
    }

    private boolean writesBusinessStoragePayload(String source) {
        return source.contains("src/main/resources")
                || source.contains("template_assets")
                || source.contains("templates/themes")
                || source.contains("./data")
                || source.contains("data/assets")
                || source.contains("data/images")
                || source.contains("data/covers")
                || source.contains("data/stickers");
    }

    private boolean isStorageBoundary(String normalizedPath) {
        return STORAGE_BOUNDARY_FILES.stream().anyMatch(normalizedPath::endsWith);
    }

    private String normalize(Path path) {
        return path.toString().replace('\\', '/');
    }
}
