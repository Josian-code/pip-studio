package com.pip.studio.module.material.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.util.TextValues;
import com.pip.studio.module.material.model.dto.ThemeConfigSnapshot;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.net.URLDecoder;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 模板资产资源服务，负责模板预览所需的本地资源定位和读取。
 */
@Service
public class TemplateAssetResourceService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final PathMatchingResourcePatternResolver RESOURCE_RESOLVER = new PathMatchingResourcePatternResolver();

    /**
     * 系统主题资源根路径。
     */
    public static final String THEME_ROOT = "templates/themes";
    /**
     * 模板资产资源根路径。
     */
    public static final String TEMPLATE_ASSET_ROOT = "template_assets";
    /**
     * HTML 模板资源根路径。
     */
    public static final String HTML_TEMPLATE_ROOT = TEMPLATE_ASSET_ROOT + "/html_templates";
    /**
     * 模板资产注册清单路径。
     */
    public static final String REGISTRY_MANIFEST = TEMPLATE_ASSET_ROOT + "/design_asset_registry/registry_manifest.json";
    /**
     * 样式包索引路径。
     */
    public static final String STYLE_PACK_INDEX = TEMPLATE_ASSET_ROOT + "/design_asset_registry/style_packs.json";
    /**
     * 组件索引路径。
     */
    public static final String COMPONENTS_INDEX = TEMPLATE_ASSET_ROOT + "/design_asset_registry/components.json";
    /**
     * 素材索引路径。
     */
    public static final String ASSETS_INDEX = TEMPLATE_ASSET_ROOT + "/design_asset_registry/assets.json";
    /**
     * 模板提取报告索引路径。
     */
    public static final String REPORTS_INDEX = TEMPLATE_ASSET_ROOT + "/design_asset_registry/template_extraction_reports.json";

    /**
     * 读取主题 YAML。
     *
     * @param themeName 主题名称
     * @return 主题对象；不存在时返回空对象
     */
    public ThemeConfigSnapshot themeConfig(String themeName) {
        String safeThemeName = fileStem(text(themeName));
        JsonNode config = loadThemeConfig(safeThemeName);
        if (config.isEmpty()) {
            return ThemeConfigSnapshot.builder().present(false).name("").description("").baseCss("").colors(Map.of()).build();
        }
        return ThemeConfigSnapshot.builder()
                .present(!config.isEmpty())
                .name(text(config.path("name").asText(safeThemeName)))
                .description(text(config.path("description").asText("")))
                .baseCss(text(config.path("base_css").asText("")))
                .colors(themeColors(config.path("colors")))
                .build();
    }

    /**
     * 读取 HTML 模板源码。
     *
     * @param relativePath 模板相对路径
     * @return 模板源码；不存在时返回空文本
     */
    public String htmlTemplate(String relativePath) {
        Path file = templateFile(relativePath);
        if (file != null && Files.isRegularFile(file)) {
            return readPath(file);
        }
        return classpathText(HTML_TEMPLATE_ROOT + "/" + text(relativePath));
    }

    /**
     * 读取 Markdown 模板源码。
     *
     * @param relativePath 模板相对路径
     * @return Markdown 源码；不存在时返回空文本
     */
    public String markdownTemplate(String relativePath) {
        return htmlTemplate(relativePath);
    }

    /**
     * 读取单个文章模板资源快照。
     *
     * @param relativePath    模板相对路径
     * @param allowedSuffixes 允许的文件后缀
     * @return 模板资源快照；不存在或非法时返回 null
     */
    public TemplateResourceFile articleTemplateResource(String relativePath, Set<String> allowedSuffixes) {
        Path root = classpathDirectory(HTML_TEMPLATE_ROOT);
        Path file = templateFile(relativePath);
        if (root != null && file != null && Files.isRegularFile(file) && allowedSuffix(file, allowedSuffixes)) {
            return resourceSnapshot(root, file);
        }
        Resource resource = classpathResource(HTML_TEMPLATE_ROOT + "/" + text(relativePath));
        if (!resource.exists() || !allowedSuffix(resourceName(resource), allowedSuffixes)) {
            return null;
        }
        return resourceSnapshot(resource, HTML_TEMPLATE_ROOT);
    }

    /**
     * 枚举第一层分类下的文章模板资源。
     *
     * @param allowedSuffixes   允许的文件后缀
     * @param ignoredCategories 忽略的分类目录名
     * @return 模板资源快照列表
     */
    public List<TemplateResourceFile> listArticleTemplateResources(Set<String> allowedSuffixes, Set<String> ignoredCategories) {
        Path root = classpathDirectory(HTML_TEMPLATE_ROOT);
        Set<String> ignored = ignoredCategories == null ? Set.of() : new HashSet<>(ignoredCategories);
        List<TemplateResourceFile> result = new ArrayList<>();
        if (root != null && Files.isDirectory(root)) {
            try (Stream<Path> stream = Files.list(root)) {
                List<Path> categoryDirs = stream
                        .filter(Files::isDirectory)
                        .filter(path -> !path.getFileName().toString().startsWith("."))
                        .filter(path -> !ignored.contains(path.getFileName().toString()))
                        .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                        .toList();
                for (Path categoryDir : categoryDirs) {
                    result.addAll(listCategoryTemplates(root, categoryDir, allowedSuffixes));
                }
            } catch (IOException ignoredException) {
                result.clear();
            }
        }
        return result.isEmpty() ? listClasspathArticleTemplateResources(allowedSuffixes, ignored) : result;
    }

    /**
     * 递归枚举文章模板资源，供系统模板资产重建使用。
     *
     * @param allowedSuffixes 允许的文件后缀
     * @return 模板资源快照列表
     */
    public List<TemplateResourceFile> listAllArticleTemplateResources(Set<String> allowedSuffixes) {
        Path root = classpathDirectory(HTML_TEMPLATE_ROOT);
        if (root != null && Files.isDirectory(root)) {
            try (Stream<Path> stream = Files.walk(root)) {
                List<TemplateResourceFile> result = stream
                        .filter(Files::isRegularFile)
                        .filter(path -> allowedSuffix(path, allowedSuffixes))
                        .filter(path -> !hasHiddenPath(root, path))
                        .sorted(Comparator.comparing(path -> root.relativize(path).toString()))
                        .map(path -> resourceSnapshot(root, path))
                        .toList();
                if (!result.isEmpty()) {
                    return result;
                }
            } catch (IOException ignored) {
                return List.of();
            }
        }
        return listClasspathArticleTemplateResources(allowedSuffixes, Set.of());
    }

    /**
     * 枚举系统主题资源。
     *
     * @return 系统主题资源快照列表
     */
    public List<TemplateResourceFile> listThemeResources() {
        Path root = classpathDirectory(THEME_ROOT);
        if (root != null && Files.isDirectory(root)) {
            try (Stream<Path> stream = Files.list(root)) {
                List<TemplateResourceFile> result = stream
                        .filter(Files::isRegularFile)
                        .filter(path -> path.getFileName().toString().endsWith(".yaml") || path.getFileName().toString().endsWith(".yml"))
                        .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                        .map(path -> resourceSnapshot(root, path))
                        .toList();
                if (!result.isEmpty()) {
                    return result;
                }
            } catch (IOException ignored) {
                return List.of();
            }
        }
        return listClasspathThemeResources();
    }

    /**
     * 读取用户学习模板快照。
     *
     * @param themeKey 学习主题 key
     * @return 快照 HTML；不存在时返回空文本
     */
    public String learnedTemplateSnapshot(String themeKey) {
        Path snapshotPath = learnedTemplateSnapshotPath(themeKey);
        return snapshotPath == null || !Files.isRegularFile(snapshotPath) ? "" : readPath(snapshotPath);
    }

    /**
     * 清理旧 static 目录中的学习模板兼容文件。
     *
     * @param themeKey 学习主题 key
     */
    public void deleteLegacyLearnedTemplateFiles(String themeKey) {
        deleteIfExists(learnedTemplateSnapshotPath(themeKey));
        deleteIfExists(learnedThemeFilePath(themeKey, ".yaml"));
        deleteIfExists(learnedThemeFilePath(themeKey, ".yml"));
    }

    /**
     * 根据相对路径解析模板文件。
     *
     * @param relativePath 模板相对路径
     * @return 模板文件路径
     */
    public Path templateFile(String relativePath) {
        Path root = classpathDirectory(HTML_TEMPLATE_ROOT);
        if (root == null) {
            return null;
        }
        Path candidate = root.resolve(text(relativePath)).normalize();
        return candidate.startsWith(root) ? candidate : null;
    }

    /**
     * 查询主题文件路径。
     *
     * @param themeName 主题名称
     * @return 主题文件路径
     */
    public Path themePath(String themeName) {
        Path root = classpathDirectory(THEME_ROOT);
        if (root == null) {
            return null;
        }
        String safeName = fileStem(text(themeName));
        Path yaml = root.resolve(safeName + ".yaml").normalize();
        if (yaml.startsWith(root) && Files.exists(yaml)) {
            return yaml;
        }
        Path yml = root.resolve(safeName + ".yml").normalize();
        return yml.startsWith(root) && Files.exists(yml) ? yml : null;
    }

    /**
     * 查询学习模板快照文件路径。
     *
     * @param themeKey 主题 key
     * @return 快照文件路径
     */
    public Path learnedTemplateSnapshotPath(String themeKey) {
        Path root = classpathDirectory(TEMPLATE_ASSET_ROOT + "/learned_templates");
        if (root == null) {
            return null;
        }
        Path snapshot = root.resolve(safeResourceStem(themeKey) + ".html").normalize();
        return snapshot.startsWith(root) ? snapshot : null;
    }

    private Path learnedThemeFilePath(String themeKey, String suffix) {
        Path root = classpathDirectory(THEME_ROOT);
        if (root == null) {
            return null;
        }
        Path file = root.resolve(safeResourceStem(themeKey) + text(suffix)).normalize();
        return file.startsWith(root) ? file : null;
    }

    /**
     * 返回 classpath 目录在本地文件系统的路径。
     *
     * @param path classpath 目录
     * @return 本地路径；目录不存在时返回 null
     */
    public Path classpathDirectory(String path) {
        Path resourcePath = resourcePath(path);
        return resourcePath == null || !Files.isDirectory(resourcePath) ? null : resourcePath;
    }

    /**
     * 根据模板资产相对路径解析文件。
     *
     * @param relativePath 模板资产相对路径
     * @return 模板资产文件路径；路径越界时返回 null
     */
    public Path templateAssetFile(String relativePath) {
        Path root = classpathDirectory(TEMPLATE_ASSET_ROOT);
        if (root == null) {
            return null;
        }
        String value = text(relativePath).replace('\\', '/');
        if (value.isBlank()) {
            return null;
        }
        Path path = Path.of(value);
        if (path.isAbsolute()) {
            return null;
        }
        Path candidate = root.resolve(value).normalize();
        return candidate.startsWith(root) ? candidate : null;
    }

    /**
     * 读取模板资产相对路径文件。
     *
     * @param relativePath 模板资产相对路径
     * @return 文件内容；不存在或越界时返回空文本
     */
    public String templateAssetText(String relativePath) {
        Path file = templateAssetFile(relativePath);
        if (file != null && Files.isRegularFile(file)) {
            return readPath(file);
        }
        return classpathText(TEMPLATE_ASSET_ROOT + "/" + text(relativePath));
    }

    private List<TemplateResourceFile> listClasspathArticleTemplateResources(Set<String> allowedSuffixes, Set<String> ignoredCategories) {
        List<TemplateResourceFile> result = new ArrayList<>();
        for (Resource resource : resolveClasspathResources(HTML_TEMPLATE_ROOT + "/*/*")) {
            String relativePath = resourceRelativePath(resource, HTML_TEMPLATE_ROOT);
            String category = templateCategory(relativePath);
            if (relativePath.isBlank()
                    || hasHiddenRelativePath(relativePath)
                    || ignoredCategories.contains(category)
                    || !allowedSuffix(resourceName(resource), allowedSuffixes)) {
                continue;
            }
            result.add(resourceSnapshot(resource, HTML_TEMPLATE_ROOT));
        }
        result.sort(Comparator.comparing(TemplateResourceFile::relativePath));
        return result;
    }

    private List<TemplateResourceFile> listClasspathThemeResources() {
        List<TemplateResourceFile> result = new ArrayList<>();
        for (Resource resource : resolveClasspathResources(THEME_ROOT + "/*")) {
            String fileName = resourceName(resource);
            if (!(fileName.endsWith(".yaml") || fileName.endsWith(".yml"))) {
                continue;
            }
            result.add(resourceSnapshot(resource, THEME_ROOT));
        }
        result.sort(Comparator.comparing(TemplateResourceFile::fileName));
        return result;
    }

    private Resource[] resolveClasspathResources(String pattern) {
        try {
            return RESOURCE_RESOLVER.getResources("classpath*:" + pattern);
        } catch (IOException ignored) {
            return new Resource[0];
        }
    }

    private List<TemplateResourceFile> listCategoryTemplates(Path root, Path categoryDir, Set<String> allowedSuffixes) {
        try (Stream<Path> stream = Files.list(categoryDir)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(path -> allowedSuffix(path, allowedSuffixes))
                    .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                    .map(path -> resourceSnapshot(root, path))
                    .toList();
        } catch (IOException ignored) {
            return List.of();
        }
    }

    private TemplateResourceFile resourceSnapshot(Path root, Path file) {
        String relativePath = root.relativize(file).toString().replace('\\', '/');
        String fileName = file.getFileName().toString();
        return new TemplateResourceFile(
                relativePath,
                fileName,
                fileStem(fileName),
                fileSuffix(fileName),
                templateCategory(relativePath),
                readPath(file),
                updatedAt(file)
        );
    }

    private TemplateResourceFile resourceSnapshot(Resource resource, String rootMarker) {
        String relativePath = resourceRelativePath(resource, rootMarker);
        String fileName = resourceName(resource);
        return new TemplateResourceFile(
                relativePath,
                fileName,
                fileStem(fileName),
                fileSuffix(fileName),
                templateCategory(relativePath),
                readResource(resource),
                updatedAt(resource)
        );
    }

    private boolean allowedSuffix(Path path, Set<String> allowedSuffixes) {
        return allowedSuffix(path.getFileName().toString(), allowedSuffixes);
    }

    private boolean allowedSuffix(String fileName, Set<String> allowedSuffixes) {
        Set<String> suffixes = allowedSuffixes == null ? Set.of() : allowedSuffixes;
        return suffixes.contains(fileSuffix(fileName));
    }

    private boolean hasHiddenPath(Path root, Path path) {
        Path relative = root.relativize(path);
        for (Path part : relative) {
            if (part.toString().startsWith(".")) {
                return true;
            }
        }
        return false;
    }

    private boolean hasHiddenRelativePath(String relativePath) {
        for (String part : text(relativePath).replace('\\', '/').split("/")) {
            if (part.startsWith(".")) {
                return true;
            }
        }
        return false;
    }

    private void deleteIfExists(Path path) {
        if (path == null || !Files.isRegularFile(path)) {
            return;
        }
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // 旧 static 兼容文件清理失败不影响数据库事实。
        }
    }

    private Path resourcePath(String path) {
        for (Path candidate : resourcePathCandidates(path)) {
            if (Files.exists(candidate)) {
                return candidate;
            }
        }
        try {
            ClassPathResource resource = new ClassPathResource(path);
            if (resource.exists()) {
                return resource.getFile().toPath();
            }
        } catch (IOException ignored) {
            return null;
        }
        return null;
    }

    private List<Path> resourcePathCandidates(String path) {
        Path workDir = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
        Path projectDir = workDir.getFileName() != null && "frontend".equals(workDir.getFileName().toString())
                ? workDir.getParent()
                : workDir;
        List<Path> roots = new ArrayList<>();
        roots.add(projectDir.resolve("src/main/resources"));
        roots.add(projectDir.resolve("target/classes"));
        roots.add(projectDir.resolve("src/main/resources/static"));
        roots.add(projectDir.resolve("target/classes/static"));
        roots.add(projectDir.resolve("static"));
        if (!projectDir.equals(workDir)) {
            roots.add(workDir.resolve("src/main/resources"));
            roots.add(workDir.resolve("target/classes"));
        }
        return roots.stream()
                .map(root -> root.resolve(path).normalize())
                .distinct()
                .toList();
    }

    private Resource classpathResource(String path) {
        return new ClassPathResource(text(path).replace('\\', '/'));
    }

    private String classpathText(String path) {
        return readResource(classpathResource(path));
    }

    private JsonNode loadThemeConfig(String safeThemeName) {
        Path themePath = themePath(safeThemeName);
        if (themePath != null && Files.isRegularFile(themePath)) {
            return loadYamlObject(themePath);
        }
        JsonNode yaml = loadYamlObject(classpathText(THEME_ROOT + "/" + safeThemeName + ".yaml"));
        return yaml.isEmpty() ? loadYamlObject(classpathText(THEME_ROOT + "/" + safeThemeName + ".yml")) : yaml;
    }

    private JsonNode loadYamlObject(Path path) {
        try {
            return loadYamlObject(Files.readString(path, StandardCharsets.UTF_8));
        } catch (IOException ignored) {
        }
        return OBJECT_MAPPER.createObjectNode();
    }

    private JsonNode loadYamlObject(String content) {
        try {
            if (text(content).isBlank()) {
                return OBJECT_MAPPER.createObjectNode();
            }
            Object loaded = new Yaml().load(content);
            if (loaded == null) {
                return OBJECT_MAPPER.createObjectNode();
            }
            JsonNode node = OBJECT_MAPPER.valueToTree(loaded);
            if (node != null && node.isObject()) {
                return node;
            }
        } catch (Exception ignored) {
        }
        return OBJECT_MAPPER.createObjectNode();
    }

    private Map<String, String> themeColors(JsonNode colors) {
        if (colors == null || !colors.isObject()) {
            return Map.of();
        }
        Map<String, String> result = new LinkedHashMap<>();
        colors.fields().forEachRemaining(entry -> {
            JsonNode value = entry.getValue();
            if (value != null && value.isValueNode()) {
                result.put(entry.getKey(), text(value.asText("")));
            }
        });
        return result;
    }

    private String readPath(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            return "";
        }
    }

    private String readResource(Resource resource) {
        if (resource == null || !resource.exists()) {
            return "";
        }
        try {
            return new String(resource.getContentAsByteArray(), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            return "";
        }
    }

    private String updatedAt(Path path) {
        try {
            return Files.getLastModifiedTime(path).toInstant().toString();
        } catch (IOException ignored) {
            return Instant.EPOCH.toString();
        }
    }

    private String updatedAt(Resource resource) {
        try {
            return Instant.ofEpochMilli(resource.lastModified()).toString();
        } catch (IOException ignored) {
            return Instant.EPOCH.toString();
        }
    }

    private String resourceName(Resource resource) {
        String filename = resource == null ? "" : resource.getFilename();
        return text(filename);
    }

    private String resourceRelativePath(Resource resource, String rootMarker) {
        String marker = text(rootMarker).replace('\\', '/');
        try {
            String url = URLDecoder.decode(resource.getURL().toString(), StandardCharsets.UTF_8);
            int index = url.indexOf(marker + "/");
            if (index >= 0) {
                return url.substring(index + marker.length() + 1).replace('\\', '/');
            }
        } catch (IOException ignored) {
            // 资源 URL 不可读时退回文件名，调用方会按普通文件兜底。
        }
        return resourceName(resource);
    }

    private String safeResourceStem(String value) {
        String normalized = text(value).replaceAll("[^A-Za-z0-9._-]+", "-");
        normalized = normalized.replaceAll("^-+", "").replaceAll("-+$", "");
        return normalized.isBlank() ? "learned-template" : normalized;
    }

    private String fileStem(String filename) {
        String text = text(filename);
        int index = text.lastIndexOf('.');
        return index <= 0 ? text : text.substring(0, index);
    }

    private String fileSuffix(String filename) {
        String text = text(filename);
        int index = text.lastIndexOf('.');
        return index < 0 ? "" : text.substring(index).toLowerCase();
    }

    private String templateCategory(String relativePath) {
        String normalized = text(relativePath).replace('\\', '/');
        int slash = normalized.indexOf('/');
        return slash > 0 ? normalized.substring(0, slash) : "";
    }

    private String text(CharSequence value) {
        return TextValues.trimToEmpty(value);
    }

    /**
     * 模板资源文件快照。
     *
     * @param relativePath 模板根目录下相对路径
     * @param fileName     文件名
     * @param fileStem     文件名主干
     * @param suffix       小写文件后缀
     * @param category     一级分类目录
     * @param content      文件内容
     * @param updatedAt    更新时间
     */
    public record TemplateResourceFile(
            String relativePath,
            String fileName,
            String fileStem,
            String suffix,
            String category,
            String content,
            String updatedAt
    ) {
    }
}
