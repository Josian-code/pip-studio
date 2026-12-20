package com.pip.studio.module.publish.service.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.model.dto.PlatformStyleTemplateDTO;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;

import java.util.Map;
import java.util.Set;

/**
 * 将中立冻结作品投影为指定连接器的字段与媒体清单。
 * 实现只能接受受限的用户补充字段，不得读取可变工作稿或信任客户端自报媒体引用。
 */
public interface PublishPackageProjector {
    /** 已部署适配器键，须与规则中的 adapterKey 一致。 */
    String adapterKey();

    /** 精确判断已实现的场景组合，不把目录配置当作代码实现。 */
    boolean supports(PlatformSceneRefDTO scene);

    /** 仅声明投影器实际处理的用户补充字段；规则仍须同时声明来源为 user。 */
    default Set<String> editableFields() {
        return Set.of();
    }

    /** 适配器可补充跨字段校验，未通过时允许先保存为待补充版本。 */
    default boolean acceptsFields(JsonNode fields) {
        return true;
    }

    /** 只有确实将 title/content 投影为可审阅 HTML 的实现才可开放通用图文预览。 */
    default boolean supportsArticleHtmlPreview() {
        return false;
    }

    /**
     * 在冻结证据复核后构造平台载荷；不调用外部平台，也不在此方法写业务事实。
     *
     * @param document 已冻结的中立作品
     * @param requestedFields 用户补充的受限平台字段
     * @param verified 原素材字节已由 material Owner 核验的图片证据
     * @return 服务端生成的字段和媒体清单
     */
    Projection project(ContentDocumentDTO document, JsonNode requestedFields,
            Map<Long, ImmutableImageRefDTO> verified);

    /**
     * 使用规则绑定的生效样式模板投影；历史投影器未声明模板时沿用原始安全投影。
     *
     * @param document 已冻结的中立作品
     * @param requestedFields 用户补充字段
     * @param verified 服务端核验的媒体证据
     * @param styleTemplate 当前规则绑定的生效模板，可为空
     * @return 平台字段和媒体清单
     */
    default Projection project(ContentDocumentDTO document, JsonNode requestedFields,
            Map<Long, ImmutableImageRefDTO> verified, PlatformStyleTemplateDTO styleTemplate) {
        return project(document, requestedFields, verified);
    }

    /** 字段与媒体清单分别进入规则校验和不可变载荷摘要。 */
    record Projection(ObjectNode fields, ObjectNode mediaManifest) { }
}
