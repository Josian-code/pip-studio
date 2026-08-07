package com.pip.studio.module.external.hotspot;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotTextSanitizerTest {

    @Test
    void cleanHtmlTextRemovesMarkupDecodesEntitiesAndCompactsWhitespace() {
        String text = HotspotTextSanitizer.cleanHtmlText("""
                <p>AI&nbsp;<strong>热点</strong><br>
                继续 &amp; 升温</p>
                """);

        assertThat(text).isEqualTo("AI 热点 继续 & 升温");
    }

    @Test
    void summaryCleansHtmlAndCapsLengthAfterWhitespaceCompaction() {
        String text = HotspotTextSanitizer.summary("""
                <div>123&nbsp;456&nbsp;789</div>
                """, 7);

        assertThat(text).isEqualTo("123 456");
    }

    @Test
    void summaryRemovesTrailingReadMoreAction() {
        assertThat(HotspotTextSanitizer.summary(
                "聚焦主角在复杂环境中寻找真相并完成成长的故事。 查看更多 >",
                0
        )).isEqualTo("聚焦主角在复杂环境中寻找真相并完成成长的故事。");
    }

    @Test
    void sanitizeConfiguredBodyRemovesTrailingReadMoreLink() {
        HotspotTextSanitizer.SanitizedContent content = HotspotTextSanitizer.sanitizeConfiguredBody(
                """
                        <div class="description">
                          聚焦主角在复杂环境中寻找真相并完成成长的故事。
                          <a class="look-more" href="/search">查看更多 &gt;</a>
                        </div>
                        """,
                "text",
                "https://top.example.com/board",
                "示例电视剧",
                "聚焦主角在复杂环境中寻找真相并完成成长的故事。",
                "",
                ""
        );

        assertThat(content.body())
                .contains("聚焦主角在复杂环境中寻找真相并完成成长的故事。")
                .doesNotContain("查看更多", "look-more");
    }

    @Test
    void summaryKeepsCleanTextWhenMaxLengthIsNotPositive() {
        assertThat(HotspotTextSanitizer.summary("<p>热点&nbsp;摘要</p>", 0))
                .isEqualTo("热点 摘要");
    }

    @Test
    void meaningfulTextRejectsTitlesMetricsAndMediaPlaceholders() {
        assertThat(HotspotTextSanitizer.hasMeaningfulText("同一个标题", "同一个标题")).isFalse();
        assertThat(HotspotTextSanitizer.hasMeaningfulText("10.0万", "公众号文章")).isFalse();
        assertThat(HotspotTextSanitizer.hasMeaningfulText("[3 张图片]", "图集")).isFalse();
        assertThat(HotspotTextSanitizer.hasMeaningfulText("rt", "知乎问题")).isFalse();
        assertThat(HotspotTextSanitizer.hasMeaningfulText("这是可直接阅读的真实摘要。", "知乎问题")).isTrue();
    }

    @Test
    void meaningfulBodyRejectsSummaryAuthorLinksAndMetadataCompositions() {
        assertThat(HotspotTextSanitizer.hasMeaningfulBody(
                "文章摘要", "文章标题", "文章摘要", "作者账号", false
        )).isFalse();
        assertThat(HotspotTextSanitizer.hasMeaningfulBody(
                "作者账号", "文章标题", "文章摘要", "作者账号", false
        )).isFalse();
        assertThat(HotspotTextSanitizer.hasMeaningfulBody(
                "文章标题文章摘要", "文章标题", "文章摘要", "作者账号", false
        )).isFalse();
        assertThat(HotspotTextSanitizer.hasMeaningfulBody(
                "https://example.com/article/1", "文章标题", "文章摘要", "作者账号", false
        )).isFalse();
        assertThat(HotspotTextSanitizer.hasMeaningfulBody(
                "这是独立于卡片元数据的真实正文内容。", "文章标题", "文章摘要", "作者账号", false
        )).isTrue();
    }

    @Test
    void originalBodyRemovesRepeatedMetadataAndDuplicateCover() {
        HotspotTextSanitizer.SanitizedContent content = HotspotTextSanitizer.sanitizeOriginalBody(
                """
                <article>
                  <h1>文章标题</h1>
                  <p>文章摘要</p>
                  <figure><img src="https://cdn.example.com/cover.jpg"></figure>
                  <p>这是需要保留的真实正文内容。</p>
                  <img src="https://cdn.example.com/body.jpg">
                </article>
                """,
                "html",
                "https://example.com/article/1",
                "文章标题",
                "文章摘要",
                "作者账号",
                "https://cdn.example.com/cover.jpg"
        );

        assertThat(content.body())
                .contains("这是需要保留的真实正文内容", "https://cdn.example.com/body.jpg")
                .doesNotContain("文章标题", "文章摘要", "cover.jpg");
    }

    @Test
    void storedOriginalBodyKeepsReadmeTextAndImagesWithoutSelectingASecondContainer() {
        HotspotTextSanitizer.SanitizedContent content = HotspotTextSanitizer.sanitizeStoredOriginalBody(
                """
                <p dir="auto">This README explains the project architecture and its runtime model.</p>
                <h2 dir="auto">Quickstart</h2>
                <p dir="auto">Install the dependencies, then run the command to start the local service.</p>
                <p dir="auto"><img src="https://github.com/example/project/raw/main/docs/overview.png" alt="Architecture"></p>
                <h2 dir="auto">Configuration</h2>
                <p dir="auto">The configuration section contains the environment variables and deployment notes.</p>
                """,
                "html",
                "https://github.com/example/project",
                "example / project",
                "Project description",
                "",
                ""
        );

        assertThat(content.body())
                .contains("project architecture", "Quickstart", "Configuration", "overview.png")
                .contains("Install the dependencies", "deployment notes");
    }

    @Test
    void originalBodyRemovesNestedHeadingWhenPageTitleAddsSiteContext() {
        HotspotTextSanitizer.SanitizedContent content = HotspotTextSanitizer.sanitizeOriginalBody(
                """
                <article class="markdown-body">
                  <div class="markdown-heading">
                    <h1>Immobile types and guaranteed destructors</h1>
                    <a href="#title" aria-label="Permalink"></a>
                  </div>
                  <p>This paragraph is the actual document body and must remain readable.</p>
                </article>
                """,
                "html",
                "https://example.com/project-goal",
                "Rust project goals: Immobile types and guaranteed destructors",
                "",
                "",
                ""
        );

        assertThat(content.body())
                .contains("actual document body")
                .doesNotContain("Immobile types and guaranteed destructors");
    }

    @Test
    void originalBodyRemovesLeadingH1WrapperWhenBrowserTitleIsRepositoryMetadata() {
        HotspotTextSanitizer.SanitizedContent content = HotspotTextSanitizer.sanitizeOriginalBody(
                """
                <article class="markdown-body">
                  <div class="markdown-heading">
                    <h1>Immobile types and guaranteed destructors</h1>
                    <a href="#title"><svg></svg></a>
                  </div>
                  <table><tr><td>Metadata</td><td>Accepted</td></tr></table>
                  <p>The proposal body remains available after the document heading.</p>
                </article>
                """,
                "html",
                "https://example.com/repository/file.md",
                "repository/src/file.md at main - repository",
                "Repository file preview",
                "",
                ""
        );

        assertThat(content.body())
                .contains("Metadata", "proposal body remains")
                .doesNotContain("Immobile types and guaranteed destructors");
    }

    @Test
    void configuredBodyRejectsCardMetadataLoadingErrorsAndCoverOnlyHtml() {
        assertThat(HotspotTextSanitizer.sanitizeConfiguredBody(
                "文章标题", "text", "", "文章标题", "文章摘要", "作者账号", ""
        ).body()).isBlank();
        assertThat(HotspotTextSanitizer.sanitizeConfiguredBody(
                "作者账号", "text", "", "文章标题", "文章摘要", "作者账号", ""
        ).body()).isBlank();
        assertThat(HotspotTextSanitizer.sanitizeConfiguredBody(
                "Uh oh! There was an error while loading. Please reload this page.",
                "text", "", "仓库标题", "", "", ""
        ).body()).isBlank();
        assertThat(HotspotTextSanitizer.sanitizeConfiguredBody(
                "<img src='https://cdn.example.com/cover.jpg'>",
                "html", "", "文章标题", "文章摘要", "作者账号", "https://cdn.example.com/cover.jpg"
        ).body()).isBlank();
    }

    @Test
    void configuredBodyRejectsBrowserAppLoginFooterAndDeletedPageShells() {
        assertThat(HotspotTextSanitizer.looksLikeNonContentShell(
                "尊敬的用户，如果页面无法正常显示，可尝试更新浏览器或使用 Microsoft Edge 浏览器访问。"
        )).isTrue();
        assertThat(HotspotTextSanitizer.looksLikeNonContentShell(
                "动态分享 您当前查看的是动态分享，请用酷安手机APP扫码查看详情 下载客户端"
        )).isTrue();
        assertThat(HotspotTextSanitizer.looksLikeNonContentShell(
                "豆瓣 douban 请点击下方按钮继续浏览或登录使用豆瓣"
        )).isTrue();
        assertThat(HotspotTextSanitizer.looksLikeNonContentShell(
                "Build with for make search easier Copyright 2013-2025 Powered by Discuz!"
        )).isTrue();
        assertThat(HotspotTextSanitizer.looksLikeNonContentShell(
                "无法找到内容 内容已删除或正在审核，稍候再看吧"
        )).isTrue();
        assertThat(HotspotTextSanitizer.looksLikeNonContentShell(
                "环境异常，完成验证后即可继续访问"
        )).isTrue();
        assertThat(HotspotTextSanitizer.looksLikeNonContentShell(
                "本文介绍内容审核系统的设计原则、浏览器兼容方案和客户端发布流程，包含完整背景与实现细节。"
        )).isFalse();
    }

    @Test
    void configuredBodyAllowsTitleEquivalentOnlyWhenTheChannelExplicitlyOptsIn() {
        assertThat(HotspotTextSanitizer.sanitizeConfiguredBody(
                "央行宣布下调政策利率十个基点。",
                "text",
                "",
                "央行宣布下调政策利率十个基点。",
                "央行宣布下调政策利率十个基点。",
                "",
                ""
        ).body()).isBlank();

        assertThat(HotspotTextSanitizer.sanitizeConfiguredBody(
                "央行宣布下调政策利率十个基点。",
                "text",
                "",
                "央行宣布下调政策利率十个基点。",
                "央行宣布下调政策利率十个基点。",
                "",
                "",
                true
        ).body()).isEqualTo("央行宣布下调政策利率十个基点。");
    }

    @Test
    void configuredHtmlBodyStripsLeadingTextTitleButKeepsTheActualBody() {
        HotspotTextSanitizer.SanitizedContent content = HotspotTextSanitizer.sanitizeConfiguredBody(
                "虎嗅快讯标题<br><br>这是快讯真正的正文，包含完整事实、背景和后续影响。",
                "html",
                "https://example.com/moment/42",
                "虎嗅快讯标题",
                "虎嗅快讯标题 这是快讯真正的正文，包含完整事实、背景和后续影响。",
                "编辑部",
                ""
        );

        assertThat(content.body())
                .contains("这是快讯真正的正文")
                .doesNotContain("虎嗅快讯标题", "<br>");
    }

    @Test
    void configuredTextBodyStripsBracketedTitlePrefixOnTheSameLine() {
        HotspotTextSanitizer.SanitizedContent content = HotspotTextSanitizer.sanitizeConfiguredBody(
                "【Japan stocks close down 0.94%; South Korea's two major indices mixed】"
                        + "On Monday, Asian markets closed with broad losses while chip shares led the decline.",
                "text",
                "https://example.com/flash/1",
                "Japan stocks close down 0.94%; South Korea's two major indices mixed",
                "Asian markets closed lower.",
                "",
                ""
        );

        assertThat(content.body())
                .startsWith("On Monday")
                .doesNotContain("Japan stocks close down 0.94%");
    }

    @Test
    void sanitizeContentKeepsSemanticHtmlAndPlayableMediaButRemovesExecutableMarkup() {
        HotspotTextSanitizer.SanitizedContent content = HotspotTextSanitizer.sanitizeContent("""
                <article onclick="alert(1)">
                  <p>第一段 <a href="/posts/2">继续阅读</a></p>
                  <video src="/media/demo.mp4" poster="/media/demo.jpg" controls playsinline>
                    <source src="/media/demo.webm" type="video/webm">
                  </video>
                  <audio controls><source src="/media/demo.mp3" type="audio/mpeg"></audio>
                  <script>alert(2)</script>
                  <iframe src="https://unsafe.example.com"></iframe>
                </article>
                """, "html", "https://example.com/posts/1");

        assertThat(content.format()).isEqualTo("html");
        assertThat(content.body())
                .contains("第一段")
                .contains("https://example.com/posts/2")
                .contains("https://example.com/media/demo.mp4")
                .contains("https://example.com/media/demo.webm")
                .contains("https://example.com/media/demo.mp3")
                .contains("controls")
                .doesNotContain("onclick")
                .doesNotContain("script")
                .doesNotContain("iframe")
                .doesNotContain("alert");
    }

    @Test
    void sanitizeContentPreservesTextAndMarkdownLineStructure() {
        String text = "第一段\n\n\n    保留缩进\n第二段";

        assertThat(HotspotTextSanitizer.sanitizeContent(text, "text", "").body())
                .isEqualTo(text);
        assertThat(HotspotTextSanitizer.sanitizeContent(text, "markdown", "").body())
                .isEqualTo(text);
    }

    @Test
    void sanitizeContentUnwrapsCdataAndCorrectsMisdeclaredHtml() {
        HotspotTextSanitizer.SanitizedContent content = HotspotTextSanitizer.sanitizeContent(
                "<![CDATA[<p>雪球正文 <strong>重点</strong></p><script>alert(1)</script>]]>",
                "text",
                "https://xueqiu.com/"
        );

        assertThat(content.format()).isEqualTo("html");
        assertThat(content.body())
                .contains("<p>雪球正文 <strong>重点</strong></p>")
                .doesNotContain("CDATA", "script", "alert");
    }

    @Test
    void sanitizeContentKeepsOnlySemanticMarkdownArticleFromARepositoryPage() {
        HotspotTextSanitizer.SanitizedContent content = HotspotTextSanitizer.sanitizeContent("""
                <main>
                  <div class="repository-sidebar">仓库侧栏</div>
                  <article class="markdown-body"><h1>项目说明</h1><p>真正的 README 正文</p></article>
                  <div class="footer">页面底部</div>
                </main>
                """, "html", "https://github.com/example/demo");

        assertThat(content.body())
                .contains("项目说明", "真正的 README 正文")
                .doesNotContain("仓库侧栏", "页面底部");
    }

    @Test
    void markdownBodyWithRepeatedAnchoredHeadingsIsNotMistakenForAResultList() {
        StringBuilder readme = new StringBuilder("<article class='markdown-body'>");
        for (int index = 1; index <= 6; index++) {
            readme.append("<div class='markdown-heading'><h2><a href='#section-")
                    .append(index)
                    .append("'>章节 ")
                    .append(index)
                    .append("</a></h2></div><p>这是 README 的连续说明正文，包含配置、用法和背景信息。</p>");
        }
        readme.append("</article>");

        HotspotTextSanitizer.SanitizedContent content = HotspotTextSanitizer.sanitizeContent(
                readme.toString(), "html", "https://github.com/example/project"
        );

        assertThat(content.body())
                .contains("章节 1", "章节 6", "README 的连续说明正文");
    }

    @Test
    void sanitizeContentSelectsFocusedNestedArticleInsteadOfTheOuterPageContainer() {
        String paragraph = "这是需要保留的新闻正文，包含完整事实、背景、过程和结论。".repeat(12);
        HotspotTextSanitizer.SanitizedContent content = HotspotTextSanitizer.sanitizeContent("""
                <div class="article-content">
                  <article id="article"><p>%s</p></article>
                  <section class="article-content-right">
                    <a href="/recommend/1">右侧推荐一</a>
                    <a href="/recommend/2">右侧推荐二</a>
                    <a href="/recommend/3">右侧推荐三</a>
                    <a href="/recommend/4">右侧推荐四</a>
                    <a href="/recommend/5">右侧推荐五</a>
                    <a href="/recommend/6">右侧推荐六</a>
                  </section>
                  <div id="article-bottom"><p>评论区和互动信息不属于正文。</p></div>
                </div>
                """.formatted(paragraph), "html", "https://news.example.com/posts/42");

        assertThat(content.body())
                .contains("这是需要保留的新闻正文")
                .doesNotContain("右侧推荐", "评论区和互动信息");
    }

    @Test
    void sanitizeContentPromotesLazyImageUrlBeforeApplyingTheHtmlPolicy() {
        HotspotTextSanitizer.SanitizedContent content = HotspotTextSanitizer.sanitizeContent("""
                <article>
                  <p>正文包含一张延迟加载图片。</p>
                  <img src="/images/placeholder.png" data-original="/images/original.jpg">
                </article>
                """, "html", "https://news.example.com/posts/42");

        assertThat(content.body())
                .contains("https://news.example.com/images/original.jpg")
                .doesNotContain("placeholder.png", "data-original");
    }

    @Test
    void rejectsRepeatedLinkedRankingCardsButKeepsAnImageGalleryAsContent() {
        StringBuilder cards = new StringBuilder("<main class='ranking-list'>");
        for (int index = 1; index <= 8; index++) {
            cards.append("<article class='ranking-card'><a href='/item/")
                    .append(index)
                    .append("'><img src='/cover/")
                    .append(index)
                    .append(".jpg'><h2>榜单栏目 ")
                    .append(index)
                    .append("</h2></a><p>这是栏目摘要，不是某条热点的原始正文。</p></article>");
        }
        cards.append("</main>");

        assertThat(HotspotTextSanitizer.sanitizeContent(
                cards.toString(), "html", "https://news.example.com/ranking"
        ).body()).isBlank();

        HotspotTextSanitizer.SanitizedContent gallery = HotspotTextSanitizer.sanitizeContent("""
                <article class='image-gallery'>
                  <figure><img src='/images/one.jpg' alt='第一张图片'></figure>
                  <figure><img src='/images/two.jpg' alt='第二张图片'></figure>
                  <p>这是图片正文的说明。</p>
                </article>
                """, "html", "https://news.example.com/gallery");

        assertThat(gallery.body())
                .contains("https://news.example.com/images/one.jpg")
                .contains("https://news.example.com/images/two.jpg")
                .contains("这是图片正文的说明");
    }

    @Test
    void shortArticleKeepsTheFocusedParagraphAndDropsHashedPageChrome() {
        HotspotTextSanitizer.SanitizedContent content = HotspotTextSanitizer.sanitizeContent("""
                <main>
                  <div class='headerfixed__bM582'>登录 下载客户端</div>
                  <div class='contentWrap__UojXm'><p>这是需要保留的短新闻正文，包含完整事实和结论。</p></div>
                  <div class='recommendsWrap__qarPN'>推荐新闻</div>
                  <div class='copyright__lGEPO'>关于我们 联系我们</div>
                </main>
                """, "html", "https://news.example.com/detail/42");

        assertThat(content.body())
                .contains("这是需要保留的短新闻正文")
                .doesNotContain("<main", "登录", "下载客户端", "推荐新闻", "关于我们", "联系我们");
    }
}
