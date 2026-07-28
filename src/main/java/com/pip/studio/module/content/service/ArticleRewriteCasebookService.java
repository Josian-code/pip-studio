package com.pip.studio.module.content.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.ClassPathTextResources;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.List;

/**
 * 文章改写案例库服务，负责读取内容模块内置的案例库资源并提供稳定快照。
 */
@Service
public class ArticleRewriteCasebookService {
    /**
     * 案例库结构化资源路径。
     */
    private static final String RESOURCE_PATH = "prompts/article-rewrite-casebook.json";

    private final List<ArticleRewriteCasebook.Entry> entries;
    private final String promptReference;

    public ArticleRewriteCasebookService() {
        this(readBundledResource(RESOURCE_PATH));
    }

    ArticleRewriteCasebookService(Resource resource) {
        this(readResource(resource));
    }

    private ArticleRewriteCasebookService(String resourceText) {
        this.entries = ArticleRewriteCasebook.parseEntries(resourceText);
        this.promptReference = ArticleRewriteCasebook.renderPromptReference(entries);
    }

    /**
     * 返回结构化案例库条目。
     *
     * @return 不可变案例条目列表
     */
    public List<ArticleRewriteCasebook.Entry> entries() {
        return entries;
    }

    /**
     * 返回由 JSON 案例库生成的模型提示词文本。
     *
     * @return 案例库提示词
     */
    public String promptReference() {
        return promptReference;
    }

    private static String readBundledResource(String path) {
        try {
            return ClassPathTextResources.readUtf8(path);
        } catch (IOException ex) {
            throw new BusinessException(Code.AIGC_DETECTION_FAILED, ex);
        }
    }

    private static String readResource(Resource resource) {
        try {
            return ClassPathTextResources.readUtf8(resource);
        } catch (IOException ex) {
            throw new BusinessException(Code.AIGC_DETECTION_FAILED, ex);
        }
    }
}
