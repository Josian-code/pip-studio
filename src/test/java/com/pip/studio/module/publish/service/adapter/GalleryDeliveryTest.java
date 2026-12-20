package com.pip.studio.module.publish.service.adapter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.ContentMediaRoleEnum;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.entity.TbPlatformMediaPolicy;
import com.pip.studio.module.account.entity.TbPlatformStyleTemplate;
import com.pip.studio.module.account.mapper.TbPlatformDictionarySnapshotMapper;
import com.pip.studio.module.account.mapper.TbPlatformMediaPolicyMapper;
import com.pip.studio.module.account.mapper.TbPlatformStyleTemplateMapper;
import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.service.PlatformMediaPolicySchemaService;
import com.pip.studio.module.account.service.PlatformSceneResourceQueryService;
import com.pip.studio.module.external.account.client.TelegramBotConnectionClient;
import com.pip.studio.module.publish.service.PlatformConfigDependencyService;
import com.pip.studio.module.account.service.PlatformRuleValidationService;
import com.pip.studio.module.account.service.PlatformStyleTemplateSchemaService;
import com.pip.studio.module.account.service.TelegramChannelCredentialService;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.service.ContentRichTextService;
import com.pip.studio.module.external.account.model.dto.ConnectionCredentialRequest;
import com.pip.studio.module.external.account.model.dto.PlatformCredentialContextDTO;
import com.pip.studio.module.external.publish.telegram.client.TelegramBotClient;
import com.pip.studio.module.material.model.dto.ImmutableImageDeliveryDTO;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.publish.model.dto.PublishDeliveryRequestDTO;
import com.pip.studio.module.publish.service.PublishArticleProjectionService;
import com.pip.studio.module.publish.service.PublishMediaManifestValidationService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GalleryDeliveryTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final PlatformStyleTemplateSchemaService styles = new PlatformStyleTemplateSchemaService(mapper);
    private final GalleryHandoffAdapter handoff = new GalleryHandoffAdapter(mapper, styles);
    private final ArticleHandoffAdapter article = new ArticleHandoffAdapter(mapper,
            new PublishArticleProjectionService(new ContentRichTextService(), styles));
    private final TelegramBotClient bot = mock(TelegramBotClient.class);
    private final TelegramChannelCredentialService credentials = mock(TelegramChannelCredentialService.class);
    private final ImmutableImageService images = mock(ImmutableImageService.class);
    private final TelegramGalleryAdapter telegram = new TelegramGalleryAdapter(mapper, styles, bot, credentials, images);

    private ImmutableImageRefDTO image(long id, int width) {
        return new ImmutableImageRefDTO(1, id, 7L, "source.png", "image/png", 500, width, 200, "a".repeat(64));
    }
    private ContentDocumentDTO document(ImmutableImageRefDTO... refs) {
        return new ContentDocumentDTO(4, CreationContentTypeEnum.IMAGE, "imageGallery", "原题", "原文", "",
                java.util.Arrays.stream(refs).map(i -> new ContentDocumentDTO.MediaRef(i.assetId(), ContentMediaRoleEnum.GALLERY,
                        new ContentDocumentDTO.ImageEvidence(1, i.contentType(), i.sizeBytes(), i.width(),
                                i.height(), i.checksum()))).toList());
    }
    private PlatformSceneRefDTO scene(String platform, PlatformDeliveryActionEnum action, String subtype) {
        return new PlatformSceneRefDTO(1L, platform, platform + ".image." + action.getValue(), "测试", "image",
                subtype, action.getDeliveryMode().getValue(), action.getValue(), action.getSuccessMeaning(),
                null, null, true, false, 0L);
    }
    private PublishDeliveryRequestDTO delivery(String platform, String key, String action, String manifest) {
        return new PublishDeliveryRequestDTO(7L, 9L, 12L, 13L, 14L, 15L, 3, platform,
                platform + ".image." + action, 0L, 17L, "b".repeat(64), "image", "imageGallery", key, action, null,
                "{\"contentType\":\"image\",\"presentationSubtype\":\"imageGallery\","
                        + "\"fields\":{\"title\":\"原题\",\"content\":\"原文\"}}", manifest, "request");
    }

    /** 使用初始化中的实际模板，复核后台依赖检查与准备阶段读取的资源一致。 */
    private PlatformSceneResourceQueryService seededResources(String sql, PlatformSceneRefDTO scene,
            PlatformRuleSpecDTO rule) throws Exception {
        var policies = mock(TbPlatformMediaPolicyMapper.class);
        var templates = mock(TbPlatformStyleTemplateMapper.class);
        var resources = new PlatformSceneResourceQueryService(mock(TbPlatformDictionarySnapshotMapper.class),
                policies, templates, mapper, styles, new PlatformMediaPolicySchemaService(mapper));
        var template = new TbPlatformStyleTemplate();
        template.setId(11L);
        template.setStatus("active");
        template.setTemplateKey(rule.stylePolicyKey());
        template.setTemplateVersion(rule.stylePolicyVersion());
        template.setMinAdapterVersion(1);
        template.setMaxAdapterVersion(1);
        template.setPlatformKey(scene.platformKey());
        template.setSceneKey(scene.sceneKey());
        template.setContentType(scene.contentType());
        template.setAdapterKey(rule.adapterKey());
        template.setSchemaJson("article".equals(scene.contentType())
                ? (ArticleHandoffAdapter.KEY.equals(rule.adapterKey())
                    ? "{\"allowedBlocks\":[\"heading\",\"paragraph\",\"quote\",\"list\",\"image\",\"link\"],\"externalScripts\":false}"
                    : "{\"allowedBlocks\":[\"paragraph\"],\"externalScripts\":false}")
                : "{\"allowedBlocks\":[\"title\",\"caption\",\"image\"],\"externalScripts\":false}");
        assertTrue(sql.contains(template.getSchemaJson()));
        when(templates.selectList(any())).thenReturn(List.of(template));
        var rows = new java.util.ArrayList<TbPlatformMediaPolicy>();
        for (var media : rule.mediaRules()) {
            var policy = new TbPlatformMediaPolicy();
            policy.setStatus("active");
            policy.setRole(media.role());
            policy.setMinCount(media.minCount());
            policy.setMaxCount(media.maxCount());
            policy.setMaxBytes(media.maxBytes());
            policy.setMimeTypesJson(mapper.writeValueAsString(media.mimeTypes()));
            policy.setRightsPolicyJson("{}");
            policy.setProcessingPolicyJson("{}");
            String mode = "handoff".equals(scene.deliveryAction()) ? "clientFetch" : "platformUpload";
            assertTrue(sql.contains("'" + scene.deliveryAction() + "', '" + mode + "'"));
            policy.setAcquisitionMode(mode);
            rows.add(policy);
        }
        when(policies.selectList(any())).thenReturn(rows);
        var text = new TelegramArticleAdapter(mapper, styles, bot, credentials);
        var dependencies = new PlatformConfigDependencyService(
                new PublishAdapterRegistry(List.of(telegram, handoff, text, article), new MockEnvironment()),
                new PublishPackageProjectorRegistry(List.of(telegram, handoff, text, article)),
                new PublishDeliveryExecutorRegistry(List.of(telegram, handoff, text, article)), null, null,
                List.of(new TelegramBotConnectionClient(bot)), null, resources, null);
        var result = dependencies.inspect(scene, 9L, rule);
        assertTrue(result.platformIdentitySupported());
        assertEquals(List.of(), result.missingCapabilities(), scene.sceneKey());
        assertNotNull(resources.activeStyleTemplate(scene, rule));
        if (!rule.mediaRules().isEmpty()) {
            var policy = rows.getFirst();
            String mode = policy.getAcquisitionMode();
            policy.setAcquisitionMode("clientFetch".equals(mode) ? "platformUpload" : "clientFetch");
            assertFalse(dependencies.inspect(scene, 9L, rule).missingCapabilities().isEmpty());
            policy.setAcquisitionMode(mode);
        }
        return resources;
    }

    @Test
    void seedIsCanonicalAndEachExactCombinationCanPrepareAndExecute() throws Exception {
        var registry = new PublishAdapterRegistry(List.of(telegram, handoff), new MockEnvironment());
        var projectors = new PublishPackageProjectorRegistry(List.of(telegram, handoff));
        var executors = new PublishDeliveryExecutorRegistry(List.of(telegram, handoff));
        var compiler = new PlatformRuleValidationService();
        var sql = Files.readString(Path.of("sql/account/02_init_data.sql"));
        var rows = Pattern.compile("'(xiaohongshu|douyin|telegram)', '[^']+\\.image\\.(handoff|submit)',[^\\n]+\\s+'(\\{[^\\n]+\\})'").matcher(sql);
        int checked = 0;
        while (rows.find()) {
            var platform = rows.group(1);
            var action = "submit".equals(rows.group(2)) ? PlatformDeliveryActionEnum.SUBMIT : PlatformDeliveryActionEnum.HANDOFF;
            var scene = scene(platform, action, "imageGallery");
            var compiled = compiler.read(rows.group(3));
            assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(rows.group(3).getBytes(UTF_8))),
                    compiled.ruleHash(), platform);
            var spec = compiled.spec();
            assertTrue(registry.supportsIdentity(scene, spec), platform);
            assertEquals(List.of(), registry.compatibility(scene, spec).blockedReasons(), platform);
            assertTrue(executors.available(spec.adapterKey(), scene));
            assertFalse(executors.available(spec.adapterKey(), scene(platform, action, "richArticle")));
            var projector = projectors.require(spec.adapterKey(), scene);
            var verified = Map.of(4L, image(4L, 300), 8L, image(8L, 450));
            var original = document(verified.get(8L), verified.get(4L));
            var resources = seededResources(sql, scene, spec);
            var projection = projector.project(original, mapper.createObjectNode().put("title", platform), verified,
                    resources.activeStyleTemplate(scene, spec));
            assertTrue(resources.inspectMediaManifest(scene, 9L, spec, projection.mediaManifest()).blockers().isEmpty());
            if ("xiaohongshu".equals(platform)) {
                var fields = projection.fields().deepCopy();
                assertTrue(compiler.acceptsFields(spec, fields.put("title", "🌱".repeat(20))));
                assertFalse(compiler.acceptsFields(spec, fields.put("title", "🌱".repeat(21))));
            }
            assertEquals("原题", original.title());
            assertEquals(platform, projection.fields().path("title").asText());
            assertEquals("原文", projection.fields().path("content").asText());
            assertEquals(8, projection.mediaManifest().at("/images/0/assetId").asInt());
            assertEquals(4, projection.mediaManifest().at("/images/1/assetId").asInt());
            assertTrue(compiler.acceptsFields(spec, projection.fields()));
            assertTrue(projector.acceptsFields(projection.fields()));
            new PublishMediaManifestValidationService(null).validateFrozenImages(projection.mediaManifest(), spec, verified);
            checked++;
        }
        assertEquals(3, checked);
    }

    @Test
    void everyDestinationMatchesExactlyOneSeedPerFormatAndNeverSubmitsRemotely() throws Exception {
        String sql = Files.readString(Path.of("sql/account/02_init_data.sql"));
        var directory = mapper.readTree(Files.readString(Path.of("frontend/src/shared/config/publish-destinations.json")));
        var identities = new java.util.HashSet<String>();
        directory.fields().forEachRemaining(row -> {
            for (String type : List.of("article", "image")) {
                if (row.getValue().has(type)) identities.add(row.getKey() + "." + type + ".handoff");
            }
        });
        var expected = new java.util.HashSet<String>();
        for (var adapter : List.of(article.descriptor(), handoff.descriptor())) {
            for (var combo : adapter.combinations()) {
                combo.platformKeys().forEach(key -> expected.add(key + "." + combo.contentType().getValue() + ".handoff"));
            }
        }
        assertEquals(expected, identities);
        assertTrue(identities.remove("xiaohongshu.image.handoff"));
        assertTrue(identities.remove("douyin.image.handoff"));
        var compiler = new PlatformRuleValidationService();
        var rows = Pattern.compile("\\(\\d+, '([a-z_0-9]+)', '(article|image)', (\\d+), (\\d+), (\\d+)\\)").matcher(sql);
        var templates = Pattern.compile("'(\\{\"adapterKey\":\"(article|gallery)_handoff_adapter\"[^\\n]+%3\\$s[^\\n]+\\})'").matcher(sql);
        var formats = new java.util.HashMap<String, String>();
        while (templates.find()) formats.put(templates.group(2), templates.group(1));
        while (rows.find()) {
            var key = rows.group(1);
            boolean rich = "article".equals(rows.group(2));
            String sceneKey = key + "." + rows.group(2) + ".handoff";
            assertTrue(identities.remove(sceneKey), sceneKey);
            String raw = formats.get(rich ? "article" : "gallery").formatted(rows.group(3), rows.group(4), rows.group(5));
            var rule = compiler.read(raw);
            assertEquals(raw, rule.ruleJson());
            var spec = rule.spec();
            var scene = new PlatformSceneRefDTO(1L, key, sceneKey, "交接", rows.group(2), rich ? "richArticle" : "imageGallery",
                    "clientHandoff", "handoff", "handedOff", null, null, true, false, 0L);
            assertTrue(LocalHandoff.supports(key, spec.adapterKey(), spec.connectionStrategyKey()));
            assertFalse(LocalHandoff.supports(key, spec.adapterKey(), rich ? "gallery_manual" : "article_manual"));
            var resources = seededResources(sql, scene, spec);
            if (!rich) continue;
            var doc = new ContentDocumentDTO(1, CreationContentTypeEnum.ARTICLE, "richArticle", "原题",
                    "摘要", "第一段\\n\\n**第二段**", List.of());
            var projected = article.project(doc, mapper.createObjectNode().put("title", "新题"), Map.of(),
                    resources.activeStyleTemplate(scene, spec));
            assertEquals("新题", projected.fields().path("title").asText());
            assertTrue(projected.fields().path("content").asText().contains("<strong>第二段</strong>"));
            assertTrue(compiler.acceptsFields(spec, projected.fields()));
            new PublishMediaManifestValidationService(null).validateFrozenImages(projected.mediaManifest(), spec, Map.of());
            assertTrue(resources.inspectMediaManifest(scene, 9L, spec, projected.mediaManifest()).blockers().isEmpty());
            assertThrows(BusinessException.class, () -> article.project(doc, mapper.createObjectNode().put("content","改稿"), Map.of()));
            var request = new PublishDeliveryRequestDTO(7L, 9L, 12L, 13L, 14L, 15L, 3, key, sceneKey, 0L, 17L,
                    rule.ruleHash(), "article", "richArticle", spec.adapterKey(), "handoff", null,
                    projected.fields().toString(), projected.mediaManifest().toString(), "request");
            assertEquals("handoffReady", article.execute(request, () -> fail("remote"), () -> fail("effect")).step());
        }
        assertTrue(identities.isEmpty(), identities.toString());
    }

    @Test
    void articleHandoffKeepsCoverSeparateAndRepeatedInlineImagesInDocumentOrder() throws Exception {
        var cover = image(4, 200);
        var inline = image(8, 250);
        var tree = mapper.readTree("""
                {"type":"doc","content":[
                  {"type":"paragraph","content":[{"type":"text","text":"正文"}]},
                  {"type":"image","attrs":{"assetId":"8","alt":"插图"}},
                  {"type":"image","attrs":{"assetId":"8","alt":"重复插图"}}]}
                """);
        var media = List.of(
                new ContentDocumentDTO.MediaRef(4L, ContentMediaRoleEnum.COVER, document(cover).media().getFirst().image()),
                new ContentDocumentDTO.MediaRef(8L, ContentMediaRoleEnum.INLINE, document(inline).media().getFirst().image()));
        var doc = new ContentDocumentDTO(3, CreationContentTypeEnum.ARTICLE, "richArticle", "标题", "", "", media, tree);
        var projection = article.project(doc, mapper.createObjectNode(), Map.of(4L, cover, 8L, inline));
        assertEquals(4, projection.mediaManifest().at("/cover/0/assetId").asInt());
        assertEquals(2, projection.mediaManifest().path("inlineImages").size());
        assertEquals(8, projection.mediaManifest().at("/inlineImages/1/assetId").asInt());
        assertEquals(2, projection.fields().path("content").textValue().split("pip-image:8", -1).length - 1);
        assertThrows(BusinessException.class, () -> article.project(doc, mapper.createObjectNode(), Map.of(4L, cover)));
        assertFalse(ArticleHandoffAdapter.matches("zhihu", article.adapterKey(), "zhihu.image.handoff"));
        assertFalse(LocalHandoff.supports("telegram", article.adapterKey()));
    }

    @Test
    void evidenceMustMatchAndOnlyTextCanBeCustomized() {
        var original = image(1, 300);
        assertThrows(BusinessException.class, () -> handoff.project(document(original), mapper.createObjectNode(),
                Map.of(1L, image(1, 301))));
        assertThrows(BusinessException.class, () -> telegram.project(document(original),
                mapper.createObjectNode().put("image", "other"), Map.of(1L, original)));
        var panorama = image(1, 4020);
        assertThrows(BusinessException.class, () -> telegram.project(document(panorama),
                mapper.createObjectNode(), Map.of(1L, panorama)));
        var fields = mapper.createObjectNode().put("title", "图").put("content", "🍁".repeat(1021));
        assertTrue(telegram.acceptsFields(fields));
        assertFalse(telegram.acceptsFields(fields.put("content", "🍁".repeat(1022))));
    }

    @Test
    void textChannelPreservesParagraphsAndRefusesMediaOrFormattingLoss() throws Exception {
        var text = new TelegramArticleAdapter(mapper, styles, bot, credentials);
        var sql = Files.readString(Path.of("sql/account/02_init_data.sql"));
        var spec = Pattern.compile("'(\\{\"adapterKey\":\"telegram_article_adapter\"[^\\n]+\\})'").matcher(sql);
        assertTrue(spec.find());
        var compiler = new PlatformRuleValidationService();
        var rule = compiler.read(spec.group(1));
        assertEquals(spec.group(1), rule.ruleJson());
        var scene = new PlatformSceneRefDTO(3L, "telegram", "telegram.article.submit", "频道文字", "article",
                "richArticle", "serverApi", "submit", "accepted", null, null, true, false, 0L);
        var registry = new PublishAdapterRegistry(List.of(text, telegram, handoff), new MockEnvironment());
        assertEquals(List.of(), registry.compatibility(scene, rule.spec()).blockedReasons());
        assertTrue(text.supportsScene(scene));
        var tree = mapper.readTree("""
                {"type":"doc","content":[{"type":"paragraph","content":[{"type":"text","text":"第一段"}]},
                {"type":"paragraph","content":[{"type":"text","text":"第二段"}]}]}
                """);
        var doc = new ContentDocumentDTO(2, CreationContentTypeEnum.ARTICLE, "richArticle", "标题", "", "", List.of(), tree);
        var resources = seededResources(sql, scene, rule.spec());
        var rendered = text.project(doc, mapper.createObjectNode(), Map.of(), resources.activeStyleTemplate(scene, rule.spec()));
        assertEquals("第一段\n\n第二段", rendered.fields().path("content").asText());
        assertTrue(compiler.acceptsFields(rule.spec(), rendered.fields()));
        assertTrue(text.acceptsFields(rendered.fields()));
        assertFalse(text.acceptsFields(rendered.fields().put("content", "字".repeat(4093))));
        new PublishMediaManifestValidationService(null).validateFrozenImages(rendered.mediaManifest(), rule.spec(), Map.of());
        for (String embed : List.of("![图](asset.png)", "<IMG src='asset.png'>", "<video src='clip.mp4'>")) {
            var legacy = new ContentDocumentDTO(1, CreationContentTypeEnum.ARTICLE, "richArticle", "标题", "",
                    embed, List.of());
            assertThrows(BusinessException.class, () -> text.project(legacy, mapper.createObjectNode(), Map.of()));
        }
        var picture = document(image(9, 123)).media();
        assertThrows(BusinessException.class, () -> text.project(new ContentDocumentDTO(3, CreationContentTypeEnum.ARTICLE,
                "richArticle", "标题", "", "", picture, tree), mapper.createObjectNode(), Map.of()));
        var complex = mapper.readTree("{\"type\":\"doc\",\"content\":[{\"type\":\"table\"}]}");
        assertThrows(BusinessException.class, () -> text.project(new ContentDocumentDTO(2, CreationContentTypeEnum.ARTICLE,
                "richArticle", "标题", "", "", List.of(), complex), mapper.createObjectNode(), Map.of()));
    }

    @Test
    void handoffNeverContactsPlatformOrClaimsUserCompletion() {
        var request = delivery("douyin", GalleryHandoffAdapter.KEY, "handoff", "{}");
        var result = handoff.execute(request, () -> fail("remote call"), () -> fail("external effect"));
        assertEquals("handoffReady", result.step());
        assertNull(result.externalRefId());
        assertFalse(handoff.supports(delivery("telegram", GalleryHandoffAdapter.KEY, "handoff", "{}")));
        assertFalse(handoff.supports(delivery("douyin", GalleryHandoffAdapter.KEY, "submit", "{}")));
        assertFalse(telegram.supports(delivery("telegram", TelegramGalleryAdapter.KEY, "handoff", "{}")));
    }

    @Test
    void rotatingCredentialsBlocksEffectAndReleasesTheImage() throws Exception {
        var original = image(10, 300);
        var path = Path.of("photo-fixture.png");
        var projection = telegram.project(document(original), mapper.createObjectNode(), Map.of(10L, original));
        var request = delivery("telegram", TelegramGalleryAdapter.KEY, "submit", projection.mediaManifest().toString());
        when(images.materializeForDelivery(any(), eq(10L), eq(original.checksum())))
                .thenReturn(new ImmutableImageDeliveryDTO(original, path));
        var context = new PlatformCredentialContextDTO(7L, 15L, 3, 6);
        when(credentials.require(any(), eq(15L), eq(3))).thenReturn(
                new ConnectionCredentialRequest(context, "telegram", "-100", "test", null, null, null, 7L),
                new ConnectionCredentialRequest(context, "telegram", "-100", "test", null, null, null, 8L));
        when(bot.send(any(), anyList(), eq("原题\n\n原文"), any(), any())).thenAnswer(invocation -> {
            invocation.<Runnable>getArgument(4).run();
            return new TelegramBotClient.SendResult(false, List.of(1L));
        });
        var effects = new AtomicInteger();
        assertThrows(BusinessException.class, () -> telegram.execute(request, () -> {}, effects::incrementAndGet));
        assertEquals(0, effects.get());
        verify(images).releaseDeliveryFile(path);
    }
}
