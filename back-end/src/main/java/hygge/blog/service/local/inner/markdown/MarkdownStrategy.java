package hygge.blog.service.local.inner.markdown;

import com.vladsch.flexmark.util.ast.Node;
import hygge.blog.domain.local.po.Article;

/**
 * @author Xavier
 * @date 2026/12/15
 */
public interface MarkdownStrategy<T extends Node> {
    /**
     * 目标 Node 是否能被当前策略处理
     */
    boolean isProcessable(Node node);

    boolean forSave(Article article, T node);

    boolean forExpose(Article article, T node);
}
