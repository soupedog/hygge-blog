package hygge.blog.service.local;

import com.vladsch.flexmark.formatter.Formatter;
import com.vladsch.flexmark.parser.Parser;
import com.vladsch.flexmark.util.ast.Document;
import com.vladsch.flexmark.util.ast.Node;
import hygge.blog.domain.local.po.Article;
import hygge.blog.service.local.inner.markdown.MarkdownStrategy;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 处理文章文本内容信息
 *
 * @author Xavier
 * @date 2026/5/28
 */
@Service
public class ArticleContentServiceImpl {
    // 原生默认排版美化标准不做额外配置
    private static final Parser parser = Parser.builder().build();
    private static final Formatter formatter = Formatter.builder().build();
    private final List<MarkdownStrategy> strategyList;

    public ArticleContentServiceImpl(List<MarkdownStrategy> strategyList) {
        this.strategyList = strategyList;
    }

    /**
     * 文章保存策略，返回最终应该保存的文章实际文本
     */
    public String saveStrategy(Article article) {
        Document document = parser.parse(article.getContent());

        boolean isChanged = handleNodeForSave(false, article, document);

        if (isChanged) {
            return formatter.render(document);
        } else {
            return article.getContent();
        }
    }

    /**
     * 文章展示策略，返回最终应该展示的文章实际文本
     */
    public String exposeStrategy(Article article) {
        Document document = parser.parse(article.getContent());

        boolean isChanged = handleNodeForExpose(false, article, document);

        if (isChanged) {
            return formatter.render(document);
        } else {
            return article.getContent();
        }
    }

    private boolean handleNodeForSave(boolean contentNeedChanged, Article article, Node node) {
        boolean isChanged = contentNeedChanged;

        for (var strategy : strategyList) {
            if (strategy.isProcessable(node)) {
                isChanged = strategy.forSave(article, node) || isChanged;
            }
        }

        // 递归处理所有子节点
        Node child = node.getFirstChild();
        while (child != null) {
            isChanged = handleNodeForSave(contentNeedChanged, article, child) || isChanged;
            child = child.getNext();
        }

        return isChanged;
    }

    private boolean handleNodeForExpose(boolean contentNeedChanged, Article article, Node node) {
        boolean isChanged = contentNeedChanged;

        for (var strategy : strategyList) {
            if (strategy.isProcessable(node)) {
                isChanged = strategy.forExpose(article, node) || isChanged;
            }
        }

        // 递归处理所有子节点
        Node child = node.getFirstChild();
        while (child != null) {
            isChanged = handleNodeForExpose(contentNeedChanged, article, child) || isChanged;
            child = child.getNext();
        }

        return isChanged;
    }

}
