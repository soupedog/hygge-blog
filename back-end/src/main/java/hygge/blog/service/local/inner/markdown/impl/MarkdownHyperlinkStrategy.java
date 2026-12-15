package hygge.blog.service.local.inner.markdown.impl;

import com.vladsch.flexmark.ast.Link;
import com.vladsch.flexmark.util.ast.Node;
import com.vladsch.flexmark.util.sequence.BasedSequence;
import hygge.blog.domain.local.po.Article;
import hygge.blog.service.local.LinkPickerServiceImpl;
import hygge.blog.service.local.inner.file.ResourceUrlBuilder;
import hygge.blog.service.local.inner.file.picker.impl.ApiPostLinkPicker;
import hygge.blog.service.local.inner.markdown.MarkdownStrategy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * @author Xavier
 * @date 2026/12/15
 */
@Slf4j
@Service
public class MarkdownHyperlinkStrategy implements MarkdownStrategy<Link> {
    public static final String PREFIX = "RL-";
    private static final Pattern pattern = Pattern.compile("^" + PREFIX + "([0-9a-fA-F]{32})");
    private final ApiPostLinkPicker apiPostLinkPicker;
    private final ResourceUrlBuilder resourceUrlBuilder;

    public MarkdownHyperlinkStrategy(ResourceUrlBuilder resourceUrlBuilder, LinkPickerServiceImpl linkPickerService, ResourceUrlBuilder resourceUrlBuilder1) {
        this.apiPostLinkPicker = linkPickerService.apiPostLinkPicker;
        this.resourceUrlBuilder = resourceUrlBuilder1;
    }

    @Override
    public boolean isProcessable(Node node) {
        return node instanceof Link;
    }

    @Override
    public boolean forSave(Article article, Link node) {
        boolean isChanged = false;

        String rawUrl = node.getUrl().toString();

        String aid = apiPostLinkPicker.tryToGetInfo(rawUrl);

        if (aid != null) {
            isChanged = true;

            String newUrl = PREFIX + aid;
            BasedSequence basedSequence = BasedSequence.of(newUrl);
            node.setUrl(basedSequence);
            node.setPageRef(basedSequence);
            log.debug("Article({}) Link({}) replace to {{}}", article.getTitle(), rawUrl, newUrl);
        }

        return isChanged;
    }

    @Override
    public boolean forExpose(Article article, Link node) {
        boolean isChanged = false;

        String rawUrl = node.getUrl().toString();

        Matcher matcher = pattern.matcher(rawUrl);
        if (matcher.find()) {
            isChanged = true;

            String aid = matcher.group(1);
            String newUrl = resourceUrlBuilder.getPostApiLinkByAid(aid);
            BasedSequence basedSequence = BasedSequence.of(newUrl);
            node.setUrl(basedSequence);
            node.setPageRef(basedSequence);
            log.debug("Link({}) replace to {{}}", rawUrl, newUrl);
        }

        return isChanged;
    }
}