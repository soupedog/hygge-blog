package hygge.blog.service.local;

import com.vladsch.flexmark.ast.Image;
import com.vladsch.flexmark.formatter.Formatter;
import com.vladsch.flexmark.parser.Parser;
import com.vladsch.flexmark.util.ast.Document;
import com.vladsch.flexmark.util.ast.Node;
import com.vladsch.flexmark.util.ast.NodeVisitor;
import com.vladsch.flexmark.util.ast.VisitHandler;
import hygge.blog.domain.local.po.Article;
import hygge.blog.service.local.inner.markdown.MarkdownStrategy;
import hygge.blog.service.local.inner.markdown.impl.ArticleImageVisitorForExpose;
import hygge.blog.service.local.inner.markdown.impl.ArticleImageVisitorForSave;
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
    private final NodeVisitor visitor_for_expose;
    // 原生默认排版美化标准不做额外配置
    private static final Parser parser = Parser.builder().build();
    private static final Formatter formatter = Formatter.builder().build();
    private final List<MarkdownStrategy> strategyList;

    private final LinkPickerServiceImpl fileNoPickerService;

    public ArticleContentServiceImpl(LinkPickerServiceImpl fileNoPickerService, CacheServiceWithBusinessLogicImpl cacheServiceWithBusinessLogic, List<MarkdownStrategy> strategyList) {
        this.fileNoPickerService = fileNoPickerService;
        this.visitor_for_expose = new NodeVisitor(
                new VisitHandler<>(Image.class, new ArticleImageVisitorForExpose(cacheServiceWithBusinessLogic))
        );
        this.strategyList = strategyList;
    }

    // TODO 准备删除
    public String forSaveContent(Article article) {
        Document markdownDocument = parser.parse(article.getContent());
        getVisitor_for_save(article).visit(markdownDocument);
        return formatter.render(markdownDocument);
    }

    // TODO 准备删除
    public String forExposeContent(String markdownContent) {
        Document markdownDocument = parser.parse(markdownContent);
        getVisitor_for_expose().visit(markdownDocument);
        return formatter.render(markdownDocument);
    }

    private NodeVisitor getVisitor_for_save(Article article) {
        return new NodeVisitor(
                new VisitHandler<>(Image.class, new ArticleImageVisitorForSave(article, fileNoPickerService))
        );
    }

    private NodeVisitor getVisitor_for_expose() {
        return visitor_for_expose;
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
