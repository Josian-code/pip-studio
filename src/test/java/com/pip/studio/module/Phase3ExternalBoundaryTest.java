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
 * Phase 3 外部集成边界回归测试。
 */
class Phase3ExternalBoundaryTest {

    private static final Path MODULE_ROOT = Path.of("src/main/java/com/pip/studio/module");
    private static final Path EXTERNAL_ROOT = MODULE_ROOT.resolve("external");
    private static final Pattern BUSINESS_MODULE_IMPORT = Pattern.compile(
            "import\\s+com\\.pip\\.studio\\.module\\.(?!external(?:\\.|;))"
    );
    private static final Pattern SERVICE_DECLARATION = Pattern.compile(
            "\\b(?:class|interface|record|enum)\\s+\\w*Service\\b"
    );
    private static final Pattern SPRING_SERVICE = Pattern.compile(
            "org\\.springframework\\.stereotype\\.Service|@Service\\b"
    );
    private static final Pattern BUSINESS_SEMANTIC_FIELD = Pattern.compile(String.join("|",
            "\\bchannelId\\b",
            "\\bsourceKind\\b",
            "\\bhotlistEnabled\\b",
            "\\bsubscriptionEnabled\\b",
            "\\binspirationType\\b",
            "\\bplatformKey\\b",
            "\\bboardKey\\b",
            "\\bsourceItemKey\\b",
            "\\bsourceTopN\\b",
            "\\bqueryMatched\\b"
    ));
    private static final Pattern BUSINESS_MODULE_ERROR_CODE = Pattern.compile(
            "\\bCode\\.STICKER_"
    );
    private static final Pattern EXTERNAL_CLIENT_OR_SDK_REFERENCE = Pattern.compile(String.join("|",
            "import\\s+java\\.net\\.http\\.",
            "import\\s+io\\.minio\\.",
            "import\\s+io\\.agentscope\\.",
            "\\bHttpClient\\b",
            "\\bHttpRequest\\b",
            "\\bHttpResponse\\b",
            "\\bHttpURLConnection\\b",
            "\\bRestTemplate\\b",
            "\\bWebClient\\b",
            "\\bOkHttp\\b",
            "\\bMinioClient\\b",
            "\\bOpenAIClient\\b",
            "\\bChatModel\\b",
            "\\bGenerateOptions\\b",
            "\\.callApi\\("
    ));
    private static final Pattern THIRD_PARTY_PROTOCOL_LITERAL = Pattern.compile(String.join("|",
            "api\\.weixin\\.qq\\.com",
            "api\\.openai\\.com",
            "api\\.anthropic\\.com",
            "generativelanguage\\.googleapis\\.com",
            "dashscope\\.aliyuncs\\.com",
            "api\\.minimax\\.io",
            "api\\.replicate\\.com",
            "openai\\.azure\\.com",
            "openrouter\\.ai",
            "visual\\.volcengineapi\\.com",
            "ark\\.cn-beijing\\.volces\\.com",
            "/images/generations",
            "/chat/completions",
            "/image_generation",
            "CVSync2Async",
            "HMAC-SHA256"
    ));

    @Test
    void businessModulesDoNotDependOnExternalClientsOrSdks() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path sourceFile : businessJavaSources()) {
            String source = Files.readString(sourceFile);
            if (EXTERNAL_CLIENT_OR_SDK_REFERENCE.matcher(source).find()) {
                violations.add(sourceFile.toString());
            }
        }

        assertThat(violations).isEmpty();
    }

    @Test
    void businessModulesDoNotKeepThirdPartyProtocolLiterals() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path sourceFile : businessJavaSources()) {
            String source = Files.readString(sourceFile);
            if (THIRD_PARTY_PROTOCOL_LITERAL.matcher(source).find()) {
                violations.add(sourceFile.toString());
            }
        }

        assertThat(violations).isEmpty();
    }

    @Test
    void externalDoesNotDependOnBusinessModules() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path sourceFile : javaSources(EXTERNAL_ROOT)) {
            String source = Files.readString(sourceFile);
            if (BUSINESS_MODULE_IMPORT.matcher(source).find()) {
                violations.add(sourceFile.toString());
            }
        }

        assertThat(violations).isEmpty();
    }

    @Test
    void externalDoesNotDeclareBusinessServices() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path sourceFile : javaSources(EXTERNAL_ROOT)) {
            String source = Files.readString(sourceFile);
            if (SERVICE_DECLARATION.matcher(source).find() || SPRING_SERVICE.matcher(source).find()) {
                violations.add(sourceFile.toString());
            }
        }

        assertThat(violations).isEmpty();
    }

    @Test
    void externalContractsDoNotCarryHotspotBusinessSemantics() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path sourceFile : javaSources(EXTERNAL_ROOT.resolve("hotspot"))) {
            String source = Files.readString(sourceFile);
            if (BUSINESS_SEMANTIC_FIELD.matcher(source).find()) {
                violations.add(sourceFile.toString());
            }
        }

        assertThat(violations).isEmpty();
    }

    @Test
    void externalDoesNotUseStickerBusinessErrorCodes() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path sourceFile : javaSources(EXTERNAL_ROOT)) {
            String source = Files.readString(sourceFile);
            if (BUSINESS_MODULE_ERROR_CODE.matcher(source).find()) {
                violations.add(sourceFile.toString());
            }
        }

        assertThat(violations).isEmpty();
    }

    @Test
    void externalDoesNotContainServiceDirectories() throws IOException {
        List<String> violations;
        try (Stream<Path> stream = Files.walk(EXTERNAL_ROOT)) {
            violations = stream
                    .filter(Files::isDirectory)
                    .filter(path -> path.getFileName() != null && "service".equals(path.getFileName().toString()))
                    .map(Path::toString)
                    .toList();
        }

        assertThat(violations).isEmpty();
    }

    @Test
    void externalUsesChannelFoldersInsteadOfLegacyTopLevelLayers() {
        assertThat(EXTERNAL_ROOT.resolve("service")).doesNotExist();
        assertThat(EXTERNAL_ROOT.resolve("model")).doesNotExist();
        assertThat(EXTERNAL_ROOT.resolve("config")).doesNotExist();
        assertThat(EXTERNAL_ROOT.resolve("ai")).isDirectory();
        assertThat(EXTERNAL_ROOT.resolve("hotspot")).isDirectory();
        assertThat(EXTERNAL_ROOT.resolve("publish")).isDirectory();
        assertThat(EXTERNAL_ROOT.resolve("storage")).doesNotExist();
        assertThat(EXTERNAL_ROOT.resolve("webpage")).isDirectory();
    }

    private List<Path> businessJavaSources() throws IOException {
        return javaSources(MODULE_ROOT).stream()
                    .filter(path -> !path.toString().replace('\\', '/').contains("/module/external/"))
                    .toList();
    }

    private List<Path> javaSources(Path root) throws IOException {
        try (Stream<Path> stream = Files.walk(root)) {
            return stream
                    .filter(path -> Files.isRegularFile(path) && path.toString().endsWith(".java"))
                    .toList();
        }
    }
}
