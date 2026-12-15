package hygge.blog.service.local.inner.markdown.impl;

import com.vladsch.flexmark.ast.Image;
import com.vladsch.flexmark.util.ast.Node;
import com.vladsch.flexmark.util.sequence.BasedSequence;
import hygge.blog.domain.local.po.Article;
import hygge.blog.service.local.CacheServiceWithBusinessLogicImpl;
import hygge.blog.service.local.LinkPickerServiceImpl;
import hygge.blog.service.local.inner.file.picker.impl.ApiFileLinkPicker;
import hygge.blog.service.local.inner.file.picker.impl.NginxFileLinkPicker;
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
public class MarkdownImagesStrategy implements MarkdownStrategy<Image> {
    public static final String PREFIX = "F-";
    private static final Pattern pattern = Pattern.compile("^" + PREFIX + "([0-9a-fA-F]{32})");
    private final ApiFileLinkPicker apiFileNoLinkPicker;
    private final NginxFileLinkPicker nginxFileNoLinkPicker;
    private final CacheServiceWithBusinessLogicImpl cacheServiceWithBusinessLogic;

    public MarkdownImagesStrategy(LinkPickerServiceImpl linkPickerService, CacheServiceWithBusinessLogicImpl cacheServiceWithBusinessLogic) {
        this.apiFileNoLinkPicker = linkPickerService.apiFileNoLinkPicker;
        this.nginxFileNoLinkPicker = linkPickerService.nginxFileNoLinkPicker;
        this.cacheServiceWithBusinessLogic = cacheServiceWithBusinessLogic;
    }

    @Override
    public boolean isProcessable(Node node) {
        return node instanceof Image;
    }

    @Override
    public boolean forSave(Article article, Image node) {
        boolean isChanged = false;

        String rawUrl = node.getUrl().toString();

        String fileNo = apiFileNoLinkPicker.tryToGetInfo(rawUrl);

        if (fileNo == null) {
            fileNo = nginxFileNoLinkPicker.tryToGetInfo(rawUrl);
        }

        if (fileNo != null) {
            isChanged = true;

            String newUrl = PREFIX + fileNo;
            BasedSequence basedSequence = BasedSequence.of(newUrl);
            node.setUrl(basedSequence);
            node.setPageRef(basedSequence);
            log.debug("Article({}) Image({}) replace to {{}}", article.getTitle(), rawUrl, newUrl);
        }
        return isChanged;
    }

    @Override
    public boolean forExpose(Article article, Image node) {
        boolean isChanged = false;
        String rawUrl = node.getUrl().toString();

        Matcher matcher = pattern.matcher(rawUrl);
        if (matcher.find()) {
            isChanged = true;

            String fileNo = matcher.group(1);
            String newUrl = cacheServiceWithBusinessLogic.smartGetAccessUrl(fileNo);
            BasedSequence basedSequence = BasedSequence.of(newUrl);
            node.setUrl(basedSequence);
            node.setPageRef(basedSequence);
            log.debug("Image({}) replace to {{}}", rawUrl, newUrl);
        }
        return isChanged;
    }
}